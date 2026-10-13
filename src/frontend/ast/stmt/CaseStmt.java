package frontend.ast.stmt;

import frontend.ast.NonTerminalNode;
import frontend.ast.SyntaxType;

// Case语句 CaseStmt → 'case' Number ':' { Stmt } | 'default' ':' { Stmt }
public class CaseStmt extends NonTerminalNode {
    public CaseStmt() {
        super(SyntaxType.CASE_STMT);
    }
}
