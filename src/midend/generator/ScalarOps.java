package midend.generator;

import midend.ir.instruction.BinaryOp;
import midend.ir.instruction.ICmpPredicate;
import midend.ir.type.IRTypes;
import midend.ir.type.IntegerType;
import midend.ir.value.ConstInt;
import midend.ir.value.Value;

public interface ScalarOps<T extends Value> {
    T constantLike(T operand, long value);

    T binary(BinaryOp op, T a, T b);

    T compare(ICmpPredicate predicate, T a, T b);

    T convertInteger(T value, IntegerType target);

    static ConstInt constant(IntegerType type, long value) {
        long normalized = switch (type.getWidth()) {
            case 1 -> value & 1;
            case 8 -> value & 0xff;
            case 32 -> (int) value;
            default -> throw new IllegalStateException("Unsupported integer type: " + type);
        };
        return new ConstInt(type, normalized);
    }

    // 算术运算
    default T add(T a, T b) {
        return binary(BinaryOp.ADD, a, b);
    }

    default T sub(T a, T b) {
        return binary(BinaryOp.SUB, a, b);
    }

    default T mul(T a, T b) {
        return binary(BinaryOp.MUL, a, b);
    }

    default T div(T a, T b) {
        return binary(isChar(a) ? BinaryOp.UDIV : BinaryOp.SDIV, a, b);
    }

    default T rem(T a, T b) {
        return binary(isChar(a) ? BinaryOp.UREM : BinaryOp.SREM, a, b);
    }

    // 位运算
    default T and(T a, T b) {
        return binary(BinaryOp.AND, a, b);
    }

    default T or(T a, T b) {
        return binary(BinaryOp.OR, a, b);
    }

    default T xor(T a, T b) {
        return binary(BinaryOp.XOR, a, b);
    }

    default T shl(T a, T b) {
        return binary(BinaryOp.SHL, a, b);
    }

    default T shr(T a, T b) {
        return binary(isChar(a) ? BinaryOp.LSHR : BinaryOp.ASHR, a, b);
    }

    default T ushr(T a, T b) {
        return binary(BinaryOp.LSHR, a, b);
    }

    // 一元运算
    default T neg(T a) {
        return sub(constantLike(a, 0), a);
    }

    default T bitNot(T a) {
        return xor(a, constantLike(a, -1));
    }

    // 比较运算，返回 i1
    default T eq(T a, T b) {
        return compare(ICmpPredicate.EQ, a, b);
    }

    default T ne(T a, T b) {
        return compare(ICmpPredicate.NE, a, b);
    }

    default T lt(T a, T b) {
        return compare(isChar(a) ? ICmpPredicate.ULT : ICmpPredicate.SLT, a, b);
    }

    default T le(T a, T b) {
        return compare(isChar(a) ? ICmpPredicate.ULE : ICmpPredicate.SLE, a, b);
    }

    default T gt(T a, T b) {
        return compare(isChar(a) ? ICmpPredicate.UGT : ICmpPredicate.SGT, a, b);
    }

    default T ge(T a, T b) {
        return compare(isChar(a) ? ICmpPredicate.UGE : ICmpPredicate.SGE, a, b);
    }

    // 类型转换
    default T toInt(T value) {
        return convertInteger(value, IRTypes.I32);
    }

    default T toChar(T value) {
        return convertInteger(value, IRTypes.I8);
    }

    default T toBool(T value) {
        if (value.getType().equals(IRTypes.I1)) {
            return value;
        }
        return ne(value, constantLike(value, 0));
    }

    default T logicalNot(T value) {
        return toInt(eq(value, constantLike(value, 0)));
    }

    private boolean isChar(T value) {
        return value.getType().equals(IRTypes.I8);
    }
}