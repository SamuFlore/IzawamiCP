package midend.ir.constant;

import frontend.ast.Node;
import frontend.ast.decl.BType;
import frontend.ast.exp.AddExp;
import frontend.ast.exp.ConstExp;
import frontend.ast.exp.Exp;
import frontend.ast.exp.LVal;
import frontend.ast.exp.MulExp;
import frontend.ast.exp.Number;
import frontend.ast.exp.PrimaryExp;
import frontend.ast.exp.UnaryExp;
import frontend.ast.exp.UnaryOp;
import frontend.ast.token.TokenNode;
import frontend.lexer.Token;
import frontend.lexer.TokenType;
import frontend.semantic.SemanticModel;
import frontend.semantic.Symbol;
import frontend.semantic.SymbolType;
import midend.ir.type.IRTypes;
import midend.ir.type.IntegerType;
import midend.ir.value.ConstInt;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * 常量表达式计算器
 */
public class ConstExprEvaluator {
    private SemanticModel semanticModel;
    private final Map<Symbol, ConstInt> constValues = new IdentityHashMap<>();

    public ConstExprEvaluator(SemanticModel semanticModel) {
        this.semanticModel = semanticModel;
    }

    public void bind(Symbol symbol, ConstInt value) {
        constValues.put(symbol, value);
    }

    /**
     * ConstExp → AddExp
     */
    public ConstInt evalConstExp(ConstExp exp) {
        return evalAddExp((AddExp) exp.getChildren().get(0));
    }

    /**
     * Exp → AddExp
     */
    private ConstInt evalExp(Exp exp) {
        return evalAddExp((AddExp) exp.getChildren().get(0));
    }

    /**
     * AddExp → MulExp | AddExp ('+' | '−') MulExp
     */
    private ConstInt evalAddExp(AddExp exp) {
        List<Node> children = exp.getChildren();

        if (children.size() == 1) {
            return evalMulExp((MulExp) children.get(0));
        }

        ConstInt left = evalAddExp((AddExp) children.get(0));
        Token op = ((TokenNode) children.get(1)).getToken();
        ConstInt right = evalMulExp((MulExp) children.get(2));

        return evalBinary(op, left, right);
    }

    /**
     * MulExp → UnaryExp | MulExp ('*' | '/' | '%') UnaryExp
     */
    private ConstInt evalMulExp(MulExp exp) {
        List<Node> children = exp.getChildren();

        if (children.size() == 1) {
            return evalUnaryExp((UnaryExp) children.get(0));
        }

        ConstInt left = evalMulExp((MulExp) children.get(0));
        Token op = ((TokenNode) children.get(1)).getToken();
        ConstInt right = evalUnaryExp((UnaryExp) children.get(2));

        return evalBinary(op, left, right);
    }

    /**
     * UnaryExp → PrimaryExp | Ident '(' [FuncRParams] ')' | UnaryOp UnaryExp | '(' BType ')' UnaryExp
     */
    private ConstInt evalUnaryExp(UnaryExp exp) {
        List<Node> children = exp.getChildren();
        Node first = children.get(0);

        if (first instanceof PrimaryExp primary) {
            return evalPrimaryExp(primary);
        }

        if (first instanceof UnaryOp unaryOp) {
            ConstInt operand = evalUnaryExp((UnaryExp) children.get(1));

            Token op = ((TokenNode) unaryOp.getChildren().get(0)).getToken();

            return switch (op.getType()) {
                case PLUS -> operand;
                case MINU -> normalize((IntegerType) operand.getType(), -operand.getValue());
                case NOT -> new ConstInt(IRTypes.I32, operand.getValue() == 0 ? 1 : 0);
                default -> throw new UnsupportedOperationException();
            };
        }

        // 显式类型转换
        if (first instanceof TokenNode tokenNode
                && tokenNode.getToken().getType() == TokenType.LPARENT) {

            BType type = (BType) children.get(1);
            ConstInt operand = evalUnaryExp((UnaryExp) children.get(3));

            Token typeToken = ((TokenNode) type.getChildren().get(0)).getToken();

            IntegerType target = typeToken.getType() == TokenType.INTTK ? IRTypes.I32 : IRTypes.I8;

            return normalize(target, operand.getValue());
        }

        throw new UnsupportedOperationException(
                "Function call is not allowed"
        );

    }

    /**
     * PrimaryExp → '(' Exp ')' | LVal | Number
     */
    private ConstInt evalPrimaryExp(PrimaryExp exp) {
        Node first = exp.getChildren().get(0);

        if (first instanceof Number number) {
            return evalNumber(number);
        }

        if (first instanceof LVal lval) {
            return evalLVal(lval);
        }

        if (exp.getChildren().size() == 3) {
            return evalExp((Exp) exp.getChildren().get(1));
        }

        throw new UnsupportedOperationException();
    }

    private ConstInt evalNumber(Number number) {
        Token token = ((TokenNode) number.getChildren().get(0)).getToken();

        if (token.getType() == TokenType.INTCON) {
            return normalize(IRTypes.I32, Long.parseLong(token.getContent()));
        }

        return new ConstInt(IRTypes.I8, decodeChar(token.getContent()));
    }

    private ConstInt evalLVal(LVal lval) {
        if (lval.getChildren().size() != 1) {
            throw new UnsupportedOperationException();
            // TODO: Const array
        }
        Symbol symbol = semanticModel.getSymbol(lval);

        ConstInt value = constValues.get(symbol);
        return value;
    }

    private ConstInt evalBinary(Token op, ConstInt left, ConstInt right) {
        boolean isChar = left.getType().equals(IRTypes.I8);
        long a = left.getValue();
        long b = right.getValue();

        long result = switch (op.getType()) {
            case PLUS -> a + b;
            case MINU -> a - b;
            case MULT -> a * b;
            case DIV -> a / b;
            case MOD -> a % b;
            default -> throw new UnsupportedOperationException("Invalid constant operator");
        };

        return normalize((IntegerType) left.getType(), result);
    }


    // HELPER //
    private ConstInt normalize(IntegerType type, long value) {
        if (type.equals(IRTypes.I8)) {
            value &= 0xFF; // 去符号
        }
        else {
            value = (int) value;
        }

        return new ConstInt(type, value);
    }

    private int decodeChar(String content) {
        if (content.charAt(1) != '\\') {
            return content.charAt(1);
        }
        return switch (content.charAt(2)) {
            case 'n' -> '\n';
            case 't' -> '\t';
            case 'r' -> '\r';
            case '0' -> '\0';
            case '\\' -> '\\';
            case '\'' -> '\'';
            default -> throw new IllegalStateException();
        };
    }

}
