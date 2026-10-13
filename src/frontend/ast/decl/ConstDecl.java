package frontend.ast.decl;

import frontend.ast.NonTerminalNode;
import frontend.ast.SyntaxType;

// 常量声明 ConstDecl → 'const' BType ConstDef { ',' ConstDef } ';' // i
public class ConstDecl extends NonTerminalNode {
    public ConstDecl() {
        super(SyntaxType.CONST_DECL);
    }
}
