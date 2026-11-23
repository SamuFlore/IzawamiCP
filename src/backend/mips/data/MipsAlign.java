package backend.mips.data;

/**
 * .align x 的意思是以 2^x 字节对齐
 */
public class MipsAlign implements MipsDataItem{
    private final int power;

    /**
     * .align [power]
     */
    public MipsAlign(int power) {
        this.power = power;
    }

    public int getPower() {
        return power;
    }
}
