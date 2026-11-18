package midend.ir.instruct;

import midend.ir.type.IRTypes;

public class UnreachableInstr extends Instruction {
    public UnreachableInstr() {
        super(IRTypes.VOID, null);
    }

    @Override
    public String getOpcode() {
        return "unreachable";
    }

    @Override
    public boolean isTerminator() {
        return true;
    }
}
