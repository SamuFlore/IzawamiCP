package frontend.ast.exp;

import frontend.ast.NonTerminalNode;
import frontend.ast.SyntaxType;

// 相等性表达式 EqExp → RelExp | EqExp ('==' | '!=') RelExp
public class EqExp extends NonTerminalNode {
    public EqExp() {
        super(SyntaxType.EQ_EXP);
    }
}
