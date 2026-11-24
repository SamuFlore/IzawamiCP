package midend.ir.instruction;

import midend.ir.type.IRTypes;
import midend.ir.type.IntegerType;
import midend.ir.value.Value;

/**
 * %name = icmp PREDICATE TYPE OPERAND1, OPERAND2
 */
public class ICmpInstr extends Instruction {
    private ICmpPredicate predicate;

    public ICmpInstr(ICmpPredicate predicate, Value operand1, Value operand2, String name) {
        super(IRTypes.I1, name, operand1, operand2);

        if (!(operand1.getType() instanceof IntegerType)
                || !operand1.getType().equals(operand2.getType())) {
            throw new IllegalArgumentException(
                    "ICMP: operands' type must be the same integer"
            );
        }
        this.predicate = predicate;
    }

    public ICmpPredicate getPredicate() {
        return predicate;
    }

    public Value getOperand1() {
        return getOperands().get(0);
    }

    public Value getOperand2() {
        return getOperands().get(1);
    }

    @Override
    public String getOpcode() {
        return "icmp";
    }
}
