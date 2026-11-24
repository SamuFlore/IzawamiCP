package midend.ir.instruction;

import midend.ir.type.IRTypes;
import midend.ir.value.Value;

/**
 * (VOID)null = store IRTYPE VALUE, IRTYPE* NAME
 */
public class StoreInstr extends Instruction {
    public StoreInstr(Value value, Value pointer) {
        super(IRTypes.VOID, null, value, pointer);
    }

    public Value getValue() {
        return getOperands().get(0);
    }

    public Value getPointer() {
        return getOperands().get(1);
    }

    @Override
    public String getOpcode() {
        return "store";
    }
}
