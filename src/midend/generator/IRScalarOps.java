package midend.generator;

import midend.builder.IRBuilder;
import midend.ir.instruction.BinaryOp;
import midend.ir.instruction.CastOp;
import midend.ir.instruction.ICmpPredicate;
import midend.ir.type.IRTypes;
import midend.ir.type.IntegerType;
import midend.ir.value.ConstInt;
import midend.ir.value.Value;

/**
 * LLVM 运算的封装
 */
public final class IRScalarOps {
    private final IRBuilder builder;

    public IRScalarOps(IRBuilder builder) {
        this.builder = builder;
    }

    // 同类型常量
    public ConstInt constantLike(Value operand, long value) {
        IntegerType type = (IntegerType) operand.getType();
        long normalized = switch (type.getWidth()) {
            case 1 -> value & 1;
            case 8 -> value & 0xff;
            case 32 -> (int) value;
            default -> throw new IllegalStateException("Unsupported integer type: " + type);
        };
        return new ConstInt(type, normalized);
    }

    // 算术运算
    public Value add(Value a, Value b) {
        return builder.buildBinary(BinaryOp.ADD, a, b);
    }

    public Value sub(Value a, Value b) {
        return builder.buildBinary(BinaryOp.SUB, a, b);
    }

    public Value mul(Value a, Value b) {
        return builder.buildBinary(BinaryOp.MUL, a, b);
    }

    public Value div(Value a, Value b) {
        return builder.buildBinary(isChar(a) ? BinaryOp.UDIV : BinaryOp.SDIV, a, b);
    }

    public Value rem(Value a, Value b) {
        return builder.buildBinary(isChar(a) ? BinaryOp.UREM : BinaryOp.SREM, a, b);
    }

    // 位运算
    public Value and(Value a, Value b) {
        return builder.buildBinary(BinaryOp.AND, a, b);
    }

    public Value or(Value a, Value b) {
        return builder.buildBinary(BinaryOp.OR, a, b);
    }

    public Value xor(Value a, Value b) {
        return builder.buildBinary(BinaryOp.XOR, a, b);
    }

    public Value shl(Value a, Value b) {
        return builder.buildBinary(BinaryOp.SHL, a, b);
    }

    public Value shr(Value a, Value b) {
        return builder.buildBinary(isChar(a) ? BinaryOp.LSHR : BinaryOp.ASHR, a, b);
    }

    public Value ushr(Value a, Value b) {
        return builder.buildBinary(BinaryOp.LSHR, a, b);
    }

    // 一元运算
    public Value neg(Value a) {
        return sub(constantLike(a, 0), a);
    }

    public Value bitNot(Value a) {
        return xor(a, constantLike(a, -1));
    }

    // 比较运算
    public Value eq(Value a, Value b) {
        return builder.buildICmp(ICmpPredicate.EQ, a, b);
    }

    public Value ne(Value a, Value b) {
        return builder.buildICmp(ICmpPredicate.NE, a, b);
    }

    public Value lt(Value a, Value b) {
        return builder.buildICmp(isChar(a) ? ICmpPredicate.ULT : ICmpPredicate.SLT, a, b);
    }

    public Value le(Value a, Value b) {
        return builder.buildICmp(isChar(a) ? ICmpPredicate.ULE : ICmpPredicate.SLE, a, b);
    }

    public Value gt(Value a, Value b) {
        return builder.buildICmp(isChar(a) ? ICmpPredicate.UGT : ICmpPredicate.SGT, a, b);
    }

    public Value ge(Value a, Value b) {
        return builder.buildICmp(isChar(a) ? ICmpPredicate.UGE : ICmpPredicate.SGE, a, b);
    }

    // 类型转换
    public Value convertInteger(Value value, IntegerType target) {
        IntegerType source = (IntegerType) value.getType();
        if (source.equals(target)) {
            return value;
        }
        CastOp op = source.getWidth() < target.getWidth() ? CastOp.ZEXT : CastOp.TRUNC;
        return builder.buildCast(op, value, target);
    }

    public Value toInt(Value value) {
        return convertInteger(value, IRTypes.I32);
    }

    public Value toChar(Value value) {
        return convertInteger(value, IRTypes.I8);
    }

    public Value toBool(Value value) {
        if (value.getType().equals(IRTypes.I1)) {
            return value;
        }
        return ne(value, constantLike(value, 0));
    }

    public Value logicalNot(Value value) {
        return toInt(eq(value, constantLike(value, 0)));
    }

    private boolean isChar(Value value) {
        return value.getType().equals(IRTypes.I8);
    }
}