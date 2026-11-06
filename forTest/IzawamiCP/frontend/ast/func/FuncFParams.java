package frontend.ast.func;

import frontend.ast.NonTerminalNode;
import frontend.ast.SyntaxType;

// 函数形参表 FuncFParams → FuncFParam { ',' FuncFParam }
public class FuncFParams extends NonTerminalNode {
    public FuncFParams() {
        super(SyntaxType.FUNC_F_PARAMS);
    }
}
