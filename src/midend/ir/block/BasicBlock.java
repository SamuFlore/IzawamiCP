package midend.ir.block;

import midend.ir.instruct.Instruction;
import midend.ir.type.IRTypes;
import midend.ir.value.Value;

import java.util.ArrayList;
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
        instructions.add(instr);
    }

    public void insertInstr(int index, Instruction instr) {
        instructions.add(index, instr);
    }

    public List<Instruction> getInstructions() {
        return instructions;
    }

    public boolean isTerminated() {
        return !instructions.isEmpty()
                && instructions.get(instructions.size() - 1).isTerminator();
    }

    public Instruction getTerminator() {
        return isTerminated() ? instructions.get(instructions.size() - 1) : null;
    }
}
