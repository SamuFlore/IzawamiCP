package midend.ir.instruction;

public enum BinaryOp {

    ADD("add"),
    SUB("sub"),
    MUL("mul"),

    /**
     * 有符号除
     */
    SDIV("sdiv"),
    /**
     * 有符号取余
     */
    SREM("srem"),

    /**
     * 无符号除
     */
    UDIV("udiv"),
    /**
     * 无符号取余
     */
    UREM("urem");

    private final String opcode;

    BinaryOp(String opcode) {
        this.opcode = opcode;
    }

    public String getOpcode() {
        return opcode;
    }
}