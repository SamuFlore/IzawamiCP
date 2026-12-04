package midend.ir;

import midend.ir.instruction.Instruction;
import midend.ir.type.IRTypes;
import midend.ir.value.Value;
import midend.optimize.analysis.CFG;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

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
        int size = instructions.size();

        if (index < 0 || index > size) {
            throw new IndexOutOfBoundsException(index);
        }

        if (isTerminated() && index == size) {
            throw new IllegalArgumentException(
                    "Cannot insert after terminator"
            );
        }

        if (instr.isTerminator()
                && (index != size || isTerminated())) {
            throw new IllegalArgumentException(
                    "Invalid terminator position"
            );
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

    /**
     * 清空基本块中的指令，同时注销操作数的 Use，用于整体删除不可达基本块
     */
    public void clearInstructions() {
        for (Instruction instr : instructions) {
            instr.detachFromParent();
        }

        instructions.clear();
    }

    /**
     * 将指令移动到目标基本块的终结指令之前
     */
    public void moveInstrBeforeTerminator(Instruction instr, BasicBlock target) {
        instructions.remove(instr);
        instr.detachFromParent();
        target.insertInstr(target.getInstructions().size() - 1, instr);
    }

    /**
     * 将 after 之后的全部指令移动到 target
     */
    public void moveTailTo(Instruction after, BasicBlock target) {
        int start = instructions.indexOf(after) + 1;
        List<Instruction> tail = new ArrayList<>(instructions.subList(start, instructions.size()));

        instructions.subList(start, instructions.size()).clear();

        for (Instruction instr : tail) {
            instr.detachFromParent();
            target.addInstr(instr);
        }
    }
}
