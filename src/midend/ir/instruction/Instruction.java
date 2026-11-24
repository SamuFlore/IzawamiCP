package midend.ir.instruction;

import midend.ir.type.IRType;
import midend.ir.value.Value;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * 指令基类
 */
public abstract class Instruction extends Value {
    /**
     * 操作数
     */
    private List<Value> operands;

    /**
     * @param operands 可变数量的操作数
     */
    public Instruction(IRType type, String name, Value... operands) {
        super(type, name);
        this.operands = new ArrayList<>(Arrays.asList(operands));
    }

    public List<Value> getOperands() {
        return operands;
    }

    /**
     * 是否能作为 basic block 的终结语句
     */
    public boolean isTerminator() {
        return false;
    }

    public abstract String getOpcode();
}
