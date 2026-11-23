package backend.mips.lower;

import backend.mips.instr.MipsOpcode;
import backend.mips.operand.MipsImm;
import backend.mips.operand.MipsReg;
import backend.mips.value.ValueAccess;
import midend.ir.instruct.*;

import static backend.mips.instr.MipsOpcode.*;
import static backend.mips.operand.MipsReg.*;


/**
 * MIPS 指令生成
 */
public class MipsInstructionGenerator {
    private MipsEmitter emitter;
    private ValueAccess values;

    public MipsInstructionGenerator(MipsEmitter emitter, ValueAccess values) {
        this.emitter = emitter;
        this.values = values;
    }

    /**
     * @param instr IR Instruction
     * 生成 MIPS 指令
     */
    public void generate(Instruction instr) {
        if (instr instanceof AllocaInstr) {
            return; // alloca 的空间已由 FramePlanner 规划，无需生成指令
        }
        if (instr instanceof BinaryInstr binary) {
            genBinary(binary);
        }
        else if (instr instanceof ICmpInstr cmp) {
            genICmp(cmp);
        }
        else if (instr instanceof CastInstr cast) {
            genCast(cast);
        }
        else {
            throw new UnsupportedOperationException("Unsupported instruction" + instr.getOpcode());
        }
    }


    private void genBinary(BinaryInstr instr) {
        values.loadValue(instr.getOperand1(), T0);
        values.loadValue(instr.getOperand2(), T1);
        switch (instr.getOp()) {
            case ADD -> emitter.emit(ADDU, T2, T0, T1);
            case SUB -> emitter.emit(SUBU, T2, T0, T1);
            case MUL -> emitter.emit(MUL, T2, T0, T1); // 不是 mult
            case SDIV -> {
                emitter.emit(DIV, T0, T1);
                emitter.emit(MFLO, T2);
            }
            case UDIV -> {
                emitter.emit(DIVU, T0, T1);
                emitter.emit(MFLO, T2);
            }
            case SREM -> {
                emitter.emit(DIV, T0, T1);
                emitter.emit(MFHI, T2);
            }
            case UREM -> {
                emitter.emit(DIVU, T0, T1);
                emitter.emit(MFHI, T2);
            }
        }
        values.storeValue(instr, T2);
    }

    private void genICmp(ICmpInstr instr) {
        values.loadValue(instr.getOperand1(), T0);
        values.loadValue(instr.getOperand2(), T1);

        switch (instr.getPredicate()) {
            case EQ -> {
                emitter.emit(XOR, T2, T0, T1);
                emitter.emit(SLTIU, T2, T2, new MipsImm(1));
            }
            case NE -> {
                emitter.emit(XOR, T2, T0, T1);
                emitter.emit(SLTU, T2, ZERO, T2);
            }

            case SLT -> emitter.emit(SLT, T2, T0, T1);
            case SGT -> emitter.emit(SLT, T2, T1, T0);
            case SLE -> {
                emitter.emit(SLT, T2, T1, T0);
                invertBoolean();
            }
            case SGE -> {
                emitter.emit(SLT, T2, T0, T1);
                invertBoolean();
            }

            case ULT -> emitter.emit(SLTU, T2, T0, T1);
            case UGT -> emitter.emit(SLTU, T2, T1, T0);
            case ULE -> {
                emitter.emit(SLTU, T2, T1, T0);
                invertBoolean();
            }
            case UGE -> {
                emitter.emit(SLTU, T2, T0, T1);
                invertBoolean();
            }
        }
        values.storeValue(instr, T2);
    }

    private void genCast(CastInstr instr) {
        values.loadValue(instr.getOperand(), T0);
        values.storeValue(instr, T0);
    }

    // HELPER //
    private void invertBoolean() {
        emitter.emit(XORI, T2, T2, new MipsImm(1));
    }
}
