package backend.mips.generator;

import backend.mips.operand.MipsImm;
import midend.ir.instruction.CallInstr;

import static backend.mips.instruction.MipsOpcode.*;
import static backend.mips.operand.MipsReg.*;

/**
 * 内建函数直接生成系统调用
 */
public class MipsRuntimeGenerator {
    private MipsEmitter emitter;

    public MipsRuntimeGenerator(MipsEmitter emitter) {
        this.emitter = emitter;
    }

    public void generate(CallInstr instr) {
        int code = switch (instr.getCallee().getName()) {
            case "get_int" -> 5;
            case "get_char" -> 12;
            case "get_string" -> 8;
            case "put_int" -> 1;
            case "put_char" -> 11;
            case "put_string" -> 4;
            default -> throw new UnsupportedOperationException(
                    "Unsupported builtin function: " + instr.getCallee().getName()
            );
        };

        emitter.emit(LI, V0, new MipsImm(code));
        emitter.emit(SYSCALL);
    }
}
