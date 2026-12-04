
package midend.optimize.analysis;

import midend.ir.GlobalVar;
import midend.ir.instruction.*;
import midend.ir.type.ArrayType;
import midend.ir.type.IRType;
import midend.ir.value.ConstInt;
import midend.ir.value.Value;

/**
 * 别名分析，即两个不同名的指针可能指向同一片内存
 */
public class AliasAnalysis {

    public Value getBase(Value pointer) {
        while (pointer instanceof GEPInstr gep) {
            pointer = gep.getPointer();
        }

        return pointer;
    }

    public boolean mayAlias(Value a, Value b) {
        Value baseA = getBase(a);
        Value baseB = getBase(b);

        if (baseA == baseB) {
            return true;
        }

        return !(isMemoryObject(baseA) && isMemoryObject(baseB));
    }

    private boolean isMemoryObject(Value value) {
        return value instanceof AllocaInstr || value instanceof GlobalVar;
    }

    /**
     * 判断指针是否一定指向已分配对象内部的有效位置
     */
    public boolean isDereferenceable(Value pointer) {
        if (isMemoryObject(pointer)) {
            return true;
        }

        if (!(pointer instanceof GEPInstr gep) || !isDereferenceable(gep.getPointer())) {
            return false;
        }

        IRType type = gep.getSourceType();

        for (int i = 0; i < gep.getIndices().size(); i++) {
            if (!(gep.getIndices().get(i) instanceof ConstInt constant)) {
                return false;
            }

            int index = (int) constant.getValue();

            if (i == 0) {
                // 不允许跨越当前指针指向的对象
                if (index != 0) {
                    return false;
                }
            }
            else {
                if (!(type instanceof ArrayType array) || index < 0 || index >= array.getLen()) {
                    return false;
                }

                type = array.getElemType();
            }
        }

        return true;
    }

    /**
     * 判断一条指令是否可能修改指定指针指向的内存
     */
    public boolean mayWrite(Instruction instr, Value pointer, FunctionEffects effects) {
        if (instr instanceof StoreInstr store) {
            return mayAlias(store.getPointer(), pointer);
        }

        if (instr instanceof CallInstr call) {
            if (effects.isPure(call.getCallee())) {
                return false;
            }

            if (call.getCallee().isDeclare()) {
                return switch (call.getCallee().getName()) {
                    case "get_int", "get_char", "put_int", "put_char", "put_string" -> false;
                    case "get_string" -> mayAlias(call.getRArgs().get(0), pointer);
                    default -> true;
                };
            }

            return true;
        }

        return false;
    }
}
