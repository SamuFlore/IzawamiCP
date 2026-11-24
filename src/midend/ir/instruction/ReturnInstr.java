package midend.ir.instruction;

import midend.ir.type.IRTypes;
import midend.ir.value.Value;

/**
 * (VOID)null = ret [IRTYPE VALUE]
 */
public class ReturnInstr extends Instruction {
    /**
     * @param value 如果有返回值
     */
    public ReturnInstr(Value value) {
        super(IRTypes.VOID, null, value);
    }

    /**
     * 无返回值
     */
    public ReturnInstr() {
        super(IRTypes.VOID, null);
    }

    public boolean hasRetValue() {
        return !getOperands().isEmpty();
    }

    public Value getRetValue() {
        if (!hasRetValue()) {
            return null;
        }
        return getOperands().get(0);
    }

    @Override
    public String getOpcode() {
        return "ret";
    }

    @Override
    public boolean isTerminator() {
        return true;
    }
}
