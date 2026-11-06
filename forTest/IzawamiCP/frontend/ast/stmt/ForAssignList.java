package frontend.ast.stmt;

import frontend.ast.NonTerminalNode;
import frontend.ast.SyntaxType;


public class ForAssignList extends NonTerminalNode {
    public ForAssignList() {
        super(SyntaxType.FOR_ASSIGN_LIST);
    }
}
