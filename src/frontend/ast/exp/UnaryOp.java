package frontend.ast.exp;

import frontend.ast.NonTerminalNode;
import frontend.ast.SyntaxType;

// 单目运算符 UnaryOp → '+' | '−' | '!' 注：'!'仅出现在条件表达式中
public class UnaryOp extends NonTerminalNode {
    public UnaryOp() {
        super(SyntaxType.UNARY_OP);
    }
}
