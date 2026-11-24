package backend.mips.instruction;

import backend.mips.operand.MipsOperand;

import java.util.List;

/**
 * 一条 MIPS 指令
 */
public class MipsInstruction implements MipsTextItem {
    private MipsOpcode opcode;
    private List<MipsOperand> operands;

    public MipsInstruction(MipsOpcode opcode, MipsOperand... operands) {
        this.opcode = opcode;
        this.operands = List.of(operands);
    }

    public MipsOpcode getOpcode() {
        return opcode;
    }

    public List<MipsOperand> getOperands() {
        return operands;
    }
}
