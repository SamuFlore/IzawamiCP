package frontend.semantic;

import frontend.ast.CompUnit;
import frontend.ast.Node;
import frontend.ast.block.Block;
import frontend.ast.block.BlockItem;
import frontend.ast.decl.BType;
import frontend.ast.decl.ConstDecl;
import frontend.ast.decl.ConstDef;
import frontend.ast.decl.ConstInitVal;
import frontend.ast.decl.InitVal;
import frontend.ast.decl.VarDecl;
import frontend.ast.decl.VarDef;
import frontend.ast.exp.Cond;
import frontend.ast.exp.ConstExp;
import frontend.ast.exp.Exp;
import frontend.ast.exp.FuncRParams;
import frontend.ast.exp.LVal;
import frontend.ast.exp.Number;
import frontend.ast.exp.UnaryExp;
import frontend.ast.exp.UnaryOp;
import frontend.ast.func.FuncDef;
import frontend.ast.func.FuncFParam;
import frontend.ast.func.FuncFParams;
import frontend.ast.func.FuncType;
import frontend.ast.func.MainFuncDef;
import frontend.ast.stmt.CaseStmt;
import frontend.ast.stmt.Stmt;
import frontend.ast.token.TokenNode;
import frontend.error.ErrorHandler;
import frontend.error.ErrorType;
import frontend.lexer.Token;
import frontend.lexer.TokenType;
import frontend.semantic.symbol.Symbol;
import frontend.semantic.symbol.SymbolManager;
import frontend.semantic.symbol.SymbolType;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static frontend.semantic.ExpTypeResolver.isBinaryExp;
import static frontend.semantic.TypeRules.isIntOrChar;

public class SemanticAnalyzer {
    private SymbolManager symbolManager;
    private ErrorHandler errorHandler;
    private ExpTypeResolver expTypeResolver;
    private SemanticModel semanticModel;

    private record ParameterBinding(FuncFParam node, Symbol symbol) {
    }

    private ValueType curReturnType = null;
    private int loopDepth = 0;
    private int switchDepth = 0;

    // 内建函数无需定义
    private static final Map<String, Symbol> BUILTIN_FUNCS = Map.of(
            "get_int",
            Symbol.funcSym(
                    "get_int",
                    ValueType.INT,
                    List.of(),
                    0),

            "get_char",
            Symbol.funcSym(
                    "get_char",
                    ValueType.CHAR,
                    List.of(),
                    0),

            "get_string",
            Symbol.funcSym(
                    "get_string",
                    ValueType.VOID,
                    List.of(ValueType.CHAR_ARRAY, ValueType.INT),
                    0),

            "put_int",
            Symbol.funcSym(
                    "put_int",
                    ValueType.VOID,
                    List.of(ValueType.INT),
                    0),

            "put_char",
            Symbol.funcSym(
                    "put_char",
                    ValueType.VOID,
                    List.of(ValueType.CHAR),
                    0),

            "put_string",
            Symbol.funcSym(
                    "put_string",
                    ValueType.VOID,
                    List.of(ValueType.CHAR_ARRAY),
                    0));

    public SemanticAnalyzer(ErrorHandler errorHandler) {
        this.symbolManager = new SymbolManager();
        this.errorHandler = errorHandler;
        this.expTypeResolver = new ExpTypeResolver(symbolManager, BUILTIN_FUNCS);
    }

    public SymbolManager getSymbolManager() {
        return symbolManager;
    }

    public SemanticModel getSemanticModel() {
        return semanticModel;
    }

    // 语义分析入口
    public void analyze(CompUnit root) {
        symbolManager = new SymbolManager();
        expTypeResolver = new ExpTypeResolver(symbolManager, BUILTIN_FUNCS, true);
        semanticModel = new SemanticModel();

        curReturnType = null;
        loopDepth = 0;
        switchDepth = 0;
        visit(root);
    }

    // 影响符号表或需要检查语义的
    // 声明和定义：修改符号表
    // 块：改变作用域
    // 表达式：检查语义错误
    // 其他的递归求解
    public void visit(Node node) {
        if (node instanceof ConstDecl decl) {
            visitConstDecl(decl);
        } else if (node instanceof VarDecl decl) {
            visitVarDecl(decl);
        } else if (node instanceof FuncDef func) {
            visitFuncDef(func);
        } else if (node instanceof MainFuncDef main) {
            visitMainFuncDef(main);
        } else if (node instanceof Block block) {
            visitBlock(block, List.of());
        }
        // c：使用未定义标识符
        else if (node instanceof LVal lval) {
            visitLVal(lval);
        } else if (node instanceof UnaryExp unaryExp) {
            visitUnaryExp(unaryExp);
        }
        // h：修改 Const
        else if (node instanceof Stmt stmt) {
            visitStmt(stmt);
        } else if (isBinaryExp(node)) {
            visitBinaryExp(node);
        } else {
            for (Node child : node.getChildren()) {
                visit(child);
            }
        }
    }

    // b error
    private void addSymbol(Symbol symbol, Node node) {
        if (symbolManager.addSymbol(symbol)) {
            semanticModel.bindSymbol(node, symbol);
        } else {
            errorHandler.addError(
                    symbol.getLine(),
                    ErrorType.REDEFINED_IDENT);
        }
    }

    private void visitConstDecl(ConstDecl decl) {
        BType bType = findChild(decl, BType.class);
        for (Node child : decl.getChildren()) {
            if (child instanceof ConstDef def) {
                Token ident = findToken(def, TokenType.IDENFR); // 标识符
                boolean isArray = hasToken(def, TokenType.LBRACK);
                ValueType type = getValueType(bType, isArray);

                Symbol symbol = Symbol.constSym(ident.getContent(), type, ident.getLine());
                visitDefinition(def, symbol);
            }
        }
    }

    private void visitVarDecl(VarDecl decl) {
        BType bType = findChild(decl, BType.class);
        boolean isStatic = hasToken(decl, TokenType.STATICTK);

        for (Node child : decl.getChildren()) {
            if (child instanceof VarDef def) {
                visitVarDef(bType, def, isStatic);
            }
        }
    }

    private void visitVarDef(BType bType, VarDef def, boolean isStatic) {
        Token ident = findToken(def, TokenType.IDENFR);
        boolean isArray = hasToken(def, TokenType.LBRACK);
        ValueType type = getValueType(bType, isArray);

        Symbol symbol = Symbol.varSym(ident.getContent(), type, isStatic, ident.getLine());
        visitDefinition(def, symbol);
    }

    private void visitDefinition(Node def, Symbol symbol) {
        ConstExp length = findChild(def, ConstExp.class);
        if (length != null) {
            // 数组长度仍处于声明前的作用域；初值从当前声明查找符号。
            checkArrayLength(def, length);
            visit(length);
        }
        addSymbol(symbol, def);
        for (Node child : def.getChildren()) {
            if (child != length) {
                visit(child);
                if (child instanceof InitVal || child instanceof ConstInitVal) {
                    checkInitializerTypes(child, symbol.getValType());
                }
            }
        }
    }

    private void checkInitializerTypes(Node initializer, ValueType declaredType) {
        ValueType elementType = switch (declaredType) {
            case INT_ARRAY -> ValueType.INT;
            case CHAR_ARRAY -> ValueType.CHAR;
            default -> declaredType;
        };
        for (Node child : initializer.getChildren()) {
            if (child instanceof Exp || child instanceof ConstExp) {
                ValueType valueType = expTypeResolver.infer(child);
                // 保留声明初值的数值到 char 窄化，赋值语句仍要求类型完全一致。
                boolean narrowsToChar = elementType == ValueType.CHAR && valueType == ValueType.INT;
                if (valueType != ValueType.ERROR && valueType != elementType && !narrowsToChar) {
                    errorHandler.addError(getFirstToken(child).getLine(), ErrorType.TYPE_MISMATCH);
                }
            }
        }
    }

    private void visitFuncDef(FuncDef func) {
        FuncType funcType = findChild(func, FuncType.class);
        Token ident = findToken(func, TokenType.IDENFR);
        ValueType retType = getRetType(funcType); // 返回值类型

        // 形参
        List<ParameterBinding> parameters = new ArrayList<>();
        FuncFParams paramsNode = findChild(func, FuncFParams.class);

        if (paramsNode != null) {
            for (Node child : paramsNode.getChildren()) {
                if (child instanceof FuncFParam param) {
                    parameters.add(new ParameterBinding(param, createParam(param)));
                }
            }
        }

        List<ValueType> paramTypes = new ArrayList<>();
        for (ParameterBinding parameter : parameters) {
            paramTypes.add(parameter.symbol().getValType());
        }

        // 函数名在全局作用域
        Symbol symbol = Symbol.funcSym(ident.getContent(), retType, paramTypes, ident.getLine());
        addSymbol(symbol, func);

        Block body = findChild(func, Block.class);
        ValueType oldReturnType = curReturnType;
        curReturnType = retType;

        // 形参在函数体作用域！
        visitBlock(body, parameters);

        if (retType != ValueType.VOID) {
            checkMissingReturn(body);
        }

        curReturnType = oldReturnType;

    }

    private void visitMainFuncDef(MainFuncDef main) {
        // main 不加入符号表
        Block body = findChild(main, Block.class);
        ValueType oldReturnType = curReturnType;
        curReturnType = ValueType.INT;
        visitBlock(body, List.of());

        checkMissingReturn(body);

        curReturnType = oldReturnType;
    }

    // 形参属于 Block 作用域
    private void visitBlock(Block block, List<ParameterBinding> parameters) {
        symbolManager.enterScope();

        for (ParameterBinding parameter : parameters) {
            addSymbol(parameter.symbol(), parameter.node());
        }

        for (Node child : block.getChildren()) {
            visit(child);
        }

        symbolManager.exitScope();
    }

    private void visitLVal(LVal lval) {
        Token ident = findToken(lval, TokenType.IDENFR);
        Symbol symbol = symbolManager.findAll(ident.getContent());
        if (symbol != null) {
            semanticModel.bindSymbol(lval, symbol);
        }
        if (symbol == null) {
            // c error
            errorHandler.addError(
                    ident.getLine(),
                    ErrorType.UNDEFINED_IDENT);
        } else if (symbol.getSymType() == SymbolType.FUNC) {
            // e error：函数当变量用
            errorHandler.addError(
                    ident.getLine(),
                    ErrorType.TYPE_MISMATCH);
        } else if (hasToken(lval, TokenType.LBRACK)) {
            ValueType type = symbol.getValType();
            boolean isArray = type == ValueType.INT_ARRAY || type == ValueType.CHAR_ARRAY;
            if (!isArray) {
                // e error：非数组进行下标访问
                errorHandler.addError(
                        ident.getLine(),
                        ErrorType.TYPE_MISMATCH);
            } else {
                Exp index = findChild(lval, Exp.class);
                ValueType indexType = expTypeResolver.infer(index);
                if (indexType != ValueType.ERROR && indexType != ValueType.INT) {
                    // e error：（访问时）数组下标非 int
                    Token lBrack = findToken(lval, TokenType.LBRACK);
                    errorHandler.addError(
                            lBrack.getLine(),
                            ErrorType.TYPE_MISMATCH);
                }
            }
        }
        for (Node child : lval.getChildren()) {
            visit(child);
        }
    }

    private void visitUnaryExp(UnaryExp unaryExp) {
        if (findChild(unaryExp, UnaryExp.class) != null) {
            unaryExp = checkUnaryChain(unaryExp);
        }

        if (hasToken(unaryExp, TokenType.LPARENT) && hasToken(unaryExp, TokenType.IDENFR)) {
            // 函数调用
            Token ident = findToken(unaryExp, TokenType.IDENFR);
            String funcName = ident.getContent();

            Symbol symbol = symbolManager.findAll(funcName);

            if (symbol == null) {
                symbol = BUILTIN_FUNCS.get(funcName);
            }
            if (symbol != null) {
                semanticModel.bindSymbol(unaryExp, symbol);
            }

            if (symbol == null) {
                // c error：未定义标识符
                errorHandler.addError(ident.getLine(), ErrorType.UNDEFINED_IDENT);
            } else if (symbol.getSymType() != SymbolType.FUNC) {
                // e error：变量当函数
                errorHandler.addError(ident.getLine(), ErrorType.TYPE_MISMATCH);
            } else {
                FuncRParams params = findChild(unaryExp, FuncRParams.class);
                int realCnt = countArgs(params);
                int needCnt = symbol.getParameterType().size();

                if (realCnt != needCnt) {
                    // d error：实参数量不匹配
                    errorHandler.addError(ident.getLine(), ErrorType.PARAM_CNT_MISMATCH);
                } else if (params != null) {
                    int index = 0;
                    for (Node child : params.getChildren()) {
                        if (child instanceof Exp exp) {
                            ValueType realType = expTypeResolver.infer(exp);
                            ValueType needType = symbol.getParameterType().get(index);

                            if (realType != ValueType.ERROR
                                    && needType != ValueType.ERROR && realType != needType) {
                                // e error：形参实参类型不匹配
                                errorHandler.addError(ident.getLine(), ErrorType.TYPE_MISMATCH);
                                break;
                            }
                            index++;
                        }
                    }
                }
            }
        }

        for (Node child : unaryExp.getChildren()) {
            visit(child);
        }
    }

    // 检查连续的一元运算和强转，返回最内层 UnaryExp
    private UnaryExp checkUnaryChain(UnaryExp unaryExp) {
        Deque<UnaryExp> pending = new ArrayDeque<>();
        UnaryExp operand;

        // 从外向内收集一元运算和强转节点
        while ((operand = findChild(unaryExp, UnaryExp.class)) != null) {
            pending.push(unaryExp);
            unaryExp = operand;
        }

        ValueType type = expTypeResolver.infer(unaryExp);

        // 从内向外检查类型
        while (!pending.isEmpty()) {
            UnaryExp node = pending.pop();
            UnaryOp unaryOp = findChild(node, UnaryOp.class);
            BType castType = findChild(node, BType.class);
            Token token = getFirstToken(unaryOp != null ? unaryOp : castType);

            ValueType result = unaryOp != null
                    ? TypeRules.unary(token.getType(), type)
                    : TypeRules.cast(token.getType(), type);

            if (type != ValueType.ERROR && result == ValueType.ERROR) {
                errorHandler.addError(token.getLine(), ErrorType.TYPE_MISMATCH);
            }

            type = result;
        }

        return unaryExp;
    }

    private void visitStmt(Stmt stmt) {
        Stmt.StmtType type = stmt.getStmtType();
        switch (type) {
            case ASSIGN:
                checkAssign(stmt);
                break;
            case RETURN:
                checkReturn(stmt);
                break;
            case SWITCH:
                checkSwitch(stmt);
                checkDuplicateCase(stmt);
                break;
            case PRINTF:
                checkPrintf(stmt);
                break;
            case WHILE:
                checkCondition(stmt);
                break;
            case IF:
                if (findChild(stmt, VarDef.class) != null) {
                    checkIf(stmt);
                    return;
                }
                checkCondition(stmt);
                break;
            case BREAK:
                if (loopDepth == 0 && switchDepth == 0) {
                    Token brk = findToken(stmt, TokenType.BREAKTK);
                    // m error: 无效 break
                    errorHandler.addError(
                            brk.getLine(),
                            ErrorType.INVALID_BREAK_CONTINUE);
                }
                break;
            case CONTINUE:
                if (loopDepth == 0) {
                    Token ctn = findToken(stmt, TokenType.CONTINUETK);
                    // m error: 无效 continue
                    errorHandler.addError(
                            ctn.getLine(),
                            ErrorType.INVALID_BREAK_CONTINUE);
                }
                break;
            default:
                break;
        }
        if (type == Stmt.StmtType.WHILE) {
            loopDepth++;
        }
        if (type == Stmt.StmtType.SWITCH) {
            switchDepth++;
        }

        for (Node child : stmt.getChildren()) {
            visit(child);
        }

        if (type == Stmt.StmtType.WHILE) {
            loopDepth--;
        }
        if (type == Stmt.StmtType.SWITCH) {
            switchDepth--;
        }
    }

    // Stmt

    private void checkAssign(Stmt stmt) {
        LVal lval = findChild(stmt, LVal.class);
        Exp exp = findChild(stmt, Exp.class);
        Token assign = findToken(stmt, TokenType.ASSIGN);

        checkAssign(lval, exp, assign);
    }

    private void checkAssign(LVal lval, Exp exp, Token assign) {
        if (!checkWritable(lval)) {
            return;
        }

        ValueType left = expTypeResolver.infer(lval);
        ValueType right = expTypeResolver.infer(exp);

        if (left == ValueType.ERROR || right == ValueType.ERROR) {
            return;
        }

        if (left != right) {
            errorHandler.addError(assign.getLine(), ErrorType.TYPE_MISMATCH);
        }
    }

    private void checkIf(Stmt stmt) {
        List<Node> children = stmt.getChildren();
        VarDef varDef = findChild(stmt, VarDef.class);
        BType bType = findChild(stmt, BType.class);
        symbolManager.enterScope();
        visitVarDef(bType, varDef, false);
        for (Node child : children) {
            if (child instanceof Stmt tmp_stmt) {
                visitStmt(tmp_stmt);
            }
        }

        symbolManager.exitScope();
    }

    /**
     * 检查左值所引用的符号是否可写
     */
    private boolean checkWritable(LVal lval) {
        Token ident = findToken(lval, TokenType.IDENFR);
        Symbol symbol = symbolManager.findAll(ident.getContent());

        if (symbol == null) {
            return false;
        }

        if (symbol.getSymType() == SymbolType.CONST) {
            errorHandler.addError(ident.getLine(), ErrorType.EDIT_CONST);
            return false;
        }

        return symbol.getSymType() == SymbolType.VAR;
    }

    private void checkReturn(Stmt stmt) {
        Exp exp = findChild(stmt, Exp.class);
        if (curReturnType == null) {
            return;
        }
        Token ret = findToken(stmt, TokenType.RETURNTK);
        // void
        if (curReturnType == ValueType.VOID) {
            if (exp != null) {
                // f error: void 返回
                errorHandler.addError(
                        ret.getLine(),
                        ErrorType.VOID_BUT_RETURN);
            }
            return;
        }
        if (exp == null) { // 非 void 却返回空x f
            errorHandler.addError(
                    ret.getLine(),
                    ErrorType.TYPE_MISMATCH);
            return;
        }

        ValueType realType = expTypeResolver.infer(exp);
        if (realType != ValueType.ERROR && realType != curReturnType) {
            // e error: 函数返回值类型不匹配
            errorHandler.addError(
                    ret.getLine(),
                    ErrorType.TYPE_MISMATCH);
        }
    }

    private void checkSwitch(Stmt stmt) {
        Exp exp = findChild(stmt, Exp.class);
        ValueType switchType = expTypeResolver.infer(exp);

        if (switchType == ValueType.ERROR) {
            return;
        }
        if (!isIntOrChar(switchType)) {
            Token sw = findToken(stmt, TokenType.SWITCHTK);
            // e error：switch 中使用非基本类型
            errorHandler.addError(
                    sw.getLine(),
                    ErrorType.TYPE_MISMATCH);
            return;
        }

        for (Node child : stmt.getChildren()) {
            if (child instanceof CaseStmt caseStmt) {
                Number num = findChild(caseStmt, Number.class);
                if (num == null) {
                    continue; // default
                }
                ValueType caseType = expTypeResolver.infer(num);
                if (caseType != ValueType.ERROR && caseType != switchType) {
                    Token caseVal = getFirstToken(num);
                    // e error：case 和 switch 中类型不一致
                    errorHandler.addError(
                            caseVal.getLine(),
                            ErrorType.TYPE_MISMATCH);
                }
            }
        }
    }

    private void checkPrintf(Stmt stmt) {
        Token formatToken = findToken(stmt, TokenType.STRCON);
        String format = formatToken.getContent();
        List<ValueType> needTypes = new ArrayList<>();

        for (int i = 0; i < format.length() - 1; i++) {
            if (format.charAt(i) != '%') {
                continue;
            }
            char specifier = format.charAt(i + 1);

            switch (specifier) {
                case 'd':
                    needTypes.add(ValueType.INT);
                    break;
                case 'c':
                    needTypes.add(ValueType.CHAR);
                    break;
                case 's':
                    needTypes.add(ValueType.CHAR_ARRAY);
                    break;
                default:
                    continue;
            }
            i++;
        }
        List<Exp> args = new ArrayList<>();
        for (Node child : stmt.getChildren()) {
            if (child instanceof Exp exp) {
                args.add(exp);
            }
        }

        Token printf = findToken(stmt, TokenType.PRINTFTK);

        if (args.size() != needTypes.size()) {
            // l error: 格式字符和表达式数量不匹配
            errorHandler.addError(
                    printf.getLine(),
                    ErrorType.PRINTF_MISMATCH);
            return;
        }
        for (int i = 0; i < args.size(); i++) {
            ValueType realType = expTypeResolver.infer(args.get(i));
            ValueType needType = needTypes.get(i);
            if (realType != ValueType.ERROR && realType != needType) {
                // e error：格式字符和表达式类型不匹配
                errorHandler.addError(
                        printf.getLine(),
                        ErrorType.TYPE_MISMATCH);
                break;
            }
        }
    }

    private void checkCondition(Stmt stmt) {
        checkCondition(findChild(stmt, Cond.class), getFirstToken(stmt));
    }

    private void checkCondition(Node condition, Token keyword) {
        if (condition == null) {
            return;
        }

        ValueType type = expTypeResolver.infer(condition);

        if (type != ValueType.ERROR && !isIntOrChar(type)) {
            errorHandler.addError(keyword.getLine(), ErrorType.TYPE_MISMATCH);
        }
    }

    private void checkDuplicateCase(Stmt stmt) {
        Set<String> caseValues = new HashSet<>(); // K: case 中的值
        boolean hasDefault = false;
        for (Node child : stmt.getChildren()) {
            if (!(child instanceof CaseStmt caseStmt)) {
                continue;
            }

            // default
            if (hasToken(caseStmt, TokenType.DEFAULTTK)) {
                Token dft = findToken(caseStmt, TokenType.DEFAULTTK);
                if (hasDefault) {
                    // n error: 重复 default
                    errorHandler.addError(
                            dft.getLine(),
                            ErrorType.DUP_CASE_DEFAULT);
                }
                hasDefault = true;
                continue;
            }

            // case
            Number num = findChild(caseStmt, Number.class);
            if (num == null) {
                continue;
            }
            Token value = getFirstToken(num);
            String key = value.getType() + ":" + value.getContent();
            if (!caseValues.add(key)) {
                // n error: 重复 case
                Token cs = findToken(caseStmt, TokenType.CASETK);
                errorHandler.addError(
                        cs.getLine(),
                        ErrorType.DUP_CASE_DEFAULT);
            }
        }
    }

    // Helper

    private Symbol createParam(FuncFParam param) {
        BType bType = findChild(param, BType.class);
        Token ident = findToken(param, TokenType.IDENFR);
        boolean isArray = hasToken(param, TokenType.LBRACK);
        return Symbol.varSym(ident.getContent(), getValueType(bType, isArray), false, ident.getLine());
    }

    private ValueType getValueType(BType node, boolean isArray) {
        Token token = getFirstToken(node);

        ValueType valType = null;

        switch (token.getType()) {
            case INTTK:
                valType = isArray ? ValueType.INT_ARRAY : ValueType.INT;
                break;
            case CHARTK:
                valType = isArray ? ValueType.CHAR_ARRAY : ValueType.CHAR;
                break;
            default:
                throw new IllegalStateException(
                        "Unexpected BType:" + token);
        }
        return valType;
    }

    // 函数返回值
    private ValueType getRetType(FuncType func) {
        Token token = getFirstToken(func);
        ValueType retType = null;

        switch (token.getType()) {
            case VOIDTK:
                retType = ValueType.VOID;
                break;
            case INTTK:
                retType = ValueType.INT;
                break;
            case CHARTK:
                retType = ValueType.CHAR;
                break;
            default:
                throw new IllegalStateException(
                        "Unexpected FuncType: " + token);
        }
        return retType;
    }

    // 在 Node 的直接子节点中找一个 T 类型的子节点
    private <T extends Node> T findChild(Node node, Class<T> clazz) {
        for (Node child : node.getChildren()) {
            if (clazz.isInstance(child)) {
                return clazz.cast(child);
            }
        }
        return null;
    }

    // 查找 node 的子节点中的指定 Token
    private Token findToken(Node node, TokenType type) {
        for (Node child : node.getChildren()) {
            if (child instanceof TokenNode tokenNode) {
                Token token = tokenNode.getToken();
                if (token.getType() == type) {
                    return token;
                }
            }
        }
        throw new IllegalStateException(
                "Cannot find token of type " + type);
    }

    private boolean hasToken(Node node, TokenType type) {
        for (Node child : node.getChildren()) {
            if (child instanceof TokenNode tokenNode
                    && tokenNode.getToken().getType() == type) {
                return true;
            }
        }
        return false;
    }

    private Token getFirstToken(Node node) {
        while (!(node instanceof TokenNode)) {
            if (node.getChildren().isEmpty()) {
                throw new IllegalStateException("Cannot find token in node");
            }
            node = node.getChildren().get(0);
        }
        return ((TokenNode) node).getToken();
    }

    private int countArgs(FuncRParams params) {
        if (params == null) {
            return 0;
        }
        int count = 0;
        for (Node child : params.getChildren()) {
            if (child instanceof Exp) {
                count++;
            }
        }
        return count;
    }

    private void visitBinaryExp(Node node) {
        if (node.getChildren().size() != 3) {
            for (Node child : node.getChildren()) {
                visit(child);
            }
            return;
        }

        // 保持原有的检查顺序：先检查当前操作符，再遍历左侧和右侧。
        Deque<Node> pendingRight = new ArrayDeque<>();
        while (node.getChildren().size() == 3) {
            checkBinaryExp(node);
            pendingRight.push(node.getChildren().get(2));
            node = node.getChildren().get(0);
        }
        visit(node);
        while (!pendingRight.isEmpty()) {
            visit(pendingRight.pop());
        }
    }

    private void checkBinaryExp(Node node) {
        List<Node> children = node.getChildren();
        if (children.size() != 3) {
            return;
        }

        Node leftNode = children.get(0);
        Node rightNode = children.get(2);

        ValueType leftVal = expTypeResolver.infer(leftNode);
        ValueType rightVal = expTypeResolver.infer(rightNode);

        if (leftVal == ValueType.ERROR || rightVal == ValueType.ERROR) {
            return;
        }

        Token operator = ((TokenNode) children.get(1)).getToken();
        ValueType result = TypeRules.binary(operator.getType(), leftVal, rightVal);

        if (result == ValueType.ERROR) {
            errorHandler.addError(operator.getLine(), ErrorType.TYPE_MISMATCH);
        }
    }

    private void checkArrayLength(Node def, ConstExp length) {
        ValueType type = expTypeResolver.infer(length);
        if (type != ValueType.ERROR && type != ValueType.INT) {
            // e error：（定义时）数组下标非 int
            Token lBrack = findToken(def, TokenType.LBRACK);
            errorHandler.addError(
                    lBrack.getLine(),
                    ErrorType.TYPE_MISMATCH);
        }
    }

    private void checkMissingReturn(Block block) {
        if (!hasFinalReturn(block)) {
            Token rBrace = findToken(block, TokenType.RBRACE);
            // g error: 非 void 函数末尾无 return
            errorHandler.addError(
                    rBrace.getLine(),
                    ErrorType.MISSING_RETURN);
        }
    }

    private boolean hasFinalReturn(Block block) {
        BlockItem lastItem = null;
        for (Node child : block.getChildren()) {
            if (child instanceof BlockItem item) {
                lastItem = item;
            }
        }

        // 空函数体
        if (lastItem == null) {
            return false;
        }

        Stmt lastStmt = findChild(lastItem, Stmt.class);

        if (lastStmt == null) {
            return false;
        }

        return lastStmt.getStmtType() == Stmt.StmtType.RETURN;
    }

    /**
     * 递归检查所有子节点
     */
    private void visitChildren(Node node) {
        for (Node child : node.getChildren()) {
            visit(child);
        }
    }

    /**
     * 在新作用域中执行语义分析
     */
    private void withScope(Runnable action) {
        symbolManager.enterScope();

        try {
            action.run();
        } finally {
            symbolManager.exitScope();
        }
    }

    /**
     * 在循环上下文中执行语义分析
     */
    private void withLoop(Runnable action) {
        loopDepth++;

        try {
            action.run();
        } finally {
            loopDepth--;
        }
    }

    /**
     * 在 switch 上下文中执行语义分析
     */
    private void withSwitch(Runnable action) {
        switchDepth++;

        try {
            action.run();
        } finally {
            switchDepth--;
        }
    }
}
