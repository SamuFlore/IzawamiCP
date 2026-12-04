package backend.mips.generator;

import backend.mips.layout.MipsCallingConvention;
import backend.mips.operand.MipsLabelOp;
import backend.mips.value.ValueAccess;
import config.CPConfig;
import midend.ir.instruction.CallInstr;
import midend.ir.type.IRTypes;
import midend.ir.value.Value;

import static backend.mips.instruction.MipsOpcode.*;
import static backend.mips.operand.MipsReg.*;

import java.util.List;

/**
 * LLVM IR 函数调用到 MIPS 函数调用
 */
public class MipsCallGenerator {
    private MipsEmitter emitter;
    private ValueAccess values;
    private MipsRuntimeGenerator runtimeGenerator;

    public MipsCallGenerator(MipsEmitter emitter, ValueAccess values) {
        this.emitter = emitter;
        this.values = values;
        this.runtimeGenerator = new MipsRuntimeGenerator(emitter);
    }

    public void generate(CallInstr instr) {
        // 传实参
        genRArgs(instr.getRArgs());
        // 内建函数
        if (instr.getCallee().isDeclare()) {
            runtimeGenerator.generate(instr);
        }
        else {
            // 一般函数
            emitter.emit(JAL, new MipsLabelOp(MipsLabelGenerator.genFuncLabel(instr.getCallee())));
        }
        // 保存返回值
        if (!instr.getType().equals(IRTypes.VOID)
                && (!CPConfig.ENABLE_MIPS_GEN_OPTIM || instr.hasUses())) {
            values.storeValue(instr, V0);
        }
    }

    // HELPER //
    /**
     * 前四个参数通过寄存器传递，
     * 后续参数通过调用者的栈空间传递
     */
    private void genRArgs(List<Value> args) {
        for (int i = 0; i < args.size(); i++) {
            Value arg = args.get(i);

            if (i < MipsCallingConvention.ARG_REGISTER_COUNT) {
                values.loadValue(arg, MipsCallingConvention.argRegister(i));
            }
            else {
                values.loadValue(arg, T0);
                long offset = MipsCallingConvention.stackArgOffset(i);
                emitter.emitStore(SW, T0, SP, offset);
            }
        }
    }
}
