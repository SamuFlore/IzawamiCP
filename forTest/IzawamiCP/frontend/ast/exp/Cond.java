package frontend.ast.exp;

import frontend.ast.NonTerminalNode;
import frontend.ast.SyntaxType;

// 条件表达式 Cond → LOrExp
public class Cond extends NonTerminalNode {
    public Cond() {
        super(SyntaxType.COND);
    }
}
