package frontend.ast.exp;

import frontend.ast.NonTerminalNode;
import frontend.ast.SyntaxType;


// 函数实参表 FuncRParams → Exp { ',' Exp }
public class FuncRParams extends NonTerminalNode {
    public FuncRParams() {
        super(SyntaxType.FUNC_R_PARAMS);
    }
}
