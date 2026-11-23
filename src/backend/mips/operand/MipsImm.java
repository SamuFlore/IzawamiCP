package backend.mips.operand;

public class MipsImm implements MipsOperand {
    private int value;

    public MipsImm(int value) {
        this.value = value;
    }

    public int getValue() {
        return value;
    }
}
