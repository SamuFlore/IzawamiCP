package backend.mips.lower;

import backend.mips.MipsModule;
import backend.mips.instr.MipsGlobal;
import backend.mips.instr.MipsLabel;
import backend.mips.operand.MipsImm;
import backend.mips.operand.MipsLabelOp;
import backend.mips.operand.MipsReg;
import backend.mips.stackframe.FrameLayout;
import backend.mips.stackframe.FramePlanner;
import backend.mips.stackframe.MipsCallingConvention;
import backend.mips.value.StackValueAccess;
import backend.mips.value.ValueAccess;
import midend.ir.block.BasicBlock;
import midend.ir.function.Function;
import midend.ir.instruct.*;
import midend.ir.value.Arg;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import static backend.mips.instr.MipsOpcode.*;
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
        FrameLayout frame = framePlanner.plan(func);
        ValueAccess values = new StackValueAccess(frame, emitter);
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
                if (instr instanceof BranchInstr branch) {
                    genBranch(branch, labels, values);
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
    private void genBranch(BranchInstr instr, Map<BasicBlock, String> labels, ValueAccess values) {
        if (!instr.isConditional()) {
            // j label
            emitter.emit(J, new MipsLabelOp(labels.get(instr.getTarget())));
        }
        else {
            // bne T0, ZERO, true
            // j false
            values.loadValue(instr.getCond(), T0);
            emitter.emit(BNE, T0, ZERO, new MipsLabelOp(labels.get(instr.getTrueBlock())));
            emitter.emit(J, new MipsLabelOp(labels.get(instr.getFalseBlock())));
        }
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
            // exit program
            // li v0, 10
            // syscall
            emitter.emit(LI, V0, new MipsImm(10));
            emitter.emit(SYSCALL);
        }
        else {
            // 恢复返回地址
            emitter.emitLoad(LW, RA, FP, frame.getRaOffset());

            // 先取出旧 $fp
            emitter.emitLoad(LW, T8, FP, frame.getFpOffset());

            // 释放当前栈帧
            emitter.emitCalAddr(SP, FP, frame.getFrameSize());

            // 恢复调用者的 $fp
            emitter.emit(MOVE, FP, T8);

            // jr ra
            emitter.emit(JR, RA);
        }
    }
}
