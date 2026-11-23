package backend.mips.stackframe;

/**
 * 表示一片内存空间的基本信息
 */
public class StackObject {
    private long offset;
    private long size;
    private int align;

    public StackObject(long offset, long size, int align) {
        this.offset = offset;
        this.size = size;
        this.align = align;
    }

    public long getOffset() {
        return offset;
    }

    public long getSize() {
        return size;
    }

    public int getAlign() {
        return align;
    }
}
