package frontend.ast.exp;

import frontend.ast.NonTerminalNode;
import frontend.ast.SyntaxType;

// 一元表达式 UnaryExp → PrimaryExp | Ident '(' [FuncRParams] ')' | UnaryOp UnaryExp | '(' BType ')' UnaryExp // j
public class UnaryExp extends NonTerminalNode {
    public UnaryExp() {
        super(SyntaxType.UNARY_EXP);
    }
}
