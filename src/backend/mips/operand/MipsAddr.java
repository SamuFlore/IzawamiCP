package backend.mips.operand;

/**
 * 地址：offset(base)
 */
public class MipsAddr implements MipsOperand {
    private MipsReg base;
    private int offset;

    public MipsAddr(MipsReg base, int offset) {
        this.base = base;
        this.offset = offset;
    }

    public MipsReg getBase() {
        return base;
    }

    public int getOffset() {
        return offset;
    }
}
