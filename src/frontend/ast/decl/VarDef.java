package frontend.ast.decl;

import frontend.ast.NonTerminalNode;
import frontend.ast.SyntaxType;

// 变量定义 VarDef → Ident [ '[' ConstExp ']' ] | Ident [ '[' ConstExp ']' ] '=' InitVal // k
public class VarDef extends NonTerminalNode {
    public VarDef() {
        super(SyntaxType.VAR_DEF);
    }
}
