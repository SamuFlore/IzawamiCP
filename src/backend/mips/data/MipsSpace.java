package backend.mips.data;

/**
 * .space [n]，申请 n 个字节未初始化的空间
 */
public class MipsSpace implements MipsDataItem {
    private int size;

    /**
     * .space [size]
     */
    public MipsSpace(int size) {
        this.size = size;
    }

    public int getSize() {
        return size;
    }
}
