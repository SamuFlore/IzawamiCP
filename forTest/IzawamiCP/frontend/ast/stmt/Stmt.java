package frontend.ast.stmt;

import frontend.ast.NonTerminalNode;
import frontend.ast.SyntaxType;


// 语句 Stmt → LVal '=' Exp ';' // i
// | [Exp] ';' // i
// | Block
// | 'if' '(' Cond ')' Stmt [ 'else' Stmt ] // j
// | 'while' '(' Cond ')' Stmt // j
// | 'switch' '(' Exp ')' '{' { CaseStmt } '}' // j
// | 'break' ';' | 'continue' ';' // i
// | 'return' [Exp] ';' // i
// | 'printf' '(' StringConst { ',' Exp } ')' ';'
public class Stmt extends NonTerminalNode {
    public enum StmtType {
        BLOCK,
        ASSIGN,
        EXP,
        IF,
        WHILE,
        SWITCH,
        BREAK,
        CONTINUE,
        RETURN,
        PRINTF,
        FOR
    }

    private StmtType stmtType;

    public Stmt(StmtType stmtType) {
        super(SyntaxType.STMT);
        this.stmtType = stmtType;
    }

    public StmtType getStmtType() {
        return stmtType;
    }
}
