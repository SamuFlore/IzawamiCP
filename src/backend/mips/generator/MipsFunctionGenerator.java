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
import midend.ir.type.IRTypes;
import midend.ir.value.Arg;
import midend.ir.value.ConstInt;
import midend.ir.value.Value;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static backend.mips.instruction.MipsOpcode.*;
import static backend.mips.operand.MipsReg.*;

/**
 * IR Function 翻译为 MIPS 函数
 */
public class MipsFunctionGenerator {
    private record PhiEdge(BasicBlock from, BasicBlock to, String label) {}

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

        MipsBlockLayout layout = CPConfig.ENABLE_MIPS_LAYOUT
                || (CPConfig.ENABLE_MIPS_IMMEDIATES && CPConfig.ENABLE_REG_ALLOC)
                ? new MipsBlockLayout(func) : null;
        ConstInt cachedConstant = CPConfig.ENABLE_MIPS_IMMEDIATES && CPConfig.ENABLE_REG_ALLOC
                ? allocateLoopConstant(func, layout, registers) : null;
        FrameLayout frame = framePlanner.plan(func, registers);

        var text = module.getTextItems();
        int start = text.size();
        if (CPConfig.ENABLE_MIPS_LAYOUT) {
            generateBody(func, frame, cachedConstant, layout.order(), true);
            // 当前指令每条至多展开为两条机器指令。大函数沿用原布局及边复制位置。
            if (text.size() - start <= Short.MAX_VALUE / 2) {
                return;
            }
            text.subList(start, text.size()).clear();
        }
        generateBody(func, frame, cachedConstant, func.getBasicBlocks(), false);
    }

    private ConstInt allocateLoopConstant(Function func, MipsBlockLayout layout,
                                          Map<Value, MipsReg> registers) {
        boolean isMain = func.getName().equals("main");
        boolean hasCall = func.getBasicBlocks().stream().flatMap(block -> block.getInstructions().stream())
                .anyMatch(instr -> instr instanceof CallInstr call && !call.getCallee().isDeclare());
        if (hasCall && !isMain) {
            return null;
        }

        // 只用着色后空闲且无需新增保存、恢复的寄存器，避免短循环的调用开销。
        List<MipsReg> choices = isMain ? RegisterAllocator.CALLEE_SAVED : RegisterAllocator.CALLER_SAVED;
        MipsReg spare = null;
        for (MipsReg reg : choices) {
            if (!registers.containsValue(reg)) {
                spare = reg;
                break;
            }
        }
        if (spare == null) {
            return null;
        }

        Map<ConstInt, Long> savings = new LinkedHashMap<>();
        for (BasicBlock block : func.getBasicBlocks()) {
            int depth = layout.depth(block);
            if (depth == 0) {
                continue;
            }
            for (Instruction instr : block.getInstructions()) {
                // 只统计会通过普通读寄存器路径物化的常量。
                if (!(instr instanceof ICmpInstr) && !(instr instanceof BinaryInstr binary
                        && (binary.getOp() == BinaryOp.ADD || binary.getOp() == BinaryOp.SUB))) {
                    continue;
                }
                for (Value operand : instr.getOperands()) {
                    if (operand instanceof ConstInt c && c.getType().equals(IRTypes.I32)) {
                        int literal = (int) c.getValue();
                        if (literal < -32769 || literal > 0xffff) {
                            savings.merge(c, 2L << Math.min(3 * depth, 12), Long::sum);
                        }
                    }
                }
            }
        }

        ConstInt best = null;
        long bestSavings = 2; // 函数入口的物化成本。
        for (var candidate : savings.entrySet()) {
            if (candidate.getValue() > bestSavings) {
                best = candidate.getKey();
                bestSavings = candidate.getValue();
            }
        }
        if (best != null) {
            registers.put(best, spare);
        }
        return best;
    }

    private void generateBody(Function func, FrameLayout frame, ConstInt cachedConstant,
                              List<BasicBlock> order, boolean useLayout) {
        MipsValueAccess values = new MipsValueAccess(frame, emitter);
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
        if (cachedConstant != null) {
            values.initializeConstant(cachedConstant);
        }

        // 翻译基本块
        List<PhiEdge> deferred = new ArrayList<>();
        for (int i = 0; i < order.size(); i++) {
            BasicBlock block = order.get(i);
            BasicBlock next = useLayout && i + 1 < order.size() ? order.get(i + 1) : null;
            module.addText(new MipsLabel(labels.get(block)));

            List<Instruction> instructions = block.getInstructions();
            for (int j = 0; j < instructions.size(); j++) {
                Instruction instr = instructions.get(j);
                if (instr instanceof PhiInstr) {
                    continue;
                }
                else if (instr instanceof ICmpInstr cmp && canFuseCompare(cmp)) {
                    continue;
                }
                else if (instr instanceof BranchInstr branch) {
                    genBranch(branch, next, labels, values, instrGenerator, phiCopies, deferred);
                }
                else if (instr instanceof ReturnInstr ret) {
                    genReturn(ret, exitLabel, values, isMain, useLayout && next == null);
                }
                else if (instr instanceof UnreachableInstr) {
                    // do nothing
                    ;
                }
                else if (instr instanceof CallInstr call) {
                    callGenerator.generate(call);
                }
                else if (instr instanceof GEPInstr gep && j + 1 < instructions.size()
                        && instrGenerator.tryGenerateFusedMemory(gep, instructions.get(j + 1))) {
                    j++;
                }
                else {
                    instrGenerator.generate(instr);
                }
            }
        }

        module.addText(new MipsLabel(exitLabel));
        genEpilogue(frame, isMain);
        for (PhiEdge edge : deferred) {
            module.addText(new MipsLabel(edge.label()));
            phiCopies.generate(edge.from(), edge.to());
            emitter.emit(J, new MipsLabelOp(labels.get(edge.to())));
        }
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
    private void genBranch(BranchInstr instr, BasicBlock next, Map<BasicBlock, String> labels,
                           ValueAccess values, MipsInstructionGenerator instrGenerator,
                           PhiCopyGenerator phiCopies, List<PhiEdge> deferred) {
        BasicBlock from = instr.getParent();

        if (!instr.isConditional()) {
            BasicBlock target = instr.getTarget();

            phiCopies.generate(from, target);
            if (target != next) {
                emitter.emit(J, new MipsLabelOp(labels.get(target)));
            }

            return;
        }

        BasicBlock trueBlock = instr.getTrueBlock();
        BasicBlock falseBlock = instr.getFalseBlock();

        String trueLabel = labels.get(trueBlock);
        String falseLabel = labels.get(falseBlock);

        if (next == trueBlock || next == falseBlock) {
            boolean jumpOnTrue = next == falseBlock;
            BasicBlock taken = jumpOnTrue ? trueBlock : falseBlock;
            String target = labels.get(taken);
            if (phiCopies.hasCopies(from, taken)) {
                // 两条边的复制隔离开，顺序边做完复制后直接进入后继。
                target = labels.get(from) + "_phi_taken";
                deferred.add(new PhiEdge(from, taken, target));
            }
            emitConditionalBranch(instr, values, instrGenerator, target, jumpOnTrue);
            phiCopies.generate(from, next);
            return;
        }

        if (!phiCopies.hasCopies(from, trueBlock)) {
            emitConditionalBranch(instr, values, instrGenerator, trueLabel, true);
            phiCopies.generate(from, falseBlock);
            emitter.emit(J, new MipsLabelOp(falseLabel));

            return;
        }

        if (!phiCopies.hasCopies(from, falseBlock)) {
            emitConditionalBranch(instr, values, instrGenerator, falseLabel, false);
            phiCopies.generate(from, trueBlock);
            emitter.emit(J, new MipsLabelOp(trueLabel));

            return;
        }

        String edgeLabel = labels.get(from) + "_phi_true";

        emitConditionalBranch(instr, values, instrGenerator, edgeLabel, true);

        phiCopies.generate(from, falseBlock);
        emitter.emit(J, new MipsLabelOp(falseLabel));

        module.addText(new MipsLabel(edgeLabel));
        phiCopies.generate(from, trueBlock);
        emitter.emit(J, new MipsLabelOp(trueLabel));
    }

    /**
     * 返回值放 v0，跳 exitLabel
     */
    private void genReturn(ReturnInstr instr, String exitLabel, ValueAccess values,
                           boolean isMain, boolean fallThrough) {
        if (instr.hasRetValue() && !isMain) {
            values.loadValue(instr.getRetValue(), V0);
        }
        if (!fallThrough) {
            emitter.emit(J, new MipsLabelOp(exitLabel));
        }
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
                                       MipsInstructionGenerator instrGenerator, String target,
                                       boolean jumpOnTrue) {
        MipsLabelOp label = new MipsLabelOp(target);
        if (branch.getCond() instanceof ICmpInstr cmp && canFuseCompare(cmp)) {
            instrGenerator.emitCompareBranch(cmp, label, jumpOnTrue);
        }
        else {
            MipsReg cond = values.readRegister(branch.getCond(), T0);
            emitter.emit(jumpOnTrue ? BNE : BEQ, cond, ZERO, label);
        }
    }
}
