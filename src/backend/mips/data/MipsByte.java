package backend.mips.data;

/**
 * 字节，8 位
 */
public class MipsByte implements MipsDataItem {
    private byte[] values;

    /**
     * .byte [data1], [data2], ...
     */
    public MipsByte(byte... values) {
        this.values = values;
    }

    public byte[] getValues() {
        return values;
    }
}
