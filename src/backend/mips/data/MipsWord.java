package backend.mips.data;

/**
 * 字，32 位
 */
public class MipsWord implements MipsDataItem {
    private int[] values;

    /**
     * .word [data1], [data2], ...
     */
    public MipsWord(int... values) {
        this.values = values;
    }

    public int[] getValues() {
        return values;
    }
}
