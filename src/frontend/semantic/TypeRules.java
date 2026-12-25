package frontend.semantic;

import frontend.lexer.TokenType;

/**
 * 统一存储运算时的类型规则
 */
public final class TypeRules {
    private TypeRules() {}

    public static boolean isIntOrChar(ValueType type) {
        return type == ValueType.INT || type == ValueType.CHAR;
    }

    /**
     * 一元运算的类型规则
     */
    public static ValueType unary(TokenType op, ValueType operand) {
        return switch (op) {
            case PLUS, MINU -> isIntOrChar(operand) ? operand : ValueType.ERROR;
            case NOT -> isIntOrChar(operand) ? ValueType.INT : ValueType.ERROR;
            default -> throw new UnsupportedOperationException("Unknown unary operator: " + op);
        };
    }

    /**
     * 二元运算时的类型规则
     */
    public static ValueType binary(TokenType op, ValueType left, ValueType right) {
        boolean sameScalar = left == right && isIntOrChar(left);

        return switch (op) {
            case PLUS, MINU, MULT, DIV, MOD -> sameScalar ? left : ValueType.ERROR;
            case EQL, NEQ, LSS, LEQ, GRE, GEQ, AND, OR ->
                    sameScalar ? ValueType.INT : ValueType.ERROR;
            default -> throw new UnsupportedOperationException("Unknown binary operator: " + op);
        };
    }

    /**
     * 强制类型转换时的类型规则
     */
    public static ValueType cast(TokenType target, ValueType operand) {
        if (!isIntOrChar(operand)) {
            return ValueType.ERROR;
        }

        return switch (target) {
            case INTTK -> ValueType.INT;
            case CHARTK -> ValueType.CHAR;
            default -> throw new UnsupportedOperationException("Unknown cast type: " + target);
        };
    }
}