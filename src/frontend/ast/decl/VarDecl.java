package frontend.ast.decl;

import frontend.ast.NonTerminalNode;
import frontend.ast.SyntaxType;

// 变量声明 VarDecl → [ 'static' ] BType VarDef { ',' VarDef } ';' // i
public class VarDecl extends NonTerminalNode {
    public VarDecl() {
        super(SyntaxType.VAR_DECL);
    }
}
