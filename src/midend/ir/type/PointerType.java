package midend.ir.type;


import java.util.Objects;

public class PointerType extends IRType {

    /**
     * 这是指针类型指向的类型
     */
    private IRType pointeeType;

    public PointerType(IRType pointeeType) {
        if (!isPointeeValid(pointeeType)) {
            throw new IllegalArgumentException(
                    "Invalid pointer target type: " + pointeeType
            );
        }
        this.pointeeType = pointeeType;
    }

    public IRType getPointeeType() {
        return this.pointeeType;
    }

    @Override
    public String toString() {
        return pointeeType + "*";
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof PointerType other)) {
            return false;
        }
        return pointeeType.equals(other.pointeeType);
    }

    @Override
    public int hashCode() {
        return Objects.hash(pointeeType);
    }

    private boolean isPointeeValid(IRType pointeeType) {
        if (pointeeType instanceof VoidType
                || pointeeType instanceof LabelType) {
            return false;
        }
        return true;
    }
}
