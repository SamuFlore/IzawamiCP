package frontend.ast.exp;

import frontend.ast.NonTerminalNode;
import frontend.ast.SyntaxType;

// 常量表达式 ConstExp → AddExp 注：使用的 Ident 必须是常量
public class ConstExp extends NonTerminalNode {
    public ConstExp() {
        super(SyntaxType.CONST_EXP);
    }
}
