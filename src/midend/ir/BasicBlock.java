package midend.ir;

import midend.ir.instruction.Instruction;
import midend.ir.type.IRTypes;
import midend.ir.value.Value;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 基本块属于值，类型是 label，其名字为 label 的名字，内含若干指令
 */
public class BasicBlock extends Value {
    private List<Instruction> instructions;

    public BasicBlock(String name) {
        super(IRTypes.LABEL, name);
        this.instructions = new ArrayList<>();
    }

    public void addInstr(Instruction instr) {
        if (isTerminated()) {
            throw new IllegalArgumentException(
                    "Basic Block is terminated"
            );
        }
        instr.attachTo(this);
        instructions.add(instr);
    }


    public void insertInstr(int index, Instruction instr) {
        if (index < 0 || index > instructions.size()) {
            throw new IndexOutOfBoundsException(index);
        }
        instr.attachTo(this);
        instructions.add(index, instr);
    }

    public List<Instruction> getInstructions() {
        return Collections.unmodifiableList(instructions);
    }

    /**
     * 删除一条没有被使用的指令
     */
    public void removeInstr(Instruction instr) {
        if (instr.getParent() != this || !instructions.contains(instr)) {
            throw new IllegalArgumentException(
                    "Instruction not in this block"
            );
        }

        if (instr.hasUses()) {
            throw new IllegalStateException(
                    "Instruction still has uses"
            );
        }
        instr.detachFromParent();
        instructions.remove(instr);
    }

    public boolean isTerminated() {
        return !instructions.isEmpty()
                && instructions.get(instructions.size() - 1).isTerminator();
    }

    public Instruction getTerminator() {
        return isTerminated() ? instructions.get(instructions.size() - 1) : null;
    }
}
