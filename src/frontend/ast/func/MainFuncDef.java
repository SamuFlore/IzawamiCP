package frontend.ast.func;

import frontend.ast.NonTerminalNode;
import frontend.ast.SyntaxType;

// 主函数定义
// MainFuncDef → 'int' 'main' '(' ')' Block
public class MainFuncDef extends NonTerminalNode {
    public MainFuncDef() {
        super(SyntaxType.MAIN_FUNC_DEF);
    }
}
