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
    UREM("urem"),

    /**
     * 按位与
     */
    AND("and"),
    /**
     * 按位或
     */
    OR("or"),
    /**
     * 按位异或
     */
    XOR("xor"),

    /**
     * 左移
     */
    SHL("shl"),
    /**
     * 逻辑右移
     */
    LSHR("lshr"),
    /**
     * 算术右移
     */
    ASHR("ashr");

    private final String opcode;

    BinaryOp(String opcode) {
        this.opcode = opcode;
    }

    public String getOpcode() {
        return opcode;
    }
}