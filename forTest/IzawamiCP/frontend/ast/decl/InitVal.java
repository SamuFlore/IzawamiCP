package frontend.ast.decl;

import frontend.ast.NonTerminalNode;
import frontend.ast.SyntaxType;

// 变量初值 InitVal → Exp | '{' [ Exp { ',' Exp } ] '}' | StringConst
public class InitVal extends NonTerminalNode {
    public InitVal() {
        super(SyntaxType.INIT_VAL);
    }
}
