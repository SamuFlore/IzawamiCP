package frontend.ast.func;

import frontend.ast.NonTerminalNode;
import frontend.ast.SyntaxType;

// 函数类型 FuncType → 'void' | 'int' | 'char'
public class FuncType extends NonTerminalNode {
    public FuncType() {
        super(SyntaxType.FUNC_TYPE);
    }
}
