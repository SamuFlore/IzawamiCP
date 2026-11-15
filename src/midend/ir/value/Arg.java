package midend.ir.value;

import midend.ir.type.IRType;

/**
 * 函数参数
 */
public class Arg extends Value {
    private int index;

    public Arg(IRType type, String name, int index) {
        super(type, name);
        if (index < 0) {
            throw new IllegalArgumentException(
                    "Negative argument index"
            );
        }
        this.index = index;
    }

    public int getIndex() {
        return index;
    }
}
