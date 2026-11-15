package midend.ir.type;

import java.util.Objects;

public class IntegerType extends IRType {
    private int width; // 位宽

    /**
     *
     * @param width 位宽
     */
    public IntegerType(int width) {
        this.width = width;
    }

    public int getWidth() {
        return this.width;
    }

    @Override
    public String toString() {
        return "i" + width;
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof IntegerType other)) {
            return false;
        }
        return width == other.getWidth();
    }

    @Override
    public int hashCode() {
        return Objects.hash(width);
    }
}
