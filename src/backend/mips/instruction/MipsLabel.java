package backend.mips.instruction;

/**
 * 标签定义
 */
public class MipsLabel implements MipsTextItem {
    private String name;

    public MipsLabel(String name) {
        this.name = name;
    }

    public String getName() {
        return name;
    }
}
