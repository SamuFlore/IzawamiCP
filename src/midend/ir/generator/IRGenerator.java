package midend.ir.generator;

import frontend.ast.CompUnit;
import frontend.ast.Node;
import frontend.ast.block.Block;
import frontend.ast.block.BlockItem;
import frontend.ast.decl.BType;
import frontend.ast.decl.ConstDecl;
import frontend.ast.decl.Decl;
import frontend.ast.decl.InitVal;
import frontend.ast.decl.VarDecl;
import frontend.ast.decl.VarDef;
import frontend.ast.exp.AddExp;
import frontend.ast.exp.Exp;
import frontend.ast.exp.LVal;
import frontend.ast.exp.MulExp;
import frontend.ast.exp.Number;
import frontend.ast.exp.PrimaryExp;
import frontend.ast.exp.UnaryExp;
import frontend.ast.exp.UnaryOp;
import frontend.ast.func.MainFuncDef;
import frontend.ast.stmt.Stmt;
import frontend.ast.token.TokenNode;
import frontend.lexer.Token;
import frontend.lexer.TokenType;
import frontend.semantic.SemanticModel;
import frontend.semantic.Symbol;
import midend.ir.binding.IRBinding;
import midend.ir.binding.IRBindingTable;
import midend.ir.builder.IRBuilder;
import midend.ir.function.Function;
import midend.ir.instruct.BinaryOp;
import midend.ir.instruct.CastOp;
import midend.ir.instruct.ICmpPredicate;
import midend.ir.module.IRModule;
import midend.ir.runtime.RuntimeLib;
import midend.ir.type.FunctionType;
import midend.ir.type.IRType;
import midend.ir.type.IRTypes;
import midend.ir.type.IntegerType;
import midend.ir.value.Const;
import midend.ir.value.ConstInt;
import midend.ir.value.Value;

import java.util.List;

public class IRGenerator {
    private SemanticModel semanticModel;
    private IRBindingTable bindingTable;
    private IRModule module;
    private IRBuilder builder;
    private RuntimeLib runtime;

    public IRGenerator(SemanticModel semanticModel) {
        this.semanticModel = semanticModel;
        this.bindingTable = new IRBindingTable();
        this.module = new IRModule();
        this.builder = new IRBuilder();
        this.runtime = new RuntimeLib(module);
    }

    /**
     * @param root AST 根
     * @return LLVM IRModule
     */
    public IRModule generateIR(CompUnit root) {
        for (Node child : root.getChildren()) {
            if (child instanceof MainFuncDef main) {
                genMain(main);
            }
        }
        return module;
    }

    /**
     * MainFuncDef -> int main() Block
     */
    private void genMain(MainFuncDef main) {
        Function func = new Function("main", new FunctionType(IRTypes.I32, List.of()));
        module.addFunc(func);
        builder.setCurFunc(func);
        builder.setInsertPoint(builder.createBlock("entry"));

        for (Node child : main.getChildren()) {
            if (child instanceof Block block) {
                genBlock(block);
            }
        }
    }

    /**
     * Block -> '{' {BlockItem} '}'
     */
    private void genBlock(Block block) {
        for (Node child : block.getChildren()) {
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
            case RETURN -> genReturn(stmt);
            case EXP -> genExpStmt(stmt);
            case ASSIGN -> genAssignStmt(stmt);
            default -> throw new UnsupportedOperationException(
                    "Statement not supported yet: " + stmt.getStmtType()
            );
        }
    }

    /**
     * LVal '=' Exp ';'
     */
    private void genAssignStmt(Stmt stmt) {
        List<Node> children = stmt.getChildren();
        LVal lval = (LVal) children.get(0);
        Exp exp = (Exp) children.get(1);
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

    private void genReturn(Stmt stmt) {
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

        if (first instanceof LVal lval) {
            return genLVal(lval);
        }

        if (children.size() == 3) {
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


    private void genVarDef(VarDef varDef) {
        Symbol symbol = semanticModel.getSymbol(varDef);
        if (symbol.isStatic()) {
            throw new UnsupportedOperationException(
                    "Static variable not supported yet"
            );
            // TODO: static var
        }
        IRType type = switch (symbol.getValType()) {
            case INT -> IRTypes.I32;
            case CHAR -> IRTypes.I8;
            default -> throw new UnsupportedOperationException("Variable type invalid");
        };

        Value ptr = builder.buildAlloca(type); // alloca
        IRBinding myBind = new IRBinding.VariableBinding(ptr, IRBinding.StorageKind.LOCAL);
        bindingTable.bind(symbol, myBind);

        for (Node child : varDef.getChildren()) {
            if (child instanceof InitVal initVal) {
                Exp exp = (Exp) initVal.getChildren().get(0);
                Value value = genExp(exp);
                builder.buildStore(value, ptr);
            }
        }
    }

    private Value genLValAddr(LVal lval) {
        if (lval.getChildren().size() != 1) {
            throw new UnsupportedOperationException(
                    "Array access not supported yet"
            );
        }

        Symbol symbol = semanticModel.getSymbol(lval);
        return bindingTable.getVariable(symbol).pointer();
    }

    private Value genLVal(LVal lVal) {
        Value ptr = genLValAddr(lVal);
        return builder.buildLoad(ptr);
    }

    private void genConstDecl(ConstDecl constDecl) {
        throw new UnsupportedOperationException(
                "ConstDecl not supported yet"
        );
        // TODO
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

}
