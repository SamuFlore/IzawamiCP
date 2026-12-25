package midend.generator;

import midend.ir.instruction.BinaryOp;
import midend.ir.instruction.ICmpPredicate;
import midend.ir.type.IRTypes;
import midend.ir.type.IntegerType;
import midend.ir.value.ConstInt;

/**
 * 编译期标量运算，直接计算定宽整数的值
 */
public final class ConstScalarOps implements ScalarOps<ConstInt> {
    @Override
    public ConstInt constantLike(ConstInt operand, long value) {
        return ScalarOps.constant((IntegerType) operand.getType(), value);
    }

    /**
     * 不生成 LLVM，直接算出
     */
    @Override
    public ConstInt binary(BinaryOp op, ConstInt a, ConstInt b) {
        long u1 = unsignedValue(a);
        long u2 = unsignedValue(b);

        long result = switch (op) {
            case ADD -> u1 + u2;
            case SUB -> u1 - u2;
            case MUL -> u1 * u2;
            case SDIV -> signedValue(a) / signedValue(b);
            case SREM -> signedValue(a) % signedValue(b);
            case UDIV -> u1 / u2;
            case UREM -> u1 % u2;
            case AND -> u1 & u2;
            case OR -> u1 | u2;
            case XOR -> u1 ^ u2;
            case SHL -> u1 << u2;
            case LSHR -> u1 >>> u2;
            case ASHR -> signedValue(a) >> u2;
        };

        return constantLike(a, result);
    }

    @Override
    public ConstInt compare(ICmpPredicate predicate, ConstInt a, ConstInt b) {
        long u1 = unsignedValue(a);
        long u2 = unsignedValue(b);

        boolean result = switch (predicate) {
            case EQ -> u1 == u2;
            case NE -> u1 != u2;
            case ULT -> u1 < u2;
            case ULE -> u1 <= u2;
            case UGT -> u1 > u2;
            case UGE -> u1 >= u2;
            case SLT -> signedValue(a) < signedValue(b);
            case SLE -> signedValue(a) <= signedValue(b);
            case SGT -> signedValue(a) > signedValue(b);
            case SGE -> signedValue(a) >= signedValue(b);
        };

        return ScalarOps.constant(IRTypes.I1, result ? 1 : 0);
    }

    @Override
    public ConstInt convertInteger(ConstInt value, IntegerType target) {
        return ScalarOps.constant(target, unsignedValue(value));
    }

    private long unsignedValue(ConstInt value) {
        int width = ((IntegerType) value.getType()).getWidth();
        return value.getValue() & ((1L << width) - 1);
    }

    private long signedValue(ConstInt value) {
        int width = ((IntegerType) value.getType()).getWidth();
        long sign = 1L << (width - 1);
        return (unsignedValue(value) ^ sign) - sign;
    }
}