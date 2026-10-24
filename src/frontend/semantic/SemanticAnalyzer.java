package frontend.semantic;

import frontend.ast.CompUnit;
import frontend.ast.Node;
import frontend.ast.block.Block;
import frontend.ast.decl.BType;
import frontend.ast.decl.ConstDecl;
import frontend.ast.decl.ConstDef;
import frontend.ast.decl.VarDecl;
import frontend.ast.decl.VarDef;
import frontend.ast.exp.LVal;
import frontend.ast.exp.UnaryExp;
import frontend.ast.func.FuncDef;
import frontend.ast.func.FuncFParam;
import frontend.ast.func.FuncFParams;
import frontend.ast.func.FuncType;
import frontend.ast.func.MainFuncDef;
import frontend.ast.token.TokenNode;
import frontend.error.ErrorHandler;
import frontend.error.ErrorType;
import frontend.lexer.Token;
import frontend.lexer.TokenType;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

public class SemanticAnalyzer {
    private SymbolManager symbolManager;
    private ErrorHandler errorHandler;

    // 内建函数无需定义
    private static final Set<String> BUILTIN_FUNCS = Set.of(
            "get_int",
            "get_char",
            "get_string",
            "put_int",
            "put_char",
            "put_string"
    );

    public SemanticAnalyzer(ErrorHandler errorHandler) {
        this.symbolManager = new SymbolManager();
        this.errorHandler = errorHandler;
    }

    public SymbolManager getSymbolManager() {
        return symbolManager;
    }

    // 语义分析入口
    public void analyze(CompUnit root) {
        visit(root);
    }

    public void visit(Node node) {
        if (node instanceof ConstDecl decl) {
            visitConstDecl(decl);
        }
        else if (node instanceof VarDecl decl) {
            visitVarDecl(decl);
        }
        else if (node instanceof FuncDef func) {
            visitFuncDef(func);
        }
        else if (node instanceof MainFuncDef main) {
            visitMainFuncDef(main);
        }
        else if (node instanceof Block block) {
            visitBlock(block, List.of());
        }
        // c：使用未定义标识符
        else if (node instanceof LVal lval) {
            visitLVal(lval);
        }
        else if (node instanceof UnaryExp unaryExp) {
            visitUnaryExp(unaryExp);
        }
        //
        else {
            for (Node child : node.getChildren()) {
                visit(child);
            }
        }
    }

    // b error
    private void addSymbol(Symbol symbol) {
        if (!symbolManager.addSymbol(symbol)) {
            errorHandler.addError(
                    symbol.getLine(),
                    ErrorType.REDEFINED_IDENT
            );
        }
    }

    private void visitConstDecl(ConstDecl decl) {
        BType bType = findChild(decl, BType.class);
        for (Node child : decl.getChildren()) {
            if (child instanceof ConstDef def) {
                Token ident = findToken(def, TokenType.IDENFR); // 标识符
                boolean isArray = hasToken(def, TokenType.LBRACK);
                ValueType type = getValueType(bType, isArray);

                addSymbol(Symbol.constSym(ident.getContent(), type, ident.getLine()));
                visit(def);
            }
        }
    }

    private void visitVarDecl(VarDecl decl) {
        BType bType = findChild(decl, BType.class);
        boolean isStatic = hasToken(decl, TokenType.STATICTK);

        for (Node child : decl.getChildren()) {
            if (child instanceof VarDef def) {
                Token ident = findToken(def, TokenType.IDENFR);
                boolean isArray = hasToken(def, TokenType.LBRACK);
                ValueType type = getValueType(bType, isArray);

                addSymbol(Symbol.varSym(ident.getContent(), type, isStatic, ident.getLine()));
                visit(def);
            }
        }
    }

    private void visitFuncDef(FuncDef func) {
        FuncType funcType = findChild(func, FuncType.class);
        Token ident = findToken(func, TokenType.IDENFR);
        ValueType retType = getRetType(funcType); // 返回值类型

        // 形参
        List<Symbol> parameters = new ArrayList<>();
        FuncFParams paramsNode = findChild(func, FuncFParams.class);

        if (paramsNode != null) {
            for (Node child : paramsNode.getChildren()) {
                if (child instanceof FuncFParam param) {
                    parameters.add(createParam(param));
                }
            }
        }

        List<ValueType> paramTypes = new ArrayList<>();
        for (Symbol param : parameters) {
            paramTypes.add(param.getValType());
        }

        // 函数名在全局作用域
        addSymbol(Symbol.funcSym(ident.getContent(), retType, paramTypes, ident.getLine()));

        Block body = findChild(func, Block.class);
        // 形参在函数体作用域！
        visitBlock(body, parameters);

    }

    private void visitMainFuncDef(MainFuncDef main) {
        // main 不加入符号表
        Block body = findChild(main, Block.class);
        visitBlock(body, List.of());
    }

    // 形参属于 Block 作用域
    private void visitBlock(Block block, List<Symbol> parameters) {
        symbolManager.enterScope();
        for (Symbol param : parameters) {
            addSymbol(param);
        }

        for (Node child : block.getChildren()) {
            visit(child);
        }

        symbolManager.exitScope();
    }

    private void visitLVal(LVal lval) {
        Token ident = findToken(lval, TokenType.IDENFR);
        Symbol symbol = symbolManager.findAll(ident.getContent());
        if (symbol == null) {
            // c error
            errorHandler.addError(
                    ident.getLine(),
                    ErrorType.UNDEFINED_IDENT
            );
        }
        for (Node child : lval.getChildren()) {
            visit(child);
        }
    }

    private void visitUnaryExp(UnaryExp unaryExp) {
        if (hasToken(unaryExp, TokenType.LPARENT) && hasToken(unaryExp, TokenType.IDENFR)) {
            // 是函数
            Token ident = findToken(unaryExp, TokenType.IDENFR);
            String funcName = ident.getContent();

            Symbol symbol = symbolManager.findAll(funcName);

            if (symbol == null && !BUILTIN_FUNCS.contains(funcName)) {
                // c error
                errorHandler.addError(
                        ident.getLine(),
                        ErrorType.UNDEFINED_IDENT
                );
            }
        }
        for (Node child : unaryExp.getChildren()) {
            visit(child);
        }
    }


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
                        "Unexpected BType:" + token
                );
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
                        "Unexpected FuncType: " + token
                );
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
                "Cannot find token of type " + type
        );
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
        for (Node child : node.getChildren()) {
            if (child instanceof TokenNode tokenNode) {
                return tokenNode.getToken();
            }
        }
        throw new IllegalStateException(
                "Cannot find token in node"
        );
    }
}
