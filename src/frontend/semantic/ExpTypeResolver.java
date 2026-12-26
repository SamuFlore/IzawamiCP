package frontend.semantic;

import frontend.ast.Node;
import frontend.ast.decl.BType;
import frontend.ast.exp.AddExp;
import frontend.ast.exp.EqExp;
import frontend.ast.exp.Exp;
import frontend.ast.exp.LAndExp;
import frontend.ast.exp.LOrExp;
import frontend.ast.exp.LVal;
import frontend.ast.exp.MulExp;
import frontend.ast.exp.PrimaryExp;
import frontend.ast.exp.RelExp;
import frontend.ast.exp.UnaryExp;
import frontend.ast.exp.UnaryOp;
import frontend.ast.token.TokenNode;
import frontend.lexer.Token;
import frontend.lexer.TokenType;
import frontend.semantic.symbol.Symbol;
import frontend.semantic.symbol.SymbolManager;
import frontend.semantic.symbol.SymbolType;

import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

public class ExpTypeResolver {
    private SymbolManager symbolManager;
    private Map<String, Symbol> builtInFuncs;
    private final Map<Node, ValueType> binaryTypes;

    public ExpTypeResolver(SymbolManager symbolManager, Map<String, Symbol> builtInFuncs) {
        this(symbolManager, builtInFuncs, false);
    }

    ExpTypeResolver(SymbolManager symbolManager, Map<String, Symbol> builtInFuncs, boolean cacheTypes) {
        this.symbolManager = symbolManager;
        this.builtInFuncs = builtInFuncs;
        this.binaryTypes = cacheTypes ? new IdentityHashMap<>() : null;
    }

    // 类型推导入口
    // 给定 AST 节点，返回表达式类型
    public ValueType infer(Node node) {
        if (node == null) {
            return ValueType.ERROR;
        }

        if (isBinaryExp(node)) {
            return inferBinaryChain(node);
        }

        // 数字、字符
        if (node instanceof TokenNode tokenNode) {
            return switch (tokenNode.getToken().getType()) {
                case INTCON -> ValueType.INT;
                case CHARCON -> ValueType.CHAR;
                default -> ValueType.ERROR;
            };
        }

        // 需要查符号表的
        if (node instanceof LVal lval) {
            return inferLVal(lval);
        }
        if (node instanceof UnaryExp unaryExp) {
            return inferUnaryExp(unaryExp);
        }

        // 根据子表达式
        List<Node> operands = new ArrayList<>();
        for (Node child : node.getChildren()) {
            if (!(child instanceof TokenNode)) { // 不是叶子节点
                operands.add(child);
            }
        }

        // 一个叶子结点的
        if (operands.isEmpty() && node.getChildren().size() == 1) {
            return infer(node.getChildren().get(0));
        }

        if (operands.size() == 1) {
            return infer(operands.get(0));
        }

        return ValueType.ERROR;
    }

    static boolean isBinaryExp(Node node) {
        return node instanceof AddExp || node instanceof MulExp || node instanceof RelExp
                || node instanceof EqExp || node instanceof LAndExp || node instanceof LOrExp;
    }

    private ValueType inferBinaryChain(Node node) {
        Deque<Node> pending = new ArrayDeque<>();
        ValueType type = null;

        while (type == null) {
            type = binaryTypes == null ? null : binaryTypes.get(node);
            if (type != null) {
                break;
            }

            List<Node> children = node.getChildren();
            if (children.size() == 1) {
                type = infer(children.get(0));
                rememberType(node, type);
            } else {
                pending.push(node);
                node = children.get(0);
            }
        }

        while (!pending.isEmpty()) {
            Node op = pending.pop();
            ValueType right = infer(op.getChildren().get(2));

            Token operator = ((TokenNode) op.getChildren().get(1)).getToken();
            type = TypeRules.binary(operator.getType(), type, right);

            rememberType(op, type);
        }

        return type;
    }

    private void rememberType(Node node, ValueType type) {
        // 分析器中每个表达式节点只属于一个词法作用域。
        if (binaryTypes != null) {
            binaryTypes.put(node, type);
        }
    }

    private ValueType inferLVal(LVal lval) {
        Token ident = findToken(lval, TokenType.IDENFR);
        Symbol symbol = symbolManager.findAll(ident.getContent());
        if (symbol == null || symbol.getSymType() == SymbolType.FUNC) {
            return ValueType.ERROR;
        }

        ValueType valType = symbol.getValType();

        // 非数组或者数组整体
        if (!hasToken(lval, TokenType.LBRACK)) {
            return valType;
        }

        Exp index = findChild(lval, Exp.class);
        if (infer(index) != ValueType.INT) {
            // 数组下标是 int
            return ValueType.ERROR;
        }

        // 单个数组元素类型
        return switch (valType) {
            case INT_ARRAY -> ValueType.INT;
            case CHAR_ARRAY -> ValueType.CHAR;
            default -> ValueType.ERROR;
        };
    }

    private ValueType inferUnaryExp(UnaryExp unaryExp) {
        if (hasToken(unaryExp, TokenType.LPARENT) && hasToken(unaryExp, TokenType.IDENFR)) {
            // 函数调用
            Token ident = findToken(unaryExp, TokenType.IDENFR);
            String funcName = ident.getContent();
            Symbol symbol = symbolManager.findAll(funcName);

            if (symbol == null) {
                symbol = builtInFuncs.get(funcName);
            }

            if (symbol == null || symbol.getSymType() != SymbolType.FUNC) {
                return ValueType.ERROR;
            }

            return symbol.getValType();
        }

        // UnaryOp UnaryExp 或 (BType) UnaryExp
        if (findChild(unaryExp, UnaryExp.class) != null) {
            return inferUnaryChain(unaryExp);
        }

        // PrimaryExp
        PrimaryExp primaryExp = findChild(unaryExp, PrimaryExp.class);
        return infer(primaryExp);
    }

    private ValueType inferUnaryChain(UnaryExp unaryExp) {
        Deque<TokenType> pending = new ArrayDeque<>();

        // 从外向内收集一元运算和类型转换
        UnaryExp operand;
        while ((operand = findChild(unaryExp, UnaryExp.class)) != null) {
            BType bType = findChild(unaryExp, BType.class);
            Node op = bType != null ? bType : findChild(unaryExp, UnaryOp.class);

            pending.push(getFirstToken(op).getType());
            unaryExp = operand;
        }

        // 最内层为 PrimaryExp 或函数调用
        ValueType type = inferUnaryExp(unaryExp);

        // 从内向外应用类型规则
        while (!pending.isEmpty()) {
            TokenType op = pending.pop();

            type = switch (op) {
                case INTTK, CHARTK -> TypeRules.cast(op, type);
                default -> TypeRules.unary(op, type);
            };
        }

        return type;
    }
    

    // HELPER //

    // 在 Node 的直接子节点中找一个 T 类型的子节点
    private <T extends Node> T findChild(Node node, Class<T> clazz) {
        for (Node child : node.getChildren()) {
            if (clazz.isInstance(child)) {
                return clazz.cast(child);
            }
        }
        return null;
    }

    // 查找 node 的子节点中的指定 Token
    private Token findToken(Node node, TokenType type) {
        for (Node child : node.getChildren()) {
            if (child instanceof TokenNode tokenNode) {
                Token token = tokenNode.getToken();
                if (token.getType() == type) {
                    return token;
                }
            }
        }
        throw new IllegalStateException(
                "Cannot find token of type " + type);
    }

    private boolean hasToken(Node node, TokenType type) {
        for (Node child : node.getChildren()) {
            if (child instanceof TokenNode tokenNode
                    && tokenNode.getToken().getType() == type) {
                return true;
            }
        }
        return false;
    }

    private Token getFirstToken(Node node) {
        for (Node child : node.getChildren()) {
            if (child instanceof TokenNode tokenNode) {
                return tokenNode.getToken();
            }
        }
        throw new IllegalStateException(
                "Cannot find token in node");
    }
}
