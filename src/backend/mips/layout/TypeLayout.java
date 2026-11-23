package backend.mips.layout;

import midend.ir.type.ArrayType;
import midend.ir.type.IRType;
import midend.ir.type.IntegerType;
import midend.ir.type.PointerType;

public class TypeLayout {

    /**
     * @param type IRType
     * @return byte
     */
    public long sizeof(IRType type) {
        if (type instanceof IntegerType integerType) {
            return switch (integerType.getWidth()) {
                case 1, 8 -> 1; // boolean, char
                case 32 -> 4; // int
                default -> throw new UnsupportedOperationException(
                        "Invalid integer width"
                );
            };
        }

        if (type instanceof PointerType) {
            return 4;
        }

        if (type instanceof ArrayType arrayType) {
            return arrayType.getLen() * sizeof(arrayType.getElemType());
        }

        throw new UnsupportedOperationException(
                "Unsupported IR type: " + type
        );
    }

    public int alignof(IRType type) {
        if (type instanceof IntegerType integerType) {
            return switch (integerType.getWidth()) {
                case 1, 8 -> 1;
                case 32 -> 4;
                default -> throw new UnsupportedOperationException(
                        "Invalid integer width"
                );
            };
        }

        if (type instanceof PointerType) {
            return 4;
        }

        if (type instanceof ArrayType arrayType) {
            return alignof(arrayType.getElemType());
        }

        throw new UnsupportedOperationException(
                "Unsupported IR type: " + type
        );
    }

    /**
     * 将 offset 对齐到 alignment 的整数倍
     */
    public long alignup(long offset, int alignment) {
        return (offset + alignment - 1) / alignment * alignment;
    }
}
