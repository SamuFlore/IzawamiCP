package frontend.ast.exp;

import frontend.ast.NonTerminalNode;
import frontend.ast.SyntaxType;

// 左值表达式 LVal → Ident ['[' Exp ']'] // k
public class LVal extends NonTerminalNode {
    public LVal() {
        super(SyntaxType.L_VAL);
    }
}
