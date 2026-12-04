package backend.mips.generator;

import backend.mips.MipsModule;
import backend.mips.instruction.MipsLabel;
import backend.mips.layout.FrameLayout;
import backend.mips.layout.FramePlanner;
import backend.mips.layout.MipsCallingConvention;
import backend.mips.operand.MipsImm;
import backend.mips.operand.MipsLabelOp;
import backend.mips.operand.MipsReg;
import backend.mips.value.MipsValueAccess;
import backend.mips.value.ValueAccess;
import backend.optimize.regalloc.RegisterAllocator;
import config.CPConfig;
import midend.ir.BasicBlock;
import midend.ir.Function;
import midend.ir.instruction.*;
import midend.ir.value.Arg;
import midend.ir.value.Value;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import static backend.mips.instruction.MipsOpcode.*;
import static backend.mips.operand.MipsReg.*;

/**
 * IR Function 翻译为 MIPS 函数
 */
public class MipsFunctionGenerator {
    private MipsModule module;
    private MipsEmitter emitter;
    private FramePlanner framePlanner;

    public MipsFunctionGenerator(MipsModule module, FramePlanner framePlanner) {
        this.module = module;
        this.emitter = new MipsEmitter(module);
        this.framePlanner = framePlanner;
    }

    public void generate(Function func) {
        if (func.isDeclare()) {
            return; // 内建函数
        }
        Map<Value, MipsReg> registers = CPConfig.ENABLE_REG_ALLOC
                        ? new RegisterAllocator().allocate(func)
                        : Map.of();

        FrameLayout frame = framePlanner.plan(func, registers);
        ValueAccess values = new MipsValueAccess(frame, emitter);
        PhiCopyGenerator phiCopies = new PhiCopyGenerator(values);
        MipsInstructionGenerator instrGenerator = new MipsInstructionGenerator(emitter, values);
        MipsCallGenerator callGenerator = new MipsCallGenerator(emitter, values);

        boolean isMain = func.getName().equals("main");

        List<BasicBlock> blocks = func.getBasicBlocks();

        // 每个基本块一个标签
        Map<BasicBlock, String> labels = new IdentityHashMap<>();
        for (int i = 0; i < blocks.size(); i++) {
            labels.put(blocks.get(i), MipsLabelGenerator.genBlockLabel(func, i));
        }
        String exitLabel = MipsLabelGenerator.genExitLabel(func);

        // 函数入口
        module.addText(new MipsLabel(MipsLabelGenerator.genFuncLabel(func)));

        // 开辟栈空间
        genPrologue(frame);

        // 保存参数
        genParameters(func, frame, values);

        // 翻译基本块
        for (BasicBlock block : blocks) {
            module.addText(new MipsLabel(labels.get(block)));

            for (Instruction instr : block.getInstructions()) {
                if (instr instanceof PhiInstr) {
                    continue;
                }
                else if (instr instanceof ICmpInstr cmp && canFuseCompare(cmp)) {
                    continue;
                }
                else if (instr instanceof BranchInstr branch) {
                    genBranch(branch, labels, values, phiCopies);
                }
                else if (instr instanceof ReturnInstr ret) {
                    genReturn(ret, exitLabel, values, isMain);
                }
                else if (instr instanceof UnreachableInstr) {
                    // do nothing
                    ;
                }
                else if (instr instanceof CallInstr call) {
                    callGenerator.generate(call);
                }
                else {
                    instrGenerator.generate(instr);
                }
            }
        }

        module.addText(new MipsLabel(exitLabel));
        genEpilogue(frame, isMain);
    }

    // HELPER //

    /**
     * 分配栈帧 - 保存 ra, 旧 fp - 建立新 fp
     */
    private void genPrologue(FrameLayout frame) {
        if (frame.getFrameSize() != 0) {
            emitter.emitCalAddr(SP, SP, -frame.getFrameSize());
        }

        if (frame.getRaOffset() >= 0) {
            emitter.emitStore(SW, RA, SP, frame.getRaOffset());
        }

        if (frame.getFpOffset() >= 0) {
            emitter.emitStore(SW, FP, SP, frame.getFpOffset());
        }

        for (var entry : frame.getSavedRegisterOffsets().entrySet()) {
            emitter.emitStore(SW, entry.getKey(), SP, entry.getValue());
        }

        if (frame.getFpOffset() >= 0) {
            emitter.emit(MOVE, FP, SP);
        }
    }

    /**
     * 将传入参数放到 stackSlot
     */
    private void genParameters(Function func, FrameLayout frame, ValueAccess values) {
        for (Arg arg : func.getArgs()) {
            if (CPConfig.ENABLE_MIPS_GEN_OPTIM && !arg.hasUses()) {
                continue;
            }

            int index = arg.getIndex();

            if (index < MipsCallingConvention.ARG_REGISTER_COUNT) {
                values.storeValue(arg, MipsCallingConvention.argRegister(index));
            }
            else {
                long offset = frame.getInputStackArgOffset(index);

                emitter.emitLoad(LW, T0, frame.getBaseRegister(), offset);
                values.storeValue(arg, T0);
            }
        }
    }

    /**
     * LLVM IR br -> MIPS j / bne
     */
    private void genBranch(BranchInstr instr, Map<BasicBlock, String> labels,
                           ValueAccess values, PhiCopyGenerator phiCopies) {
        BasicBlock from = instr.getParent();

        if (!instr.isConditional()) {
            BasicBlock target = instr.getTarget();

            phiCopies.generate(from, target);
            emitter.emit(J, new MipsLabelOp(labels.get(target)));

            return;
        }

        BasicBlock trueBlock = instr.getTrueBlock();
        BasicBlock falseBlock = instr.getFalseBlock();

        String trueLabel = labels.get(trueBlock);
        String falseLabel = labels.get(falseBlock);

        if (!phiCopies.hasCopies(from, trueBlock)) {
            emitConditionalBranch(instr, values, trueLabel, true);
            phiCopies.generate(from, falseBlock);
            emitter.emit(J, new MipsLabelOp(falseLabel));

            return;
        }

        if (!phiCopies.hasCopies(from, falseBlock)) {
            emitConditionalBranch(instr, values, falseLabel, false);
            phiCopies.generate(from, trueBlock);
            emitter.emit(J, new MipsLabelOp(trueLabel));

            return;
        }

        String edgeLabel = labels.get(from) + "_phi_true";

        emitConditionalBranch(instr, values, edgeLabel, true);

        phiCopies.generate(from, falseBlock);
        emitter.emit(J, new MipsLabelOp(falseLabel));

        module.addText(new MipsLabel(edgeLabel));
        phiCopies.generate(from, trueBlock);
        emitter.emit(J, new MipsLabelOp(trueLabel));
    }

    /**
     * 返回值放 v0，跳 exitLabel
     */
    private void genReturn(ReturnInstr instr, String exitLabel, ValueAccess values, boolean isMain) {
        if (instr.hasRetValue() && !isMain) {
            values.loadValue(instr.getRetValue(), V0);
        }
        emitter.emit(J, new MipsLabelOp(exitLabel));
    }


    private void genEpilogue(FrameLayout frame, boolean isMain) {
        if (isMain) {
            emitter.emit(LI, V0, new MipsImm(10));
            emitter.emit(SYSCALL);
            return;
        }

        MipsReg base = frame.getBaseRegister();

        for (var entry : frame.getSavedRegisterOffsets().entrySet()) {
            emitter.emitLoad(LW, entry.getKey(), base, entry.getValue());
        }

        if (frame.getRaOffset() >= 0) {
            emitter.emitLoad(LW, RA, base, frame.getRaOffset());
        }

        if (frame.getFpOffset() >= 0) {
            emitter.emitLoad(LW, T8, FP, frame.getFpOffset());
        }

        if (frame.getFrameSize() != 0) {
            emitter.emitCalAddr(SP, base, frame.getFrameSize());
        }

        if (frame.getFpOffset() >= 0) {
            emitter.emit(MOVE, FP, T8);
        }

        emitter.emit(JR, RA);
    }

    private boolean canFuseCompare(ICmpInstr cmp) {
        if (!CPConfig.ENABLE_MIPS_GEN_OPTIM || cmp.getUses().size() != 1) {
            return false;
        }

        if (!(cmp.getParent().getTerminator() instanceof BranchInstr branch)
                || !branch.isConditional() || branch.getCond() != cmp) {
            return false;
        }

        List<Instruction> instructions = cmp.getParent().getInstructions();

        return instructions.get(instructions.size() - 2) == cmp;
    }


    private void emitConditionalBranch(BranchInstr branch, ValueAccess values,
                                       String target, boolean jumpOnTrue) {
        if (branch.getCond() instanceof ICmpInstr cmp && canFuseCompare(cmp)) {
            MipsReg lhs = values.readRegister(cmp.getOperand1(), T0);
            MipsReg rhs = values.readRegister(cmp.getOperand2(), T1);
            MipsLabelOp label = new MipsLabelOp(target);

            switch (cmp.getPredicate()) {
                case EQ -> emitter.emit(jumpOnTrue ? BEQ : BNE, lhs, rhs, label);
                case NE -> emitter.emit(jumpOnTrue ? BNE : BEQ, lhs, rhs, label);

                case SLT, SGE, ULT, UGE -> {
                    boolean unsigned = cmp.getPredicate() == ICmpPredicate.ULT
                            || cmp.getPredicate() == ICmpPredicate.UGE;

                    boolean inverted = cmp.getPredicate() == ICmpPredicate.SGE
                            || cmp.getPredicate() == ICmpPredicate.UGE;

                    emitter.emit(unsigned ? SLTU : SLT, T2, lhs, rhs);
                    emitter.emit(jumpOnTrue != inverted ? BNE : BEQ, T2, ZERO, label);
                }

                case SGT, SLE, UGT, ULE -> {
                    boolean unsigned = cmp.getPredicate() == ICmpPredicate.UGT
                            || cmp.getPredicate() == ICmpPredicate.ULE;

                    boolean inverted = cmp.getPredicate() == ICmpPredicate.SLE
                            || cmp.getPredicate() == ICmpPredicate.ULE;

                    emitter.emit(unsigned ? SLTU : SLT, T2, rhs, lhs);
                    emitter.emit(jumpOnTrue != inverted ? BNE : BEQ, T2, ZERO, label);
                }
            }

            return;
        }

        MipsReg cond = values.readRegister(branch.getCond(), T0);
        emitter.emit(jumpOnTrue ? BNE : BEQ, cond, ZERO, new MipsLabelOp(target));
    }


}
