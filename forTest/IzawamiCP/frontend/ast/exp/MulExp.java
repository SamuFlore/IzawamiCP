package frontend.ast.exp;

import frontend.ast.NonTerminalNode;
import frontend.ast.SyntaxType;

// 乘除模表达式 MulExp → UnaryExp | MulExp ('*' | '/' | '%') UnaryExp
public class MulExp extends NonTerminalNode {
    public MulExp() {
        super(SyntaxType.MUL_EXP);
    }
}
