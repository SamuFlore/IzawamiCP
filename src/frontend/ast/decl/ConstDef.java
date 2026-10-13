package frontend.ast.decl;

import frontend.ast.NonTerminalNode;
import frontend.ast.SyntaxType;

// 常量定义 ConstDef → Ident [ '[' ConstExp ']' ] '=' ConstInitVal
public class ConstDef extends NonTerminalNode {
    public ConstDef() {
        super(SyntaxType.CONST_DEF);
    }
}
