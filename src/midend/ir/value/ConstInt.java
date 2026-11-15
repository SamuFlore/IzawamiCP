package midend.ir.value;

import midend.ir.type.IntegerType;

import java.util.Objects;

public class ConstInt extends Const {
    private long value;

    public ConstInt(IntegerType type, long value) {
        super(type);
        this.value = value;
    }

    public long getValue() {
        return value;
    }

    @Override
    public String toString() {
        return Long.toString(value);
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }

        if (!(obj instanceof ConstInt other)) {
            return false;
        }

        return value == other.value
                && getType().equals(other.getType());
    }

    @Override
    public int hashCode() {
        return Objects.hash(getType(), value);
    }
}
