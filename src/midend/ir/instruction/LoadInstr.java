package midend.ir.instruction;

import midend.ir.type.IRType;
import midend.ir.type.PointerType;
import midend.ir.value.Value;

/**
 * (IRTYPE)NAME = load IRTYPE, IRTYPE* ADDR_NAME
 */
public class LoadInstr extends Instruction {
    public LoadInstr(Value pointer, String name) {
        super(getPointeeType(pointer), name, pointer);
    }

    private static IRType getPointeeType(Value pointer) {
        return ((PointerType) pointer.getType()).getPointeeType();
    }

    public Value getPointer() {
        return getOperands().get(0);
    }

    @Override
    public String getOpcode() {
        return "load";
    }
}
