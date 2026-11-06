package frontend.ast.exp;

import frontend.ast.NonTerminalNode;
import frontend.ast.SyntaxType;

// 逻辑与表达式 LAndExp → EqExp | LAndExp '&&' EqExp
public class LAndExp extends NonTerminalNode {
    public LAndExp() {
        super(SyntaxType.L_AND_EXP);
    }
}
