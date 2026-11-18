package midend.ir.generator;

import frontend.ast.CompUnit;
import frontend.ast.Node;
import frontend.ast.decl.Decl;
import frontend.ast.func.FuncDef;
import frontend.ast.func.MainFuncDef;
import frontend.semantic.SemanticModel;
import midend.ir.module.IRModule;

public final class IRGenerator {

    private final IRGenContext context;
    private final DeclGenerator declGenerator;
    private final FuncGenerator funcGenerator;

    public IRGenerator(SemanticModel semanticModel) {
        this.context = new IRGenContext(semanticModel);

        ExprGenerator exprGenerator = new ExprGenerator(context);

        this.declGenerator = new DeclGenerator(context, exprGenerator);

        PrintGenerator printGenerator = new PrintGenerator(context, exprGenerator);

        StmtGenerator stmtGenerator = new StmtGenerator(context, exprGenerator, declGenerator, printGenerator);

        funcGenerator = new FuncGenerator(context, stmtGenerator);
    }

    public IRModule generateIR(CompUnit root) {
        // 第一遍：全局声明
        for (Node child : root.getChildren()) {
            if (child instanceof Decl decl) {
                declGenerator.genGlobalDecl(decl);
            }
        }

        // 第二遍：注册函数
        for (Node child : root.getChildren()) {
            if (child instanceof FuncDef func) {
                funcGenerator.declareFunc(func);
            }
        }

        // 第三遍：生成函数体
        for (Node child : root.getChildren()) {
            if (child instanceof FuncDef func) {
                funcGenerator.genFuncDef(func);
            }
            else if (child instanceof MainFuncDef main) {
                funcGenerator.genMain(main);
            }
        }

        return context.getModule();
    }
}