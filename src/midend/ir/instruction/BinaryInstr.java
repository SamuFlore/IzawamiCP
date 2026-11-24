package midend.ir.instruction;

import midend.ir.value.Value;

/**
 * (IRTYPE)NAME = BINARY_OP IRTYPE OPERAND1, OPERAND2
 */
public class BinaryInstr extends Instruction {
    private BinaryOp op;

    public BinaryInstr(BinaryOp op, Value operand1, Value operand2, String name) {
        super(operand1.getType(), name, operand1, operand2);
        this.op = op;
    }

    public BinaryOp getOp() {
        return op;
    }

    public Value getOperand1() {
        return getOperands().get(0);
    }

    public Value getOperand2() {
        return getOperands().get(1);
    }

    @Override
    public String getOpcode() {
        return op.getOpcode();
    }
}
