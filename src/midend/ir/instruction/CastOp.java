package midend.ir.instruction;

public enum CastOp {
    ZEXT("zext"),
    TRUNC("trunc");

    private final String opcode;

    CastOp(String opcode) {
        this.opcode = opcode;
    }

    public String getOpcode() {
        return opcode;
    }
}

