package frontend.ast.exp;

import frontend.ast.NonTerminalNode;
import frontend.ast.SyntaxType;

// 加减表达式 AddExp → MulExp | AddExp ('+' | '−') MulExp
public class AddExp extends NonTerminalNode {
    public AddExp() {
        super(SyntaxType.ADD_EXP);
    }
}
