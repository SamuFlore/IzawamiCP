package frontend.ast.exp;

import frontend.ast.NonTerminalNode;
import frontend.ast.SyntaxType;

// 逻辑或表达式 LOrExp → LAndExp | LOrExp '||' LAndExp
public class LOrExp extends NonTerminalNode {
    public LOrExp() {
        super(SyntaxType.L_OR_EXP);
    }
}
