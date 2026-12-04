package midend.ir.instruction;

import midend.ir.BasicBlock;
import midend.ir.type.IRType;
import midend.ir.value.Use;
import midend.ir.value.Value;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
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
     * 该 instr 所处的 basic block
     */
    private BasicBlock parent;

    /**
     * @param operands 可变数量的操作数
     */
    public Instruction(IRType type, String name, Value... operands) {
        super(type, name);
        this.operands = new ArrayList<>(Arrays.asList(operands));
    }

    public List<Value> getOperands() {
        return Collections.unmodifiableList(operands);
    }

    /**
     * 是否能作为 basic block 的终结语句
     */
    public boolean isTerminator() {
        return false;
    }

    public abstract String getOpcode();


    /**
     * 替换一个操作数，同时维护 Use-Def 关系
     */
    public void setOperand(int index, Value replacement) {
        Value old = operands.get(index);

        if (old == replacement) {
            return;
        }

        if (!old.getType().equals(replacement.getType())) {
            throw new IllegalArgumentException(
                    "Operand type mismatch"
            );
        }

        Use use = new Use(this, index);

        if (parent != null) {
            old.removeUse(use);
        }

        operands.set(index, replacement);

        if (parent != null) {
            replacement.addUse(use);
        }
    }


    public BasicBlock getParent() {
        return parent;
    }

    /**
     * 指令插入基本块时调用
     */
    public void attachTo(BasicBlock block) {
        if (parent != null) {
            throw new IllegalStateException(
                    "Instruction already attached"
            );
        }

        parent = block;

        for (int i = 0; i < operands.size(); i++) {
            operands.get(i).addUse(new Use(this, i));
        }
    }

    /**
     * 指令从基本块中移除时调用
     */
    public void detachFromParent() {
        if (parent == null) {
            throw new IllegalStateException(
                    "Instruction not attached"
            );
        }

        for (int i = 0; i < operands.size(); i++) {
            operands.get(i).removeUse(new Use(this, i));
        }

        parent = null;
    }

    protected void addOperand(Value value) {
        int index = operands.size();
        operands.add(value);

        if (parent != null) {
            value.addUse(new Use(this, index));
        }
    }

    public void eraseFromParent() {
        if (parent == null) {
            throw new IllegalStateException(
                    "Instruction has no parent"
            );
        }
        parent.removeInstr(this);
    }

    /**
     * 清除指令对所有操作数的引用
     */
    public void dropAllReferences() {
        if (parent != null) {
            for (int i = 0; i < operands.size(); i++) {
                operands.get(i).removeUse(new Use(this, i));
            }
        }
        operands.clear();
    }

}
