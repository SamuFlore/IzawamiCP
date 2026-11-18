package midend.ir.generator;

import frontend.ast.CompUnit;
import frontend.ast.Node;
import frontend.ast.block.Block;
import frontend.ast.block.BlockItem;
import frontend.ast.decl.*;
import frontend.ast.exp.*;
import frontend.ast.exp.Number;
import frontend.ast.func.FuncDef;
import frontend.ast.func.FuncFParam;
import frontend.ast.func.FuncFParams;
import frontend.ast.func.MainFuncDef;
import frontend.ast.stmt.CaseStmt;
import frontend.ast.stmt.Stmt;
import frontend.ast.token.TokenNode;
import frontend.lexer.Token;
import frontend.lexer.TokenType;
import frontend.semantic.SemanticModel;
import frontend.semantic.Symbol;
import frontend.semantic.ValueType;
import midend.ir.binding.IRBinding;
import midend.ir.binding.IRBindingTable;
import midend.ir.block.BasicBlock;
import midend.ir.builder.IRBuilder;
import midend.ir.constant.ConstExprEvaluator;
import midend.ir.function.Function;
import midend.ir.global.GlobalVar;
import midend.ir.instruct.BinaryOp;
import midend.ir.instruct.CastOp;
import midend.ir.instruct.ICmpPredicate;
import midend.ir.module.IRModule;
import midend.ir.runtime.RuntimeLib;
import midend.ir.type.*;
import midend.ir.value.*;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

public class IRGenerator {
    private SemanticModel semanticModel;
    private IRBindingTable bindingTable;
    private IRModule module;
    private IRBuilder builder;
    private RuntimeLib runtime;
    private ConstExprEvaluator constEvaluator;
    private int staticCounter;
    private int blockCounter;

    /**
     * 控制流上下文栈
     */
    private Deque<ControlContext> controlStack = new ArrayDeque<>();

    private static class ControlContext {
        final BasicBlock breakTarget;
        final BasicBlock continueTarget;
        boolean breakUsed = false;

        ControlContext(BasicBlock breakTarget, BasicBlock continueTarget) {
            this.breakTarget = breakTarget;
            this.continueTarget = continueTarget;
        }
    }

    public IRGenerator(SemanticModel semanticModel) {
        this.semanticModel = semanticModel;
        this.bindingTable = new IRBindingTable();
        this.module = new IRModule();
        this.builder = new IRBuilder();
        this.runtime = new RuntimeLib(module);
        this.constEvaluator = new ConstExprEvaluator(semanticModel);
        this.staticCounter = 0;
    }

    /**
     * @param root AST 根
     * @return LLVM IRModule
     */
    public IRModule generateIR(CompUnit root) {
        for (Node child : root.getChildren()) { // 全局变量，常量
            if (child instanceof Decl decl) {
                genGlobalDecl(decl);
            }
        }
        for (Node child : root.getChildren()) { // 函数声明
            if (child instanceof FuncDef func) {
                declareFunc(func);
            }
        }
        for (Node child : root.getChildren()) { // 函数体
            if (child instanceof FuncDef func) {
                genFuncDef(func);
            }
            else if (child instanceof MainFuncDef main) {
                genMain(main);
            }
        }
        return module;
    }

    /**
     * MainFuncDef -> int main() Block
     */
    private void genMain(MainFuncDef main) {
        Function function = new Function("main", new FunctionType(IRTypes.I32, List.of()));
        module.addFunc(function);
        genFunctionBody(function, null, findChild(main, Block.class));
    }

    /**
     * Decl → ConstDecl | VarDecl
     */
    private void genGlobalDecl(Decl decl) {
        Node child = decl.getChildren().get(0);

        if (child instanceof VarDecl varDecl) {
            // [ 'static' ] BType VarDef { ',' VarDef } ';'
            for (Node node : varDecl.getChildren()) {
                if (node instanceof VarDef varDef) {
                    genGlobalVarDef(varDef);
                }
            }
        }
        else if (child instanceof ConstDecl constDecl) {
            // ConstDecl → 'const' BType ConstDef { ',' ConstDef } ';'
            for (Node node : constDecl.getChildren()) {
                if (node instanceof ConstDef constDef) {
                    genGlobalConstDef(constDef);
                }
            }
        }
    }

    /**
     * VarDef → Ident [ '[' ConstExp ']' ] | Ident [ '[' ConstExp ']' ] '=' InitVal
     */
    private void genGlobalVarDef(VarDef varDef) {
        Symbol symbol = semanticModel.getSymbol(varDef);
        IRType type = genDeclType(symbol, varDef);
        InitVal initVal = findChild(varDef, InitVal.class);

        Const initializer;

        if (initVal == null) {
            initializer = new ConstZero(type);
        }
        else {
            initializer = constEvaluator.evalInitVal(initVal, type);
        }

        GlobalVar global = new GlobalVar(symbol.getName(), type, initializer, false);
        module.addGlobalVar(global);

        bindingTable.bind(symbol, new IRBinding.VariableBinding(global, IRBinding.StorageKind.GLOBAL));
    }

    /**
     * ConstDef → Ident [ '[' ConstExp ']' ] '=' ConstInitVal
     */
    private void genGlobalConstDef(ConstDef constDef) {
        Symbol symbol = semanticModel.getSymbol(constDef);
        IRType type = genDeclType(symbol, constDef);

        ConstInitVal initVal = findChild(constDef, ConstInitVal.class);

        Const initializer = constEvaluator.evalConstInitVal(initVal, type);

        GlobalVar global = new GlobalVar(symbol.getName(), type, initializer, true);

        module.addGlobalVar(global);

        bindingTable.bind(symbol, new IRBinding.VariableBinding(global, IRBinding.StorageKind.GLOBAL));
        constEvaluator.bind(symbol, initializer);
    }

    /**
     * Block -> '{' {BlockItem} '}'
     */
    private void genBlock(Block block) {
        for (Node child : block.getChildren()) {
            if (builder.getCurBlock().isTerminated()) {
                break;
            }
            if (child instanceof BlockItem item) {
                genBlockItem(item);
            }
        }
    }

    /**
     * BlockItem → Decl | Stmt
     */
    private void genBlockItem(BlockItem item) {
        Node child = item.getChildren().get(0);

        if (child instanceof Stmt stmt) {
            genStmt(stmt);
        }
        else if (child instanceof Decl decl) {
            genDecl(decl);
        }
    }

    /**
     * Stmt → [Exp] ';'
     */
    private void genStmt(Stmt stmt) {
        switch (stmt.getStmtType()) {
            case RETURN -> genRetStmt(stmt);
            case EXP -> genExpStmt(stmt);
            case ASSIGN -> genAssignStmt(stmt);
            case BLOCK -> genBlock(findChild(stmt, Block.class));
            case IF -> genIfStmt(stmt);
            case WHILE -> genWhileStmt(stmt);
            case BREAK -> genBreakStmt();
            case CONTINUE -> genContinueStmt();
            case SWITCH -> genSwitchStmt(stmt);
            default -> throw new UnsupportedOperationException(
                    "Statement not supported yet: " + stmt.getStmtType()
            );
        }
    }

    // Stmt 相关 //

    /**
     * 'switch' '(' Exp ')' '{' { CaseStmt } '}'
     * CaseStmt → 'case' Number ':' { Stmt } | 'default' ':' { Stmt }
     */
    private void genSwitchStmt(Stmt stmt) {
        Exp exp = findChild(stmt, Exp.class);
        Value selector = genExp(exp);

        List<CaseStmt> cases = new ArrayList<>();

        for (Node child : stmt.getChildren()) {
            if (child instanceof CaseStmt clause) {
                cases.add(clause);
            }
        }

        List<BasicBlock> caseBlocks = new ArrayList<>();

        for (int i = 0; i < cases.size(); i++) {
            caseBlocks.add(newBlock("switch.case"));
        }

        BasicBlock endBlock = newBlock("switch.end");

        List<Integer> caseIndices = new ArrayList<>();
        int defaultIndex = -1;

        for (int i = 0; i < cases.size(); i++) {
            Number number = findChild(cases.get(i), Number.class);

            if (number == null) { // default
                defaultIndex = i;
            } else {
                caseIndices.add(i);
            }
        }

        BasicBlock fallback = defaultIndex >= 0
                ? caseBlocks.get(defaultIndex)
                : endBlock;

        // 依次比较各个 case 标签
        for (int j = 0; j < caseIndices.size(); j++) {
            int caseIndex = caseIndices.get(j);

            Number number = findChild(cases.get(caseIndex), Number.class);

            Value caseValue = genNumber(number);

            BasicBlock nextTest = j + 1 < caseIndices.size()
                    ? newBlock("switch.test")
                    : fallback;

            Value equal = builder.buildICmp(ICmpPredicate.EQ, selector, caseValue);

            builder.buildBr(equal, caseBlocks.get(caseIndex), nextTest);

            if (j + 1 < caseIndices.size()) {
                builder.setInsertPoint(nextTest);
            }
        }

        // 没有 case，直接进入 default 或 switch.end
        if (caseIndices.isEmpty()) {
            builder.buildBr(fallback);
        }

        ControlContext context = new ControlContext(endBlock, null);

        // 无 default 时，匹配失败一定可以到达 endBlock
        boolean exitReachable = defaultIndex < 0;

        controlStack.push(context);

        try {
            // 按顺序生成 case
            for (int i = 0; i < cases.size(); i++) {
                builder.setInsertPoint(caseBlocks.get(i));

                CaseStmt clause = cases.get(i);

                for (Node child : clause.getChildren()) {
                    if (builder.getCurBlock().isTerminated()) {
                        break;
                    }
                    if (child instanceof Stmt s) {
                        genStmt(s);
                    }
                }

                // 没有 break/return/continue，则下一 case
                if (!builder.getCurBlock().isTerminated()) {
                    BasicBlock next = i + 1 < cases.size()
                            ? caseBlocks.get(i + 1)
                            : endBlock;

                    builder.buildBr(next);

                    if (next == endBlock) {
                        exitReachable = true;
                    }
                }
            }
        } finally {
            controlStack.pop();
        }
        // 要么某个 case 不满足，下一个是出口
        // 要么某个 case 用了 break，必定跳转出口
        exitReachable |= context.breakUsed;

        builder.setInsertPoint(endBlock);
        // 不能跳转出口
        if (!exitReachable) {
            builder.buildUnreachable();
        }
    }

    /**
     * 'if' '(' Cond ')' Stmt [ 'else' Stmt ]
     */
    private void genIfStmt(Stmt stmt) {
        Cond cond = findChild(stmt, Cond.class);
        List<Stmt> branches = new ArrayList<>();

        for (Node child : stmt.getChildren()) {
            if (child instanceof Stmt s) {
                branches.add(s);
            }
        }

        BasicBlock thenBlock = newBlock("if.then");

        if (branches.size() == 1) {
            // 无 else
            BasicBlock endBlock = newBlock("if.end");
            genCond(cond, thenBlock, endBlock);

            builder.setInsertPoint(thenBlock);
            genStmt(branches.get(0));

            if (!builder.getCurBlock().isTerminated()) {
                builder.buildBr(endBlock);
            }
            builder.setInsertPoint(endBlock);
            return;
        }

        // 有 else
        BasicBlock elseBlock = newBlock("if.else");
        genCond(cond, thenBlock, elseBlock);

        builder.setInsertPoint(thenBlock);
        genStmt(branches.get(0));

        BasicBlock thenExit = builder.getCurBlock();
        boolean thenOpen = !thenExit.isTerminated(); // 如果 then 有 return，则不 open

        builder.setInsertPoint(elseBlock);
        genStmt(branches.get(1));

        BasicBlock elseExit = builder.getCurBlock();
        boolean elseOpen = !elseExit.isTerminated(); // 同上

        // then 和 else 都 return，则此处必定早就 return
        if (!thenOpen && !elseOpen) {
            return;
        }

        BasicBlock endBlock = newBlock("if.end");

        if (thenOpen) {
            builder.setInsertPoint(thenExit);
            builder.buildBr(endBlock);
        }
        if (elseOpen) {
            builder.setInsertPoint(elseExit);
            builder.buildBr(endBlock);
        }
        builder.setInsertPoint(endBlock);
    }

    /**
     * 'while' '(' Cond ')' Stmt
     */
    private void genWhileStmt(Stmt stmt) {
        Cond cond = findChild(stmt, Cond.class);
        Stmt body = findChild(stmt, Stmt.class);

        BasicBlock condBlock = newBlock("while.cond");
        BasicBlock bodyBlock = newBlock("while.body");
        BasicBlock endBlock = newBlock("while.end");

        builder.buildBr(condBlock);

        builder.setInsertPoint(condBlock);
        genCond(cond, bodyBlock, endBlock);

        builder.setInsertPoint(bodyBlock);

        ControlContext context = new ControlContext(endBlock, condBlock);
        controlStack.push(context);

        try {
            genStmt(body);
        } finally {
            controlStack.pop();
        }

        if (!builder.getCurBlock().isTerminated()) {
            builder.buildBr(condBlock);
        }

        builder.setInsertPoint(endBlock);
    }

    private void genBreakStmt() {
        ControlContext context = controlStack.peek();

        if (context == null) {
            throw new IllegalStateException(
                    "break outside while or switch"
            );
        }

        builder.buildBr(context.breakTarget);
        context.breakUsed = true;
    }

    private void genContinueStmt() {
        for (ControlContext context : controlStack) {
            // 沿栈向外寻找最近的 while
            if (context.continueTarget != null) {
                builder.buildBr(context.continueTarget);
                return;
            }
        }

        throw new IllegalStateException(
                "continue outside while"
        );
    }

    /**
     * LVal '=' Exp ';'
     */
    private void genAssignStmt(Stmt stmt) {
        List<Node> children = stmt.getChildren();
        LVal lval = (LVal) children.get(0);
        Exp exp = (Exp) children.get(2);
        Value ptr = genLValAddr(lval);
        Value value = genExp(exp);
        builder.buildStore(value, ptr);
    }

    private void genExpStmt(Stmt stmt) {
        for (Node child : stmt.getChildren()) {
            if (child instanceof Exp exp) {
                genExp(exp);
            }
        }
    }

    private void genRetStmt(Stmt stmt) {
        for (Node child : stmt.getChildren()) {
            if (child instanceof Exp exp) {
                Value val = genExp(exp);
                builder.buildRet(val);
                return;
            }
        }
        // 没有返回值
        builder.buildRet();
    }

    /**
     * Exp → AddExp
     */
    private Value genExp(Exp exp) {
        return genAddExp((AddExp) exp.getChildren().get(0));
    }

    /**
     * AddExp → MulExp | AddExp ('+' | '−') MulExp
     */
    private Value genAddExp(AddExp exp) {
        List<Node> children = exp.getChildren();

        if (children.size() == 1) {
            return genMulExp((MulExp) children.get(0));
        }
        Value left = genAddExp((AddExp) children.get(0));
        Token op = ((TokenNode) children.get(1)).getToken();
        Value right = genMulExp((MulExp) children.get(2));

        BinaryOp binaryOp = op.getType() == TokenType.PLUS ? BinaryOp.ADD : BinaryOp.SUB;

        return builder.buildBinary(binaryOp, left, right);
    }

    /**
     * MulExp → UnaryExp | MulExp ('*' | '/' | '%') UnaryExp
     */
    private Value genMulExp(MulExp exp) {
        List<Node> children = exp.getChildren();

        if (children.size() == 1) {
            return genUnaryExp((UnaryExp) children.get(0));
        }

        Value left = genMulExp((MulExp) children.get(0));
        Token op = ((TokenNode) children.get(1)).getToken();
        Value right = genUnaryExp((UnaryExp) children.get(2));

        boolean isChar = left.getType().equals(IRTypes.I8); // char 无符号，int 有符号
        BinaryOp binaryOp = switch (op.getType()) {
            case MULT -> BinaryOp.MUL;
            case DIV -> isChar ? BinaryOp.UDIV : BinaryOp.SDIV;
            case MOD -> isChar ? BinaryOp.UREM : BinaryOp.SREM;
            default -> throw new UnsupportedOperationException();
        };
        return builder.buildBinary(binaryOp, left, right);
    }

    /**
     * UnaryExp → PrimaryExp | Ident '(' [FuncRParams] ')' | UnaryOp UnaryExp | '(' BType ')' UnaryExp
     */
    private Value genUnaryExp(UnaryExp exp) {
        List<Node> children = exp.getChildren();
        Node first = children.get(0);
        // PrimaryExp
        if (first instanceof PrimaryExp primary) {
            return genPrimaryExp(primary);
        }

        // Ident '(' [FuncRParams] ')'
        if (first instanceof TokenNode tokenNode
                && tokenNode.getToken().getType() == TokenType.IDENFR) {
            return genCall(exp);
        }

        // UnaryOp UnaryExp
        if (first instanceof UnaryOp unaryOp) {
            Value operand = genUnaryExp((UnaryExp) children.get(1));
            return genUnaryOp(unaryOp, operand);
        }

        // '(' BType ')' UnaryExp
        if (first instanceof TokenNode tokenNode && tokenNode.getToken().getType() == TokenType.LPARENT) {
            BType type = (BType) children.get(1);
            Value operand = genUnaryExp((UnaryExp) children.get(3));
            return genCast(type, operand);
        }

        // TODO: func call
        throw new UnsupportedOperationException(
                "Function call not supported yet"
        );
    }

    /**
     * UnaryOp → '+' | '−' | '!'
     */
    private Value genUnaryOp(UnaryOp op, Value operand) {
        Token token = ((TokenNode) op.getChildren().get(0)).getToken();
        ConstInt ZERO = new ConstInt((IntegerType) operand.getType(), 0);

        return switch (token.getType()) {
            case PLUS -> operand;
            case MINU -> builder.buildBinary(BinaryOp.SUB, ZERO, operand);
            case NOT -> {
                // !x 等价于 x == 0
                Value res = builder.buildICmp(ICmpPredicate.EQ, operand, ZERO);
                yield builder.buildCast(CastOp.ZEXT, res, IRTypes.I32);
            }
            default -> throw new IllegalStateException();
        };
    }

    private Value genCall(UnaryExp unaryExp) {
        Symbol symbol = semanticModel.getSymbol(unaryExp);
        Function callee = resolveCallee(symbol);

        List<Value> rArgs = new ArrayList<>();

        FuncRParams params = findChild(unaryExp, FuncRParams.class);

        if (params != null) {
            for (Node child : params.getChildren()) {
                if (child instanceof Exp exp) {
                    rArgs.add(genExp(exp));
                }
            }
        }

        return builder.buildCall(callee, rArgs);
    }

    private Value genCast(BType type, Value operand) {
        Token token = ((TokenNode) type.getChildren().get(0)).getToken();

        IntegerType targType = token.getType() == TokenType.INTTK ? IRTypes.I32 : IRTypes.I8;
        if (operand.getType().equals(targType)) {
            return operand;
        }
        CastOp op = targType.equals(IRTypes.I32) ? CastOp.ZEXT : CastOp.TRUNC;
        return builder.buildCast(op, operand, targType);
    }

    /**
     * PrimaryExp → '(' Exp ')' | LVal | Number
     */
    private Value genPrimaryExp(PrimaryExp exp) {
        List<Node> children = exp.getChildren();
        Node first = children.get(0);

        if (first instanceof Number number) {
            return genNumber(number);
        }
        else if (first instanceof LVal lval) {
            return genLVal(lval);
        }
        else if (children.size() == 3) {
            return genExp((Exp) children.get(1));
        }

        throw new UnsupportedOperationException();
    }

    /**
     * Number → IntConst | CharConst
     */
    private Value genNumber(Number number) {
        Token token = ((TokenNode) number.getChildren().get(0)).getToken();

        if (token.getType() == TokenType.INTCON) {
            return new ConstInt(IRTypes.I32, Long.parseLong(token.getContent()));
        }

        return new ConstInt(IRTypes.I8, decodeChar(token.getContent()));
    }

    /**
     * Decl → ConstDecl | VarDecl
     */
    private void genDecl(Decl decl) {
        Node child = decl.getChildren().get(0);
        if (child instanceof VarDecl varDecl) {
            genVarDecl(varDecl);
        }
        else if (child instanceof ConstDecl constDecl) {
            genConstDecl(constDecl);
        }
    }

    /**
     * VarDecl → [ 'static' ] BType VarDef { ',' VarDef } ';'
     */
    private void genVarDecl(VarDecl varDecl) {
        for (Node child : varDecl.getChildren()) {
            if (child instanceof VarDef varDef) { // 类型已保存在 Symbol 中
                genVarDef(varDef);
            }
        }
    }


    /**
     * VarDef → Ident [ '[' ConstExp ']' ] | Ident [ '[' ConstExp ']' ] '=' InitVal
     */
    private void genVarDef(VarDef varDef) {
        Symbol symbol = semanticModel.getSymbol(varDef);

        if (symbol.isStatic()) {
            genStaticVarDef(varDef, symbol);
            return;
        }

        IRType type = genDeclType(symbol, varDef);

        Value ptr = builder.buildAlloca(type);

        bindingTable.bind(
                symbol,
                new IRBinding.VariableBinding(
                        ptr,
                        IRBinding.StorageKind.LOCAL
                )
        );

        InitVal initVal = findChild(varDef, InitVal.class);

        if (initVal == null) {
            return;
        }

        if (type instanceof ArrayType arrayType) {
            genLocalArrayInit(ptr, arrayType, initVal);
            return;
        }

        Exp exp = (Exp) initVal.getChildren().get(0);
        Value value = genExp(exp);

        builder.buildStore(value, ptr);
    }

    private void genLocalArrayInit(Value ptr, ArrayType type, InitVal initVal) {
        long index = 0;

        for (Node child : initVal.getChildren()) {
            if (child instanceof Exp exp) {
                Value value = genExp(exp);

                Value elementPtr = genArrayElementAddr(ptr, new ConstInt(IRTypes.I32, index));
                builder.buildStore(value, elementPtr);
                index++;
            }
            else if (child instanceof TokenNode tokenNode && tokenNode.getToken().getType() == TokenType.STRCON) {
                Const initializer = constEvaluator.evalInitVal(initVal, type);
                storeConstArray(ptr, initializer);
                return;
            }
        }

        // 显式初始化数组的剩余元素置 0
        IntegerType elementType = (IntegerType) type.getElemType();

        while (index < type.getLen()) {
            Value elementPtr = genArrayElementAddr(ptr, new ConstInt(IRTypes.I32, index));

            builder.buildStore(new ConstInt(elementType, 0), elementPtr);

            index++;
        }
    }

    private Value genLValAddr(LVal lval) {
        Symbol symbol = semanticModel.getSymbol(lval);
        Value ptr = bindingTable.getVariable(symbol).pointer();

        Exp indexExp = findChild(lval, Exp.class);

        // 普通变量，或者数组整体
        if (indexExp == null) {
            return ptr;
        }

        Value index = genExp(indexExp);

        IRType pointeeType = ((PointerType) ptr.getType()).getPointeeType();

        // 数组下标
        if (pointeeType instanceof ArrayType) {
            return genArrayElementAddr(ptr, index);
        }

        // 数组作为函数形参，指针指向第一个元素
        return builder.buildGEP(ptr, List.of(index));
    }

    private Value genLVal(LVal lval) {
        Symbol symbol = semanticModel.getSymbol(lval);
        Value ptr = genLValAddr(lval);

        boolean isArray = switch (symbol.getValType()) {
            case INT_ARRAY, CHAR_ARRAY -> true;
            default -> false;
        };

        Exp indexExp = findChild(lval, Exp.class);

        // 数组整体
        if (isArray && indexExp == null) {
            IRType pointeeType = ((PointerType) ptr.getType()).getPointeeType();

            // 实际数组
            if (pointeeType instanceof ArrayType) {
                return genArrayElementAddr(ptr, new ConstInt(IRTypes.I32, 0));
            }

            // 数组形参
            return ptr;
        }

        // 标量或数组元素
        return builder.buildLoad(ptr);
    }
    /**
     * ConstDecl → 'const' BType ConstDef { ',' ConstDef } ';'
     */
    private void genConstDecl(ConstDecl constDecl) {
        for (Node child : constDecl.getChildren()) {
            if (child instanceof ConstDef constDef) {
                genConstDef(constDef);
            }
        }
    }

    /**
     * ConstDef → Ident [ '[' ConstExp ']' ] '=' ConstInitVal
     */
    private void genConstDef(ConstDef constDef) {
        Symbol symbol = semanticModel.getSymbol(constDef);
        IRType type = genDeclType(symbol, constDef);

        ConstInitVal initVal = findChild(constDef, ConstInitVal.class);

        Const initializer = constEvaluator.evalConstInitVal(initVal, type);

        Value ptr = builder.buildAlloca(type);

        bindingTable.bind(symbol, new IRBinding.VariableBinding(ptr, IRBinding.StorageKind.LOCAL));

        if (type instanceof ArrayType) {
            storeConstArray(ptr, initializer);
        }
        else {
            builder.buildStore(initializer, ptr);
        }
        constEvaluator.bind(symbol, initializer);
    }

    private void genStaticVarDef(VarDef varDef, Symbol symbol) {
        IRType type = genDeclType(symbol, varDef);

        InitVal initVal = findChild(varDef, InitVal.class);

        Const initializer;

        if (initVal == null) {
            initializer = new ConstZero(type);
        }
        else {
            initializer = constEvaluator.evalInitVal(initVal, type);
        }

        String name = ".static." + staticCounter + "." + symbol.getName();
        staticCounter++;

        // static 变量在全局作用域
        GlobalVar global = new GlobalVar(name, type, initializer, false);
        module.addGlobalVar(global);

        bindingTable.bind(symbol, new IRBinding.VariableBinding(global, IRBinding.StorageKind.STATIC_LOCAL));
    }

    /**
     * FuncDef → FuncType Ident '(' [FuncFParams] ')' Block
     */
    private void genFuncDef(FuncDef funcDef) {
        Symbol symbol = semanticModel.getSymbol(funcDef);
        Function function = bindingTable.getFunction(symbol).function();

        FuncFParams params = findChild(funcDef, FuncFParams.class);
        Block block = findChild(funcDef, Block.class);

        genFunctionBody(function, params, block);
    }

    private void genFunctionBody(Function func, FuncFParams params, Block body) {
        builder.setCurFunc(func);
        BasicBlock entry = builder.createBlock("entry");
        builder.setInsertPoint(entry);

        if (params != null) {
            int index = 0;
            for (Node child : params.getChildren()) {
                if (child instanceof FuncFParam param) {
                    bindParameter(param, func.getArgs().get(index));
                    index++;
                }
            }
        }
        genBlock(body);

        if (!builder.getCurBlock().isTerminated()) {
            if (func.getFuncType().getRetType().equals(IRTypes.VOID)) {
                builder.buildRet();
            }
            else {
                throw new IllegalStateException(
                        "Non-void function has no return: " + func.getName()
                );
            }
        }
    }

    /**
     * Cond → LOrExp
     */
    private void genCond(Cond cond, BasicBlock t, BasicBlock f) {
        LOrExp exp = (LOrExp) cond.getChildren().get(0);
        genLOrBranch(exp, t, f);
    }

    /**
     * LOrExp → LAndExp | LOrExp '||' LAndExp
     */
    private void genLOrBranch(LOrExp exp, BasicBlock t, BasicBlock f) {
        List<Node> children = exp.getChildren();
        if (children.size() == 1) {
            genLAndBranch((LAndExp) children.get(0), t, f);
            return;
        }

        BasicBlock rhs = newBlock("lor.rhs");
        // 短路求值：左侧为真直接成功
        genLOrBranch((LOrExp) children.get(0), t, rhs);
        builder.setInsertPoint(rhs);

        genLAndBranch((LAndExp) children.get(2), t, f);
    }

    /**
     * LAndExp → EqExp | LAndExp '&&' EqExp
     */
    private void genLAndBranch(LAndExp exp, BasicBlock t, BasicBlock f) {
        List<Node> children = exp.getChildren();
        if (children.size() == 1) {
            genEqBranch((EqExp) children.get(0), t, f);
            return;
        }

        BasicBlock rhs = newBlock("land.rhs");

        // 短路求值：左侧为假直接失败
        genLAndBranch((LAndExp) children.get(0), rhs, f);
        builder.setInsertPoint(rhs);

        genEqBranch((EqExp) children.get(2), t, f);
    }

    /**
     * EqExp → RelExp | EqExp ('==' | '!=') RelExp
     */
    private void genEqBranch(EqExp exp, BasicBlock t, BasicBlock f) {
        Value value = genEqExp(exp);
        builder.buildBr(toI1(value), t, f);
    }

    /**
     * EqExp → RelExp | EqExp ('==' | '!=') RelExp
     */
    private Value genEqExp(EqExp exp) {
        List<Node> children = exp.getChildren();
        if (children.size() == 1) {
            return genRelExp((RelExp) children.get(0));
        }

        Value left = genEqExp((EqExp) children.get(0));
        Value right = genRelExp((RelExp) children.get(2));
        Token op = ((TokenNode) children.get(1)).getToken();

        ICmpPredicate predicate = switch (op.getType()) {
            case EQL -> ICmpPredicate.EQ;
            case NEQ  -> ICmpPredicate.NE;
            default -> throw new IllegalStateException();
        };

        Value res = builder.buildICmp(predicate, left, right);

        return builder.buildCast(CastOp.ZEXT, res, IRTypes.I32);
    }

    /**
     * RelExp → AddExp | RelExp ('<' | '>' | '<=' | '>=') AddExp
     */
    private Value genRelExp(RelExp exp) {
        List<Node> children = exp.getChildren();

        if (children.size() == 1) {
            return genAddExp((AddExp) children.get(0));
        }

        Value left = genRelExp((RelExp) children.get(0));
        Value right = genAddExp((AddExp) children.get(2));
        Token op = ((TokenNode) children.get(1)).getToken();

        boolean unsigned = left.getType().equals(IRTypes.I8);

        ICmpPredicate predicate = switch (op.getType()) {
            case LSS -> unsigned ? ICmpPredicate.ULT : ICmpPredicate.SLT;
            case GRE -> unsigned ? ICmpPredicate.UGT : ICmpPredicate.SGT;
            case LEQ -> unsigned ? ICmpPredicate.ULE : ICmpPredicate.SLE;
            case GEQ -> unsigned ? ICmpPredicate.UGE : ICmpPredicate.SGE;
            default -> throw new IllegalStateException();
        };

        Value res = builder.buildICmp(predicate, left, right);

        return builder.buildCast(CastOp.ZEXT, res, IRTypes.I32);
    }

    // HELPER //
    private int decodeChar(String content) {
        if (content.charAt(1) != '\\') {
            return content.charAt(1);
        }

        return switch (content.charAt(2)) {
            case 'n' -> '\n';
            case 't' -> '\t';
            case 'r' -> '\r';
            case '0' -> '\0';
            case '\\' -> '\\';
            case '\'' -> '\'';
            default -> throw new IllegalStateException();
        };
    }

    /**
     * @param symbol 符号表记录
     * @param def AST Def 节点
     * @return IR 类型
     */
    private IRType genDeclType(Symbol symbol, Node def) {
        boolean array = switch (symbol.getValType()) {
            case INT_ARRAY, CHAR_ARRAY -> true;
            case INT, CHAR -> false;
            default -> throw new UnsupportedOperationException(
                    "Invalid declaration type"
            );
        };

        IntegerType elementType = switch (symbol.getValType()) {
            case INT, INT_ARRAY -> IRTypes.I32;
            case CHAR, CHAR_ARRAY -> IRTypes.I8;
            default -> throw new UnsupportedOperationException(
                    "Invalid declaration type"
            );
        };

        if (!array) {
            return elementType;
        }

        ConstExp lenExp = findChild(def, ConstExp.class);
        long len = constEvaluator.evalConstExp(lenExp).getValue();

        return new ArrayType(len, elementType);
    }

    /**
     * 从 node 的直接子节点中找 T 类型节点
     */
    private <T extends Node> T findChild(Node node, Class<T> type) {
        for (Node child : node.getChildren()) {
            if (type.isInstance(child)) {
                return type.cast(child);
            }
        }

        return null;
    }

    private void storeConstArray(Value ptr, Const initializer) {
        if (initializer instanceof ConstArray array) {
            List<Const> elements = array.getElements();

            for (int i = 0; i < elements.size(); i++) {
                Value elementPtr = genArrayElementAddr(ptr, new ConstInt(IRTypes.I32, i));

                builder.buildStore(elements.get(i), elementPtr);
            }

            return;
        }

        if (initializer instanceof ConstString string) {
            byte[] bytes = string.getBytes();

            for (int i = 0; i < bytes.length; i++) {
                Value elementPtr = genArrayElementAddr(ptr, new ConstInt(IRTypes.I32, i));

                builder.buildStore(new ConstInt(IRTypes.I8, bytes[i] & 0xFF), elementPtr);
            }

            return;
        }

        throw new IllegalStateException(
                "Expected array constant"
        );
    }

    private Value genArrayElementAddr(Value arrayPtr, Value index) {
        return builder.buildGEP(arrayPtr, List.of(new ConstInt(IRTypes.I32, 0), index));
    }

    /**
     * FuncDef → FuncType Ident '(' [FuncFParams] ')' Block
     */
    private void declareFunc(FuncDef funcDef) {
        Symbol symbol = semanticModel.getSymbol(funcDef);
        IRType retType = toFunctionIRType(symbol.getValType());
        List<IRType> paramTypes = new ArrayList<>();

        for (ValueType type : symbol.getParameterType()) {
            paramTypes.add(toFunctionIRType(type));
        }

        Function function = new Function(symbol.getName(), new FunctionType(retType, paramTypes));
        module.addFunc(function);
        bindingTable.bind(symbol, new IRBinding.FunctionBinding(function));
    }

    /**
     * 函数类型 int char void 和它们的指针类型
     */
    private IRType toFunctionIRType(ValueType type) {
        return switch (type) {
            case INT -> IRTypes.I32;
            case CHAR -> IRTypes.I8;
            case VOID -> IRTypes.VOID;
            case INT_ARRAY -> new PointerType(IRTypes.I32);
            case CHAR_ARRAY -> new PointerType(IRTypes.I8);
            default -> throw new IllegalArgumentException(
                    "Invalid function type: " + type
            );
        };
    }

    private void bindParameter(FuncFParam param, Value arg) {
        Symbol symbol = semanticModel.getSymbol(param);

        boolean isArray = switch (symbol.getValType()) {
            case INT_ARRAY, CHAR_ARRAY -> true;
            case INT, CHAR -> false;
            default -> throw new IllegalArgumentException(
                    "Invalid parameter type"
            );
        };

        if (isArray) {
            // 数组形参本身已经是首元素指针
            bindingTable.bind(symbol, new IRBinding.VariableBinding(arg, IRBinding.StorageKind.ARRAY_PARAMETER));
        }
        else {
            // 标量形参需要一个可写的局部存储空间
            Value ptr = builder.buildAlloca(arg.getType());
            builder.buildStore(arg, ptr);

            bindingTable.bind(symbol, new IRBinding.VariableBinding(ptr, IRBinding.StorageKind.SCALAR_PARAMETER));
        }
    }

    /**
     * 从函数调用中解析被调用函数
     */
    private Function resolveCallee(Symbol symbol) {
        IRBinding binding = bindingTable.get(symbol);

        if (binding instanceof IRBinding.FunctionBinding function) {
            return function.function();
        }

        // 内建函数
        return switch (symbol.getName()) {
            case "get_int" -> runtime.getGetInt();
            case "get_char" -> runtime.getGetChar();
            case "get_string" -> runtime.getGetStr();
            case "put_int" -> runtime.getPutInt();
            case "put_char" -> runtime.getPutChar();
            case "put_string" -> runtime.getPutStr();

            default -> throw new IllegalStateException(
                    "Unbound function: " + symbol.getName()
            );
        };
    }

    private BasicBlock newBlock(String prefix) {
        return builder.createBlock(prefix + "." + blockCounter++);
    }

    /**
     * 将 value 转为 I1
     */
    private Value toI1(Value value) {
        if (value.getType().equals(IRTypes.I1)) {
            return value;
        }

        IntegerType type = (IntegerType) value.getType();

        return builder.buildICmp(ICmpPredicate.NE, value, new ConstInt(type, 0));
    }
}
