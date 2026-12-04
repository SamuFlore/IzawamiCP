
package midend.ir.instruction;

import midend.ir.BasicBlock;
import midend.ir.type.IRType;
import midend.ir.value.Value;

/**
 * %name = phi TYPE [value, block], ...
 */
public class PhiInstr extends Instruction {

    public PhiInstr(IRType type, String name) {
        super(type, name);
    }

    public void addIncoming(Value value, BasicBlock block) {
        addOperand(value);
        addOperand(block);
    }

    public int getIncomingCount() {
        return getOperands().size() / 2;
    }

    public Value getIncomingValue(int index) {
        return getOperands().get(index * 2);
    }

    public BasicBlock getIncomingBlock(int index) {
        return (BasicBlock) getOperands().get(index * 2 + 1);
    }

    public Value getIncomingValue(BasicBlock block) {
        for (int i = 0; i < getIncomingCount(); i++) {
            if (getIncomingBlock(i) == block) {
                return getIncomingValue(i);
            }
        }

        throw new IllegalStateException(
                "Missing incoming block"
        );
    }

    @Override
    public String getOpcode() {
        return "phi";
    }
}
