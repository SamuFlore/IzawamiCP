package frontend.ast.exp;

import frontend.ast.NonTerminalNode;
import frontend.ast.SyntaxType;

// 数值 Number → IntConst | CharConst
public class Number extends NonTerminalNode {
    public Number() {
        super(SyntaxType.NUMBER);
    }
}
