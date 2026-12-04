package midend.generator;

import frontend.ast.Node;
import frontend.ast.decl.BType;
import frontend.ast.decl.ConstInitVal;
import frontend.ast.decl.InitVal;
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
import frontend.semantic.symbol.Symbol;
import midend.ir.type.ArrayType;
import midend.ir.type.IRType;
import midend.ir.type.IRTypes;
import midend.ir.type.IntegerType;
import midend.ir.value.Const;
import midend.ir.value.ConstArray;
import midend.ir.value.ConstInt;
import midend.ir.value.ConstString;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * 常量表达式计算器
 */
public class ConstExprEvaluator {
    private final SemanticModel semanticModel;
    private final Map<Symbol, Const> constValues = new IdentityHashMap<>();

    public ConstExprEvaluator(SemanticModel semanticModel) {
        this.semanticModel = semanticModel;
    }

    /**
     * 建立符号到常数值的映射
     */
    public void bind(Symbol symbol, Const value) {
        constValues.put(symbol, value);
    }

    /**
     * ConstInitVal → ConstExp | '{' [ ConstExp { ',' ConstExp } ] '}'
     */
    public Const evalConstInitVal(ConstInitVal initVal, IRType type) {
        if (type instanceof IntegerType) {
            ConstExp exp = (ConstExp) initVal.getChildren().get(0);
            ConstInt value = evalConstExp(exp);
            return normalize((IntegerType) type, value.getValue());
        }

        return evalArrayInitVal(initVal.getChildren(), (ArrayType) type);
    }

    public Const evalInitVal(InitVal initVal, IRType type) {
        if (type instanceof IntegerType) {
            Exp exp = (Exp) initVal.getChildren().get(0);
            ConstInt value = evalExp(exp);
            return normalize((IntegerType) type, value.getValue());
        }

        return evalArrayInitVal(initVal.getChildren(), (ArrayType) type);
    }

    private Const evalArrayInitVal(List<Node> children, ArrayType arrayType) {
        // StringConst
        for (Node child : children) {
            if (child instanceof TokenNode tokenNode
                    && tokenNode.getToken().getType() == TokenType.STRCON) {
                return evalStringInitVal(tokenNode.getToken(), arrayType);
            }
        }

        IntegerType elemType = (IntegerType) arrayType.getElemType();
        List<Const> elements = new ArrayList<>();

        for (Node child : children) {
            if (child instanceof ConstExp exp) {
                ConstInt value = evalConstExp(exp);
                elements.add(normalize(elemType, value.getValue()));
            }
            else if (child instanceof Exp exp) {
                ConstInt value = evalExp(exp);
                elements.add(normalize(elemType, value.getValue()));
            }
        }

        // 元素过多
        if (elements.size() > arrayType.getLen()) {
            throw new IllegalArgumentException("Too many array initializers");
        }

        // 补 0
        while (elements.size() < arrayType.getLen()) {
            elements.add(new ConstInt(elemType, 0));
        }

        return new ConstArray(arrayType, elements);
    }

    private Const evalStringInitVal(Token token, ArrayType arrayType) {
        if (!arrayType.getElemType().equals(IRTypes.I8)) {
            throw new IllegalArgumentException(
                    "String initializer requires char array"
            );
        }

        byte[] bytes = decodeString(token.getContent());
        int len = Math.toIntExact(arrayType.getLen());

        // 长度完全相等，可以直接使用 ConstString
        if (len == bytes.length) {
            return new ConstString(bytes);
        }

        // 长度不一致，需要截断或补零
        List<Const> elements = new ArrayList<>();
        int copyLen = Math.min(len, bytes.length);

        for (int i = 0; i < copyLen; i++) {
            elements.add(new ConstInt(IRTypes.I8, bytes[i] & 0xFF));
        }

        while (elements.size() < len) {
            elements.add(new ConstInt(IRTypes.I8, 0));
        }

        return new ConstArray(arrayType, elements);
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
    public ConstInt evalExp(Exp exp) {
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

    public ConstInt evalLVal(LVal lval) {
        Symbol symbol = semanticModel.getSymbol(lval);
        Const value = constValues.get(symbol);

        if (value == null) {
            throw new IllegalStateException(
                    "Constant value not found: " + symbol.getName()
            );
        }

        // 寻找数组下标表达式
        Exp indexExp = null;

        for (Node child : lval.getChildren()) {
            if (child instanceof Exp exp) {
                indexExp = exp;
                break;
            }
        }

        // 普通标量常量
        if (indexExp == null) {
            if (value instanceof ConstInt intValue) {
                return intValue;
            }

            throw new IllegalStateException(
                    "Array used without index"
            );
        }

        // 计算数组下标
        ConstInt indexValue = evalExp(indexExp);
        long index = indexValue.getValue();

        if (index < 0) {
            throw new IndexOutOfBoundsException("Negative array index");
        }

        // ConstArray
        if (value instanceof ConstArray array) {
            List<Const> elements = array.getElements();

            if (index >= elements.size()) {
                throw new IndexOutOfBoundsException();
            }

            return (ConstInt) elements.get((int) index);
        }

        // ConstString
        if (value instanceof ConstString string) {
            byte[] bytes = string.getBytes();

            if (index >= bytes.length) {
                throw new IndexOutOfBoundsException();
            }

            return new ConstInt(
                    IRTypes.I8,
                    bytes[(int) index] & 0xFF
            );
        }

        throw new IllegalStateException(
                "Invalid constant array value"
        );
    }

    private ConstInt evalBinary(Token op, ConstInt left, ConstInt right) {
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

    private byte[] decodeString(String content) {
        List<Byte> decoded = new ArrayList<>();

        // 跳过首尾双引号
        for (int i = 1; i < content.length() - 1; i++) {
            char c = content.charAt(i);

            if (c == '\\') {
                if (i + 1 >= content.length() - 1) {
                    throw new IllegalArgumentException("Invalid string escape");
                }

                c = switch (content.charAt(++i)) {
                    case 'n' -> '\n';
                    default -> throw new IllegalStateException(
                            "Unsupported string escape"
                    );
                };
            }

            decoded.add((byte) c);
        }

        byte[] bytes = new byte[decoded.size()];

        for (int i = 0; i < bytes.length; i++) {
            bytes[i] = decoded.get(i);
        }

        return bytes;
    }

}
