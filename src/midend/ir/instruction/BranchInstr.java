
package midend.ir.instruction;

import midend.ir.BasicBlock;
import midend.ir.type.IRTypes;
import midend.ir.value.Value;

public class BranchInstr extends Instruction {
    public BranchInstr(BasicBlock target) {
        super(IRTypes.VOID, null, target);
    }

    public BranchInstr(Value cond, BasicBlock t, BasicBlock f) {
        super(IRTypes.VOID, null, cond, t, f);

        if (cond == null || !cond.getType().equals(IRTypes.I1)) {
            throw new IllegalArgumentException(
                    "Branch condition type must be i1"
            );
        }
    }

    public boolean isConditional() {
        return getOperands().size() == 3;
    }

    public Value getCond() {
        return isConditional() ? getOperands().get(0) : null;
    }

    public BasicBlock getTarget() {
        return isConditional() ? null : (BasicBlock) getOperands().get(0);
    }

    public BasicBlock getTrueBlock() {
        return isConditional() ? (BasicBlock) getOperands().get(1) : null;
    }

    public BasicBlock getFalseBlock() {
        return isConditional() ? (BasicBlock) getOperands().get(2) : null;
    }

    @Override
    public boolean isTerminator() {
        return true;
    }

    @Override
    public String getOpcode() {
        return "br";
    }
}
