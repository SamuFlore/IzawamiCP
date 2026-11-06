package frontend.ast.stmt;

import frontend.ast.NonTerminalNode;
import frontend.ast.SyntaxType;

public class ForStmt extends NonTerminalNode {
    public ForStmt() {
        super(SyntaxType.FOR_STMT);
    }
}
