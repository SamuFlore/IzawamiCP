package midend.ir.instruction;

import midend.ir.type.IRType;
import midend.ir.type.PointerType;

/**
 * (IRTYPE*)NAME = alloca IRTYPE
 */
public class AllocaInstr extends Instruction{
    private IRType allocaType;
    public AllocaInstr(IRType allocaType, String name) {
        super(new PointerType(allocaType), name);
        this.allocaType = allocaType;
    }

    public IRType getAllocaType() {
        return allocaType;
    }

    @Override
    public String getOpcode() {
        return "alloca";
    }
}
