package frontend.ast.exp;

import frontend.ast.NonTerminalNode;
import frontend.ast.SyntaxType;

// 表达式 Exp → AddExp
public class Exp extends NonTerminalNode {
    public Exp() {
        super(SyntaxType.EXP);
    }
}
