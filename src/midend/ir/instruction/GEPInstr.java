package midend.ir.instruction;

import midend.ir.type.ArrayType;
import midend.ir.type.IRType;
import midend.ir.type.PointerType;
import midend.ir.value.Value;

import java.util.List;

public class GEPInstr extends Instruction {
    /**
     * @param pointer 起始地址
     * @param indices 偏移量（可能有多个）
     */
    public GEPInstr(Value pointer, List<Value> indices, String name) {
        super(getResType(pointer, indices), name, createOperands(pointer, indices));
    }

    private static PointerType getResType(Value ptr, List<Value> indices) {
        IRType type = ((PointerType) ptr.getType()).getPointeeType();
        for (int i = 1; i < indices.size(); i++) { // indices[0] 负责数组间偏移
            type = ((ArrayType) type).getElemType();
        }
        return new PointerType(type);
    }

    private static Value[] createOperands(Value ptr, List<Value> indices) {
        Value[] operands = new Value[indices.size() + 1];
        operands[0] = ptr;
        for (int i = 0; i < indices.size(); i++) {
            operands[i + 1] = indices.get(i);
        }
        return operands;
    }

    public Value getPointer() {
        return getOperands().get(0);
    }

    public List<Value> getIndices() {
        return getOperands().subList(1, getOperands().size());
    }

    /**
     * @return 数组指针类型的 referenced type
     */
    public IRType getSourceType() {
        return ((PointerType) getPointer().getType()).getPointeeType();
    }

    @Override
    public String getOpcode() {
        return "getelementptr";
    }
}
