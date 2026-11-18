package frontend.ast.decl;

import frontend.ast.NonTerminalNode;
import frontend.ast.SyntaxType;

// 常量初值 ConstInitVal → ConstExp | '{' [ ConstExp { ',' ConstExp } ] '}' | StringConst
public class ConstInitVal extends NonTerminalNode {
    public ConstInitVal() {
        super(SyntaxType.CONST_INIT_VAL);
    }
}
