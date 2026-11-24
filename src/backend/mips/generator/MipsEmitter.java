package backend.mips.generator;

import backend.mips.MipsModule;
import backend.mips.instruction.MipsInstruction;
import backend.mips.instruction.MipsOpcode;
import backend.mips.operand.MipsAddr;
import backend.mips.operand.MipsImm;
import backend.mips.operand.MipsOperand;
import backend.mips.operand.MipsReg;

/**
 * MIPS 指令生成器
 */
public class MipsEmitter {
    private MipsModule module;

    /**
     * 保留 $t9 用来地址计算
     */
    private static final MipsReg RESERVE = MipsReg.T9;

    public MipsEmitter(MipsModule module) {
        this.module = module;
    }

    /**
     * 把一个 mips 指令写到 mips module 中
     */
    public void emit(MipsOpcode opcode, MipsOperand... operands) {
        module.addText(new MipsInstruction(opcode, operands));
    }

    /**
     * dst = base + offset
     */
    public void emitCalAddr(MipsReg dst, MipsReg base, long offset) {
        if (fitsSigned16(offset)) {
            emit(MipsOpcode.ADDIU, dst, base, new MipsImm((int) offset));
        }
        else {
            // li $t9, imm
            emit(MipsOpcode.LI, RESERVE, new MipsImm(Math.toIntExact(offset)));
            emit(MipsOpcode.ADDU, dst, base, RESERVE);
        }
    }

    /**
     * lw, lbu 等等
     */
    public void emitLoad(MipsOpcode opcode, MipsReg dst, MipsReg base, long offset) {
        if (fitsSigned16(offset)) {
            emit(opcode, dst, new MipsAddr(base, (int) offset));
        }
        else {
            // li $t9, offset
            // addu $t9, base, $t9
            emitCalAddr(RESERVE, base, offset);
            emit(opcode, dst, new MipsAddr(RESERVE, 0));
        }
    }

    /**
     * sw, sbu 等等
     */
    public void emitStore(MipsOpcode opcode, MipsReg src, MipsReg base, long offset) {
        if (fitsSigned16(offset)) {
            emit(opcode, src, new MipsAddr(base, (int) offset));
        }
        else {
            emitCalAddr(RESERVE, base, offset);
            emit(opcode, src, new MipsAddr(RESERVE, 0));
        }
    }

    // HELPER //

    /**
     * 是否能用 imm16 表示
     */
    private boolean fitsSigned16(long value) {
        return value >= Short.MIN_VALUE
                && value <= Short.MAX_VALUE;
    }
}
