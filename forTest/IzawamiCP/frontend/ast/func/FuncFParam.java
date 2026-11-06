package frontend.ast.func;

import frontend.ast.NonTerminalNode;
import frontend.ast.SyntaxType;

// 函数形参 FuncFParam → BType Ident ['[' ']'] // k
public class FuncFParam extends NonTerminalNode {
    public FuncFParam() {
        super(SyntaxType.FUNC_F_PARAM);
    }
}
