package backend.mips.data;

/**
 * 数据段标签
 */
public class MipsDataLabel implements MipsDataItem {
    private String name;

    /**
     * name:
     */
    public MipsDataLabel(String name) {
        this.name = name;
    }

    public String getName() {
        return name;
    }
}
