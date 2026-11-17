package midend.ir.instruct;

import midend.ir.block.BasicBlock;
import midend.ir.type.IRTypes;
import midend.ir.value.Value;

/**
 * (VOID)null = br label %targetBlock
 * <br>
 * <br>
 * (VOID)null = br i1 %cond, label %trueBlock, label %falseBlock
 */
public class BranchInstr extends Instruction {
    private Value cond;
    private BasicBlock target;
    private BasicBlock _true;
    private BasicBlock _false;

    public BranchInstr(BasicBlock target) {
        super(IRTypes.VOID, null, target);
        this.cond = null;
        this.target = target;
        this._true = null;
        this._false = null;
    }
    public BranchInstr(Value cond, BasicBlock t, BasicBlock f) {
        super(IRTypes.VOID, null, cond, t, f);
        if (cond == null
                || !cond.getType().equals(IRTypes.I1)) {
            throw new IllegalArgumentException(
                    "Branch condition type must be i1"
            );
        }
        this.cond = cond;
        this.target = null;
        this._true = t;
        this._false = f;
    }

    public boolean isConditional() {
        return cond != null;
    }

    public Value getCond() {
        return cond;
    }

    public BasicBlock getTarget() {
        return target;
    }

    public BasicBlock getTrueBlock() {
        return _true;
    }

    public BasicBlock getFalseBlock() {
        return _false;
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
