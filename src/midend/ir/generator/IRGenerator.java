package midend.ir.generator;

import frontend.ast.CompUnit;
import frontend.ast.Node;
import frontend.ast.block.Block;
import frontend.ast.block.BlockItem;
import frontend.ast.decl.Decl;
import frontend.ast.exp.Exp;
import frontend.ast.exp.Number;
import frontend.ast.func.MainFuncDef;
import frontend.ast.stmt.Stmt;
import frontend.ast.token.TokenNode;
import frontend.lexer.Token;
import frontend.lexer.TokenType;
import midend.ir.builder.IRBuilder;
import midend.ir.function.Function;
import midend.ir.module.IRModule;
import midend.ir.runtime.RuntimeLib;
import midend.ir.type.FunctionType;
import midend.ir.type.IRTypes;
import midend.ir.value.ConstInt;
import midend.ir.value.Value;

import java.util.List;

public class IRGenerator {
    private IRModule module = new IRModule();
    private IRBuilder builder = new IRBuilder();
    private RuntimeLib runtime = new RuntimeLib(module);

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

    private void genStmt(Stmt stmt) {
        if (stmt.getStmtType() == Stmt.StmtType.RETURN) {
            genReturn(stmt);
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

    private Value genExp(Node node) {
        if (node instanceof Number number) {
            Token token = ((TokenNode) number.getChildren().get(0)).getToken();

            if (token.getType() == TokenType.INTCON) {
                return new ConstInt(IRTypes.I32, Long.parseLong(token.getContent()));
            }
        }

        if (node.getChildren().size() == 1) {
            return genExp(node.getChildren().get(0));
        }

        throw new UnsupportedOperationException(
                "Expression not supported yet: "
                        + node.getClass().getSimpleName()
        );
    }

    private void genDecl(Decl decl) {

    }
}
