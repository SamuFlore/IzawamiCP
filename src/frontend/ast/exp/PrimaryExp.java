package frontend.ast.exp;

import frontend.ast.NonTerminalNode;
import frontend.ast.SyntaxType;

// 基本表达式 PrimaryExp → '(' Exp ')' | LVal | Number // j
public class PrimaryExp extends NonTerminalNode {
    public PrimaryExp() {
        super(SyntaxType.PRIMARY_EXP);
    }
}
