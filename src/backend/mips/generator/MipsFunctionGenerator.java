package backend.mips.generator;

import backend.mips.MipsModule;
import backend.mips.instruction.MipsGlobal;
import backend.mips.instruction.MipsLabel;
import backend.mips.layout.FrameLayout;
import backend.mips.layout.FramePlanner;
import backend.mips.layout.MipsCallingConvention;
import backend.mips.operand.MipsImm;
import backend.mips.operand.MipsLabelOp;
import backend.mips.operand.MipsReg;
import backend.mips.value.StackValueAccess;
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
        ValueAccess values = new StackValueAccess(frame, emitter);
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
        emitter.emitCalAddr(SP, SP, -frame.getFrameSize());

        emitter.emitStore(SW, RA, SP, frame.getRaOffset());

        emitter.emitStore(SW, FP, SP, frame.getFpOffset());

        for (var entry : frame.getSavedRegisterOffsets().entrySet()) {
            emitter.emitStore(SW, entry.getKey(), SP, entry.getValue());
        }
        emitter.emit(MOVE, FP, SP);
    }

    /**
     * 将传入参数放到 stackSlot
     */
    private void genParameters(Function func, FrameLayout frame, ValueAccess values) {
        for (Arg arg : func.getArgs()) {
            int index = arg.getIndex();
            // a0 - a3
            if (index < MipsCallingConvention.ARG_REGISTER_COUNT) {
                values.storeValue(arg, MipsCallingConvention.argRegister(index));
            }
            else {
                long offset = frame.getInputStackArgOffset(index);
                emitter.emitLoad(LW, T0, FP, offset);
                values.storeValue(arg, T0);
            }
        }
    }

    /**
     * LLVM IR br -> MIPS j / bne
     */

    private void genBranch(
            BranchInstr instr,
            Map<BasicBlock, String> labels,
            ValueAccess values,
            PhiCopyGenerator phiCopies
    ) {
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

        MipsReg cond = values.readRegister(instr.getCond(), T0);

        // true 边无需 Phi 复制
        if (!phiCopies.hasCopies(from, trueBlock)) {
            emitter.emit(BNE, cond, ZERO, new MipsLabelOp(trueLabel));
            phiCopies.generate(from, falseBlock);
            emitter.emit(J, new MipsLabelOp(falseLabel));
            return;
        }

        String edgeLabel = labels.get(from) + "_phi_true";

        emitter.emit(BNE, cond, ZERO, new MipsLabelOp(edgeLabel));

        // false edge
        phiCopies.generate(from, falseBlock);
        emitter.emit(J, new MipsLabelOp(falseLabel));

        // true edge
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
        }
        else {
            // 恢复 S 寄存器
            for (var entry : frame.getSavedRegisterOffsets().entrySet()) {
                emitter.emitLoad(LW, entry.getKey(), FP, entry.getValue());
            }

            emitter.emitLoad(LW, RA, FP, frame.getRaOffset());

            emitter.emitLoad(LW, T8, FP, frame.getFpOffset());

            emitter.emitCalAddr(SP, FP, frame.getFrameSize());

            emitter.emit(MOVE, FP, T8);

            emitter.emit(JR, RA);
        }
    }

}
