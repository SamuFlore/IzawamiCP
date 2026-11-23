package backend.mips.operand;

/**
 * 标签作为操作数
 */
public class MipsLabelOp implements MipsOperand {
    private String name;

    public MipsLabelOp(String name) {
        this.name = name;
    }

    public String getName() {
        return name;
    }
}
