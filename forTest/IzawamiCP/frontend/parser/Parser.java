package frontend.parser;

import frontend.ast.CompUnit;
import frontend.ast.Node;
import frontend.ast.block.Block;
import frontend.ast.block.BlockItem;
import frontend.ast.decl.BType;
import frontend.ast.decl.ConstDecl;
import frontend.ast.decl.ConstDef;
import frontend.ast.decl.ConstInitVal;
import frontend.ast.decl.Decl;
import frontend.ast.decl.InitVal;
import frontend.ast.decl.VarDecl;
import frontend.ast.decl.VarDef;
import frontend.ast.exp.AddExp;
import frontend.ast.exp.Cond;
import frontend.ast.exp.ConstExp;
import frontend.ast.exp.EqExp;
import frontend.ast.exp.Exp;
import frontend.ast.exp.FuncRParams;
import frontend.ast.exp.LAndExp;
import frontend.ast.exp.LOrExp;
import frontend.ast.exp.LVal;
import frontend.ast.exp.MulExp;
import frontend.ast.exp.Number;
import frontend.ast.exp.PrimaryExp;
import frontend.ast.exp.RelExp;
import frontend.ast.exp.UnaryExp;
import frontend.ast.exp.UnaryOp;
import frontend.ast.func.FuncDef;
import frontend.ast.func.FuncFParam;
import frontend.ast.func.FuncFParams;
import frontend.ast.func.FuncType;
import frontend.ast.func.MainFuncDef;
import frontend.ast.stmt.CaseStmt;
import frontend.ast.stmt.ForAssignList;
import frontend.ast.stmt.ForStmt;
import frontend.ast.stmt.Stmt;
import frontend.ast.token.TokenNode;
import frontend.error.ErrorHandler;
import frontend.error.ErrorType;
import frontend.lexer.Token;
import frontend.lexer.TokenType;

import java.util.List;

public class Parser {
    private TokenStream stream;
    private ErrorHandler errorHandler;

    public Parser(List<Token> tokens, ErrorHandler errorHandler) {
        this.stream = new TokenStream(tokens);
        this.errorHandler = errorHandler;
    }

    // CompUnit → {Decl} {FuncDef} MainFuncDef
    public CompUnit parseCompUnit() {
        CompUnit node = new CompUnit();

        while (isGlobalDeclStart()) {
            node.addChild(parseDecl());
        }

        while (isFuncDefStart()) {
            node.addChild(parseFuncDef());
        }

        node.addChild(parseMainFuncDef());

        // 程序应当解析完
        if (!stream.isEnd()) {
            throw new IllegalStateException(
                    "Unexpected token after MainFuncDef: " + stream.peek(0)
            );
        }
        return node;
    }

    // 子程序

    // 数值 Number → IntConst | CharConst
    public Number parseNumber() {
        if (!stream.check(TokenType.INTCON)
                && !stream.check(TokenType.CHARCON)) {
            throw new IllegalStateException(
                    "Expected Number, found " + stream.peek(0)
            );
        }
        Number node = new Number();
        node.addChild(new TokenNode(stream.consume()));
        return node;
    }

    // 左值表达式 LVal → Ident ['[' Exp ']'] // k
    public LVal parseLVal() {
        if (!stream.check(TokenType.IDENFR)) {
            throw new IllegalStateException(
                    "Expected Ident, found " + stream.peek(0)
            );
        }

        LVal node =  new LVal();

        // Ident
        consumeExact(node, TokenType.IDENFR);

        // Exp 可选
        if (stream.check(TokenType.LBRACK)) {
            consumeExact(node, TokenType.LBRACK);
            node.addChild(parseExp());
            // k error
            consumeOrReport(node, TokenType.RBRACK, ErrorType.MISSING_RBRACK);
        }
        return node;
    }

    // 基本表达式 PrimaryExp → '(' Exp ')' | LVal | Number | BoolConst // j
    public PrimaryExp parsePrimaryExp() {
        PrimaryExp node = new PrimaryExp();
        if (stream.check(TokenType.LPARENT)) {
            consumeExact(node, TokenType.LPARENT);
            node.addChild(parseExp());
            // j error
            consumeOrReport(node, TokenType.RPARENT, ErrorType.MISSING_RPARENT);
        }
        // Ident 开始
        else if (stream.check(TokenType.IDENFR)) {
            node.addChild(parseLVal());
        }
        // Int 或 Char 开始
        else if (stream.check(TokenType.INTCON) || stream.check(TokenType.CHARCON)) {
            node.addChild(parseNumber());
        }
        // true or false
        else if (stream.check(TokenType.BOOLCON)) {
            consumeExact(node, TokenType.BOOLCON);
        }
        else {
            throw new IllegalStateException(
                    "Expected PrimaryExp, found " + stream.peek(0)
            );
        }
        return node;
    }

    // 表达式 Exp → AddExp
    public Exp parseExp() {
        Exp node = new Exp();
        node.addChild(parseAddExp());
        return node;
    }

    // 加减表达式 AddExp → MulExp {('+' | '-') MulExp}
    // 消除左递归！！！
    public AddExp parseAddExp() {
        AddExp left = new AddExp();
        left.addChild(parseMulExp());
        while (stream.check(TokenType.PLUS) || stream.check(TokenType.MINU)) {
            AddExp parent = new AddExp();
            parent.addChild(left);
            parent.addChild(new TokenNode(stream.consume())); // + or -
            parent.addChild(parseMulExp());

            left = parent;
        }
        return left;
    }

    // 乘除模表达式 MulExp → UnaryExp {('*' | '/' | '%') UnaryExp}
    public MulExp parseMulExp() {
        MulExp left = new MulExp();
        left.addChild(parseUnaryExp());
        while (stream.check(TokenType.MULT) || stream.check(TokenType.DIV) || stream.check(TokenType.MOD)) {
            MulExp parent = new MulExp();
            parent.addChild(left);
            parent.addChild(new TokenNode(stream.consume()));
            parent.addChild(parseUnaryExp());

            left = parent;
        }
        return left;
    }

    // 一元表达式 UnaryExp → PrimaryExp | Ident '(' [FuncRParams] ')' | UnaryOp UnaryExp | '(' BType ')' UnaryExp | 'await' '(' Exp ')' // j
    public UnaryExp parseUnaryExp() {
        UnaryExp node = new UnaryExp();

        // (BType)
        if (stream.check(TokenType.LPARENT)
            && (stream.peek(1).getType() == TokenType.INTTK
            || stream.peek(1).getType() == TokenType.CHARTK)) {

            consumeExact(node, TokenType.LPARENT);
            node.addChild(parseBType());
            // j error
            consumeOrReport(node, TokenType.RPARENT, ErrorType.MISSING_RPARENT);
            node.addChild(parseUnaryExp());
        }

        // Ident '(' [FuncRParams] ')'
        else if (stream.check(TokenType.IDENFR)
            && (stream.peek(1).getType() == TokenType.LPARENT)) {
            consumeExact(node, TokenType.IDENFR);
            consumeExact(node, TokenType.LPARENT);
            // 如果有 FuncRParams
            if (isExpStart(stream.peek(0).getType())) {
                node.addChild(parseFuncRParams());
            }
            // j error
            consumeOrReport(node, TokenType.RPARENT, ErrorType.MISSING_RPARENT);
        }

        // UnaryOp UnaryExp
        // 单目运算符 UnaryOp → '+' | '−' | '!' | '~' 注：'!'仅出现在条件表达式中
        else if (stream.check(TokenType.PLUS)
                || stream.check(TokenType.MINU)
                || stream.check(TokenType.NOT)
                || stream.check(TokenType.BNOT)) {
            node.addChild(parseUnaryOp());
            node.addChild(parseUnaryExp());
        }

        else if (stream.check(TokenType.AWAITTK)) {
            consumeExact(node, TokenType.AWAITTK);
            consumeExact(node, TokenType.LPARENT);
            node.addChild(parseExp());
            consumeOrReport(node, TokenType.RPARENT, ErrorType.MISSING_RPARENT);
        }

        // PrimaryExp
        else {
            node.addChild(parsePrimaryExp());
        }
        return node;
    }

    // 单目运算符 UnaryOp → '+' | '−' | '!' | '~' 注：'!'仅出现在条件表达式中
    public UnaryOp parseUnaryOp() {
        if (!stream.check(TokenType.PLUS)
                && !stream.check(TokenType.MINU)
                && !stream.check(TokenType.NOT)
                && !stream.check(TokenType.BNOT)) {
            throw new IllegalStateException(
                    "Expected UnaryOp, found " + stream.peek(0)
            );
        }
        UnaryOp node = new UnaryOp();
        node.addChild(new TokenNode(stream.consume()));
        return node;
    }

    // 基本类型 BType → 'int' | 'char'
    public BType parseBType() {
        if (!stream.check(TokenType.INTTK)
                && !stream.check(TokenType.CHARTK)) {
            throw new IllegalStateException(
                    "Expected BType, found " + stream.peek(0)
            );
        }

        BType node = new BType();
        node.addChild(new TokenNode(stream.consume()));
        return node;
    }

    // 函数实参表 FuncRParams → Exp { ',' Exp }
    public FuncRParams parseFuncRParams() {
        FuncRParams node = new FuncRParams();
        node.addChild(parseExp());
        while (stream.check(TokenType.COMMA)) {
            consumeExact(node, TokenType.COMMA);
            node.addChild(parseExp());
        }
        return node;
    }

    // 常量表达式 ConstExp → AddExp 注：使用的 Ident 必须是常量
    public ConstExp parseConstExp() {
        ConstExp node = new ConstExp();
        node.addChild(parseAddExp());
        return node;
    }

    // 关系表达式 RelExp → AddExp {('<' | '>' | '<=' | '>=') AddExp}
    public RelExp parseRelExp() {
        RelExp left = new RelExp();
        left.addChild(parseAddExp());

        while (stream.check(TokenType.LSS)
                || stream.check(TokenType.GRE)
                || stream.check(TokenType.LEQ)
                || stream.check(TokenType.GEQ)) {
            RelExp parent = new RelExp();
            parent.addChild(left);
            parent.addChild(new TokenNode(stream.consume()));
            parent.addChild(parseAddExp());

            left = parent;
        }
        return left;
    }

    // 相等性表达式 EqExp → RelExp {('==' | '!=') RelExp}
    public EqExp parseEqExp() {
        EqExp left = new EqExp();
        left.addChild(parseRelExp());

        while (stream.check(TokenType.EQL)
                || stream.check(TokenType.NEQ)
                || stream.check(TokenType.BNEQ)) {
            EqExp parent = new EqExp();
            parent.addChild(left);
            parent.addChild(new TokenNode(stream.consume()));
            parent.addChild(parseRelExp());

            left = parent;
        }
        return left;
    }

    // 逻辑与表达式 LAndExp → EqExp {'&&' EqExp}
    public LAndExp parseLAndExp() {
        LAndExp left = new LAndExp();
        left.addChild(parseEqExp());

        while (stream.check(TokenType.AND)) {
            LAndExp parent = new LAndExp();
            parent.addChild(left);
            consumeExact(parent, TokenType.AND);
            parent.addChild(parseEqExp());

            left = parent;
        }
        return left;
    }

    // 逻辑或表达式 LOrExp → LAndExp {'||' LAndExp}
    public LOrExp parseLOrExp() {
        LOrExp left = new LOrExp();
        left.addChild(parseLAndExp());

        while (stream.check(TokenType.OR)) {
            LOrExp parent = new LOrExp();
            parent.addChild(left);
            consumeExact(parent, TokenType.OR);
            parent.addChild(parseLAndExp());

            left = parent;
        }
        return left;
    }

    // 条件表达式 Cond → LOrExp
    public Cond parseCond() {
        Cond node = new Cond();
        node.addChild(parseLOrExp());
        return node;
    }

    // // 常量声明 ConstDecl → 'const' BType ConstDef { ',' ConstDef } ';' // i
    public ConstDecl parseConstDecl() {
        ConstDecl node = new ConstDecl();

        consumeExact(node, TokenType.CONSTTK);
        node.addChild(parseBType());
        node.addChild(parseConstDef());

        while (stream.check(TokenType.COMMA)) {
            consumeExact(node, TokenType.COMMA);
            node.addChild(parseConstDef());
        }

        // i error
        consumeOrReport(node, TokenType.SEMICN, ErrorType.MISSING_SEMICN);
        return node;
    }

    // 常量定义 ConstDef → Ident [ '[' ConstExp ']' ] '=' ConstInitVal
    public ConstDef parseConstDef() {
        ConstDef node = new ConstDef();
        consumeExact(node, TokenType.IDENFR);

        if (stream.check(TokenType.LBRACK)) {
            consumeExact(node, TokenType.LBRACK);
            node.addChild(parseConstExp());

            // k error
            consumeOrReport(node, TokenType.RBRACK, ErrorType.MISSING_RBRACK);
        }

        consumeExact(node, TokenType.ASSIGN);
        node.addChild(parseConstInitVal());

        return node;
    }

    // 常量初值 ConstInitVal → ConstExp | '{' [ ConstExp { ',' ConstExp } ] '}' | StringConst
    public ConstInitVal parseConstInitVal() {
        ConstInitVal node = new ConstInitVal();

        if (stream.check(TokenType.LBRACE)) {
            consumeExact(node, TokenType.LBRACE);
            if (!stream.check(TokenType.RBRACE)) {
                node.addChild(parseConstExp());
                while (stream.check(TokenType.COMMA)) {
                    consumeExact(node, TokenType.COMMA);
                    node.addChild(parseConstExp());
                }
            }
            consumeExact(node, TokenType.RBRACE);
        }
        else if (stream.check(TokenType.STRCON)) {
            consumeExact(node, TokenType.STRCON);
        }
        else {
            node.addChild(parseConstExp());
        }
        return node;
    }

    // 变量声明 VarDecl → [ 'static' ] BType VarDef { ',' VarDef } ';' // i
    public VarDecl parseVarDecl() {
        VarDecl node = new VarDecl();

        if (stream.check(TokenType.STATICTK)) {
            consumeExact(node, TokenType.STATICTK);
        }
        node.addChild(parseBType());
        node.addChild(parseVarDef());

        while (stream.check(TokenType.COMMA)) {
            consumeExact(node, TokenType.COMMA);
            node.addChild(parseVarDef());
        }

        // i error
        consumeOrReport(node, TokenType.SEMICN, ErrorType.MISSING_SEMICN);

        return node;
    }

    // 变量定义 VarDef → Ident [ '[' ConstExp ']' ] [ '=' InitVal ] // k
    public VarDef parseVarDef() {
        VarDef node = new VarDef();
        consumeExact(node, TokenType.IDENFR);

        if (stream.check(TokenType.LBRACK)) {
            consumeExact(node, TokenType.LBRACK);
            node.addChild(parseConstExp());
            // k error
            consumeOrReport(node, TokenType.RBRACK, ErrorType.MISSING_RBRACK);
        }

        if (stream.check(TokenType.ASSIGN)) {
            consumeExact(node, TokenType.ASSIGN);
            node.addChild(parseInitVal());
        }
        return node;
    }

    // 变量初值 InitVal → Exp | '{' [ Exp { ',' Exp } ] '}' | StringConst
    public InitVal parseInitVal() {
        InitVal node = new InitVal();
        if (stream.check(TokenType.LBRACE)) {
            consumeExact(node, TokenType.LBRACE);
            if (!stream.check(TokenType.RBRACE)) {
                node.addChild(parseExp());

                while (stream.check(TokenType.COMMA)) {
                    consumeExact(node, TokenType.COMMA);
                    node.addChild(parseExp());
                }
            }
            consumeExact(node, TokenType.RBRACE);
        }
        else if (stream.check(TokenType.STRCON)) {
            consumeExact(node, TokenType.STRCON);
        }
        else {
            node.addChild(parseExp());
        }

        return node;
    }

    // 声明 Decl → ConstDecl | VarDecl
    public Decl parseDecl() {
        Decl node = new Decl();
        if (stream.check(TokenType.CONSTTK)) {
            node.addChild(parseConstDecl());
        }
        else if (stream.check(TokenType.STATICTK)
                || stream.check(TokenType.INTTK)
                || stream.check(TokenType.CHARTK)) {
            node.addChild(parseVarDecl());
        }
        else {
            throw new IllegalStateException(
                    "Expected Decl, found " + stream.peek(0)
            );
        }
        return node;
    }

    // 函数类型 FuncType → 'void' | 'int' | 'char'
    public FuncType parseFuncType() {
        if (!stream.check(TokenType.VOIDTK)
                && !stream.check(TokenType.INTTK)
                && !stream.check(TokenType.CHARTK)) {
            throw new IllegalStateException(
                    "Expected FuncType, found " + stream.peek(0)
            );
        }
        FuncType node = new FuncType();
        node.addChild(new TokenNode(stream.consume()));

        return node;
    }

    // 函数形参 FuncFParam → BType Ident ['[' ']'] // k
    public FuncFParam parseFuncFParam() {
        FuncFParam node = new FuncFParam();
        node.addChild(parseBType());
        consumeExact(node, TokenType.IDENFR);

        if (stream.check(TokenType.LBRACK)) {
            consumeExact(node, TokenType.LBRACK);
            // k error
            consumeOrReport(node, TokenType.RBRACK, ErrorType.MISSING_RBRACK);
        }

        return node;
    }

    // 函数形参表 FuncFParams → FuncFParam { ',' FuncFParam } [ ',' '...' ]
    public FuncFParams parseFuncFParams() {
        FuncFParams node = new FuncFParams();
        node.addChild(parseFuncFParam());

        while (stream.check(TokenType.COMMA) && stream.peek(1).getType() != TokenType.ELLIPSIS) {
            consumeExact(node, TokenType.COMMA);
            node.addChild(parseFuncFParam());
        }

        if (stream.check(TokenType.COMMA)) {
            consumeExact(node, TokenType.COMMA);
            consumeExact(node, TokenType.ELLIPSIS);
        }

        return node;
    }

    // 语句块 Block → '{' { BlockItem } '}'
    public Block parseBlock() {
        Block node = new Block();
        consumeExact(node, TokenType.LBRACE);

        while (!stream.check(TokenType.RBRACE) && !stream.isEnd()) {
            node.addChild(parseBlockItem());
        }
        consumeExact(node, TokenType.RBRACE);
        return node;
    }

    // 语句块项 BlockItem → Decl | Stmt
    public BlockItem parseBlockItem() {
        BlockItem node = new BlockItem();

        if (stream.check(TokenType.CONSTTK)
                || stream.check(TokenType.STATICTK)
                || stream.check(TokenType.INTTK)
                || stream.check(TokenType.CHARTK)) {
            node.addChild(parseDecl());
        }
        else {
            node.addChild(parseStmt());
        }

        return node;
    }

    public Stmt parseStmt() {
        switch (stream.peek(0).getType()) {
            case LBRACE:
                return parseBlockStmt();
            case IFTK:
                return parseIfStmt();
            case WHILETK:
                return parseWhileStmt();
            case SWITCHTK:
                return parseSwitchStmt();
            case BREAKTK:
                return parseBreakStmt();
            case CONTINUETK:
                return parseContinueStmt();
            case RETURNTK:
                return parseReturnStmt();
            case PRINTFTK:
                return parsePrintfStmt();
            case FORTK:
                Stmt node = new Stmt(Stmt.StmtType.FOR);
                node.addChild(parseForStmt());
                return node;
            default:
                if (isAssignStmt()) {
                    return parseAssignStmt();
                } else {
                    return parseExpStmt();
                }
        }
    }

    private ForStmt parseForStmt() {
        ForStmt node = new ForStmt();
        consumeExact(node, TokenType.FORTK);
        consumeExact(node, TokenType.LPARENT);
        if (!stream.check(TokenType.SEMICN)) {
            node.addChild(parseForAssignList());
        }
        consumeExact(node, TokenType.SEMICN);
        if (!stream.check(TokenType.SEMICN)) {
            node.addChild(parseCond());
        }
        consumeExact(node, TokenType.SEMICN);
        if (!stream.check(TokenType.RPARENT)) {
            node.addChild(parseForAssignList());
        }
        consumeOrReport(node, TokenType.RPARENT, ErrorType.MISSING_RPARENT);
        node.addChild(parseStmt());
        return node;
    }

    private ForAssignList parseForAssignList() {
        ForAssignList node = new ForAssignList();
        node.addChild(parseLVal());
        consumeExact(node, TokenType.ASSIGN);
        node.addChild(parseExp());
        while (stream.check(TokenType.COMMA)) {
            consumeExact(node, TokenType.COMMA);
            node.addChild(parseLVal());
            consumeExact(node, TokenType.ASSIGN);
            node.addChild(parseExp());
        }
        return node;
    }


    // FuncDef → FuncType Ident '(' [FuncFParams] ')' Block
    public FuncDef parseFuncDef() {
        FuncDef node = new FuncDef();
        node .addChild(parseFuncType());
        consumeExact(node, TokenType.IDENFR);
        consumeExact(node, TokenType.LPARENT);
        if (stream.check(TokenType.INTTK)
                || stream.check(TokenType.CHARTK)) {
            node.addChild(parseFuncFParams());
        }
        // j error
        consumeOrReport(node, TokenType.RPARENT, ErrorType.MISSING_RPARENT);
        node.addChild(parseBlock());
        return node;
    }

    //  MainFuncDef → 'int' 'main' '(' ')' Block
    public MainFuncDef parseMainFuncDef() {
        MainFuncDef node = new MainFuncDef();
        consumeExact(node, TokenType.INTTK);
        consumeExact(node, TokenType.MAINTK);
        consumeExact(node, TokenType.LPARENT);
        // j error
        consumeOrReport(node, TokenType.RPARENT, ErrorType.MISSING_RPARENT);
        node.addChild(parseBlock());
        return node;
    }

    // Stmt Helper //
    private Stmt parseBlockStmt() {
        Stmt node = new Stmt(Stmt.StmtType.BLOCK);
        node.addChild(parseBlock());
        return node;
    }

    // 'if' '(' Cond ')' Stmt [ 'else' Stmt ] // j
    private Stmt parseIfStmt() {
        Stmt node = new Stmt(Stmt.StmtType.IF);
        consumeExact(node, TokenType.IFTK);
        consumeExact(node, TokenType.LPARENT);
        node.addChild(parseCond());
        // j error
        consumeOrReport(node, TokenType.RPARENT, ErrorType.MISSING_RPARENT);
        node.addChild(parseStmt());
        if (stream.check(TokenType.ELSETK)) {
            consumeExact(node, TokenType.ELSETK);
            node.addChild(parseStmt());
        }
        return node;
    }

    // 'while' '(' Cond ')' Stmt
    private Stmt parseWhileStmt() {
        Stmt node = new Stmt(Stmt.StmtType.WHILE);
        consumeExact(node, TokenType.WHILETK);
        consumeExact(node, TokenType.LPARENT);
        node.addChild(parseCond());
        // j error
        consumeOrReport(node, TokenType.RPARENT, ErrorType.MISSING_RPARENT);
        node.addChild(parseStmt());
        return node;
    }

    // 'switch' '(' Exp ')' '{' { CaseStmt } '}'
    private Stmt parseSwitchStmt() {
        Stmt node = new Stmt(Stmt.StmtType.SWITCH);
        consumeExact(node, TokenType.SWITCHTK);
        consumeExact(node, TokenType.LPARENT);
        node.addChild(parseExp());
        // j error
        consumeOrReport(node, TokenType.RPARENT, ErrorType.MISSING_RPARENT);
        consumeExact(node, TokenType.LBRACE);
        while (stream.check(TokenType.CASETK) || stream.check(TokenType.DEFAULTTK)) {
            node.addChild(parseCaseStmt());
        }
        consumeExact(node, TokenType.RBRACE);
        return node;
    }

    // 'case' Number ':' { Stmt }
    //         | 'default' ':' { Stmt }
    private CaseStmt parseCaseStmt() {
        CaseStmt node = new CaseStmt();
        if (stream.check(TokenType.CASETK)) {
            consumeExact(node, TokenType.CASETK);
            node.addChild(parseNumber());
        }
        else {
            consumeExact(node, TokenType.DEFAULTTK);
        }
        consumeExact(node, TokenType.COLON);
        while (!stream.check(TokenType.CASETK)
                && !stream.check(TokenType.DEFAULTTK)
                && !stream.check(TokenType.RBRACE)
                && !stream.isEnd()) {
            node.addChild(parseStmt());
        }
        return node;
    }

    private Stmt parseContinueStmt() {
        Stmt node = new Stmt(Stmt.StmtType.CONTINUE);
        consumeExact(node, TokenType.CONTINUETK);
        // i error
        consumeOrReport(node, TokenType.SEMICN,  ErrorType.MISSING_SEMICN);
        return node;
    }

    private Stmt parseBreakStmt() {
        Stmt node = new Stmt(Stmt.StmtType.BREAK);
        consumeExact(node, TokenType.BREAKTK);
        // i error
        consumeOrReport(node, TokenType.SEMICN,  ErrorType.MISSING_SEMICN);
        return node;
    }

    // 'return' [ Exp ] ';'
    private Stmt parseReturnStmt() {
        Stmt node = new Stmt(Stmt.StmtType.RETURN);
        consumeExact(node, TokenType.RETURNTK);
        if (isExpStart(stream.peek(0).getType())) {
            node.addChild(parseExp());
        }
        // i error
        consumeOrReport(node, TokenType.SEMICN,  ErrorType.MISSING_SEMICN);
        return node;
    }

    // 'printf' '(' StringConst { ',' Exp } ')' ';'
    private Stmt parsePrintfStmt() {
        Stmt node = new Stmt(Stmt.StmtType.PRINTF);
        consumeExact(node, TokenType.PRINTFTK);
        consumeExact(node, TokenType.LPARENT);
        consumeExact(node, TokenType.STRCON);
        while (stream.check(TokenType.COMMA)) {
            consumeExact(node, TokenType.COMMA);
            node.addChild(parseExp());
        }
        // j error
        consumeOrReport(node, TokenType.RPARENT, ErrorType.MISSING_RPARENT);
        // i error
        consumeOrReport(node, TokenType.SEMICN,   ErrorType.MISSING_SEMICN);

        return node;
    }

    // LVal '=' Exp ';'
    private Stmt parseAssignStmt() {
        Stmt node = new Stmt(Stmt.StmtType.ASSIGN);
        node.addChild(parseLVal());
        consumeExact(node, TokenType.ASSIGN);
        node.addChild(parseExp());
        // i error
        consumeOrReport(node, TokenType.SEMICN,   ErrorType.MISSING_SEMICN);
        return node;
    }

    // [Exp] ';'
    private Stmt parseExpStmt() {
        Stmt node = new Stmt(Stmt.StmtType.EXP);
        if (isExpStart(stream.peek(0).getType())) {
            node.addChild(parseExp());
        }
        // i error
        consumeOrReport(node, TokenType.SEMICN,  ErrorType.MISSING_SEMICN);
        return node;
    }

    // a = ...
    // 或 arr[Exp] = ...
    private boolean isAssignStmt() {
        if (!stream.check(TokenType.IDENFR)) {
            return false;
        }
        TokenType next = stream.peek(1).getType();
        // a = ...
        if (next == TokenType.ASSIGN) {
            return true;
        }
        if (next != TokenType.LBRACK) {
            return false;
        }
        // arr[Exp] =
        int depth = 0;
        for (int off = 1;; off++) {
            TokenType type = stream.peek(off).getType();
            if (type == TokenType.EOF
                    || type == TokenType.SEMICN
                    || type == TokenType.RBRACE) {
                return false;
            }
            // Exp 中不能有 ASSIGN，若在 RBRACK 前读到，则交由 parseVal 报错
            // Too Confusing...
            if (type == TokenType.ASSIGN) {
                return true;
            }

            if (type == TokenType.LBRACK) {
                depth++;
            }
            else if (type == TokenType.RBRACK) {
                depth--;
                if (depth == 0) {
                    return stream.peek(off + 1).getType() == TokenType.ASSIGN;
                }
            }
        }
    }


    // Global Helper //
    private boolean isExpStart(TokenType type) {
        switch (type) {
            case IDENFR, INTCON, CHARCON, BNOT, BOOLCON, AWAITTK,
                 LPARENT, PLUS, MINU, NOT:
                return true;
            default:
                return false;
        }
    }

    private boolean isFuncDefStart() {
        TokenType first = stream.peek(0).getType();

        return (first == TokenType.VOIDTK
                || first == TokenType.INTTK
                || first == TokenType.CHARTK)
                && stream.peek(1).getType() == TokenType.IDENFR
                && stream.peek(2).getType() == TokenType.LPARENT;
    }

    private void consumeExact(Node node, TokenType type) {
        if (!stream.check(type)) {
            throw new IllegalStateException(
                    "Expected " + type + ", found " + stream.peek(0)
            );
        }
        node.addChild(new TokenNode(stream.consume()));
    }

    private void consumeOrReport(
            Node node,
            TokenType expected,
            ErrorType errorType) {

        if (stream.check(expected)) {
            consumeExact(node, expected);
        } else {
            errorHandler.addError(stream.prevLine(), errorType);
        }
    }

    private boolean isGlobalDeclStart() {
        TokenType first = stream.peek(0).getType();

        if (first == TokenType.CONSTTK
                || first == TokenType.STATICTK) {
            return true;
        }

        if (first != TokenType.INTTK
                && first != TokenType.CHARTK) {
            return false;
        }

        return stream.peek(1).getType() == TokenType.IDENFR
                && stream.peek(2).getType() != TokenType.LPARENT;
    }
}
