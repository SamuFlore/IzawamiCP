package midend.generator;

import midend.builder.IRBuilder;
import midend.ir.instruction.BinaryOp;
import midend.ir.instruction.CastOp;
import midend.ir.instruction.ICmpPredicate;
import midend.ir.type.IntegerType;
import midend.ir.value.ConstInt;
import midend.ir.value.Value;

/**
 * 运行时标量运算，生成 LLVM IR
 */
public final class IRScalarOps implements ScalarOps<Value> {
    private final IRBuilder builder;

    public IRScalarOps(IRBuilder builder) {
        this.builder = builder;
    }

    @Override
    public ConstInt constantLike(Value operand, long value) {
        return ScalarOps.constant((IntegerType) operand.getType(), value);
    }

    /**
     * 构建一个运算符为 op 的二元运算 LLVM
     */
    @Override
    public Value binary(BinaryOp op, Value a, Value b) {
        return builder.buildBinary(op, a, b);
    }

    /**
     * 构建一个谓词为 predicate 的二元比较 LLVM
     */
    @Override
    public Value compare(ICmpPredicate predicate, Value a, Value b) {
        return builder.buildICmp(predicate, a, b);
    }

    @Override
    public Value convertInteger(Value value, IntegerType target) {
        IntegerType source = (IntegerType) value.getType();
        if (source.equals(target)) {
            return value;
        }
        CastOp op = source.getWidth() < target.getWidth() ? CastOp.ZEXT : CastOp.TRUNC;
        return builder.buildCast(op, value, target);
    }
}