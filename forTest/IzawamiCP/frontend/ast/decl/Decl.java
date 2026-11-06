package frontend.ast.decl;

import frontend.ast.NonTerminalNode;
import frontend.ast.SyntaxType;

// 声明 Decl → ConstDecl | VarDecl
public class Decl extends NonTerminalNode {
    public Decl() {
        super(SyntaxType.DECL);
    }
}
