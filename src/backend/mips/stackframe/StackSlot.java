package backend.mips.stackframe;

/**
 * 为编译器产生的临时值分配的栈空间，统一大小
 */
public class StackSlot {
    private final long offset;

    public StackSlot(long offset) {
        this.offset = offset;
    }

    public long getOffset() {
        return offset;
    }
}