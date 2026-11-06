package frontend.ast.func;

import frontend.ast.NonTerminalNode;
import frontend.ast.SyntaxType;

// 函数定义
// FuncDef → FuncType Ident '(' [FuncFParams] ')' Block
public class FuncDef extends NonTerminalNode {
    public FuncDef() {
        super(SyntaxType.FUNC_DEF);
    }
}
