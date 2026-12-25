package midend.generator;

import frontend.lexer.TokenType;
import midend.ir.value.Value;

/**
 * 源语言运算符对应的计算公式
 */
public final class ScalarOperators {
    private ScalarOperators() {}

    /**
     * 在此处新增一元计算！
     */
    public static <T extends Value> T unary(ScalarOps<T> ops, TokenType op, T a) {
        return switch (op) {
            case PLUS -> a;
            case MINU -> ops.neg(a);
            case NOT -> ops.logicalNot(a);
            default -> throw new UnsupportedOperationException("Unknown unary operator: " + op);
        };
    }

    /**
     * 在此处新增二元计算！
     */
    public static <T extends Value> T arithmetic(ScalarOps<T> ops, TokenType op, T a, T b) {
        return switch (op) {
            case PLUS -> ops.add(a, b);
            case MINU -> ops.sub(a, b);
            case MULT -> ops.mul(a, b);
            case DIV -> ops.div(a, b);
            case MOD -> ops.rem(a, b);
            default -> throw new UnsupportedOperationException("Unknown binary operator: " + op);
        };
    }

    /**
     * 在此处新增比较计算！
     */
    public static <T extends Value> T comparison(ScalarOps<T> ops, TokenType op, T a, T b) {
        T result = switch (op) {
            case EQL -> ops.eq(a, b);
            case NEQ -> ops.ne(a, b);
            case LSS -> ops.lt(a, b);
            case LEQ -> ops.le(a, b);
            case GRE -> ops.gt(a, b);
            case GEQ -> ops.ge(a, b);
            default -> throw new UnsupportedOperationException("Unknown comparison operator: " + op);
        };

        return ops.toInt(result);
    }
}