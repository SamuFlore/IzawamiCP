package midend.ir.type;

import java.util.Objects;

public class ArrayType extends IRType {
    private long len;
    /**
     * 元素类型
     */
    private IRType elemType;

    public ArrayType(long len, IRType elemType) {
        if (len < 0) {
            throw new IllegalArgumentException(
                    "Negative array length"
            );
        }
        if (!isElemTypeValid(elemType)) {
            throw new IllegalArgumentException(
                    "Invalid array element type: " + elemType
            );
        }
        this.len = len;
        this.elemType = elemType;
    }

    public long getLen() {
        return len;
    }

    public IRType getElemType() {
        return elemType;
    }

    @Override
    public String toString() {
        return "[" + len + " x " + elemType + "]";
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof ArrayType other)) {
            return false;
        }
        return len == other.len
                && elemType.equals(other.elemType);
    }

    @Override
    public int hashCode() {
        return Objects.hash(len, elemType);
    }

    public boolean isElemTypeValid(IRType elemType) {
        if (elemType instanceof VoidType
                || elemType instanceof FunctionType
                || elemType instanceof LabelType) {
            return false;
        }
        return true;
    }
}
