package midend.generator;

import frontend.ast.Node;
import frontend.ast.block.Block;
import frontend.ast.block.BlockItem;
import frontend.ast.decl.Decl;
import frontend.ast.decl.VarDef;
import frontend.ast.exp.Cond;
import frontend.ast.exp.Exp;
import frontend.ast.exp.LVal;
import frontend.ast.exp.Number;
import frontend.ast.stmt.CaseStmt;
import frontend.ast.stmt.Stmt;
import frontend.semantic.SemanticModel;
import midend.builder.IRBuilder;
import midend.generator.binding.IRBindingTable;
import midend.ir.BasicBlock;
import midend.ir.IRModule;
import midend.ir.instruction.ICmpPredicate;
import midend.ir.value.Value;
import midend.runtime.RuntimeLib;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import static midend.generator.ASTUtils.findChild;

public class StmtGenerator {
    private IRGenContext context;
    private PrintGenerator print;
    private ExprGenerator expr;
    private DeclGenerator decl;
    private IRBuilder builder;
    private ControlFlowBuilder flow;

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

    public StmtGenerator(IRGenContext context, ExprGenerator expr, DeclGenerator decl, PrintGenerator print) {
        this.context = context;
        this.print = print;
        this.expr = expr;
        this.decl = decl;
        this.builder = context.getBuilder();
        this.flow = context.getFlow();
    }

    /**
     * Block -> '{' {BlockItem} '}'
     */
    public void genBlock(Block block) {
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
        } else if (child instanceof Decl _decl) {
            decl.genDecl(_decl);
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
            case IF -> {
                if (findChild(stmt, VarDef.class) != null) {
                    genIfDeclStmt(stmt);
                } else {
                    genIfStmt(stmt);
                }
            }
            case WHILE -> genWhileStmt(stmt);
            case BREAK -> genBreakStmt();
            case CONTINUE -> genContinueStmt();
            case SWITCH -> genSwitchStmt(stmt);
            case PRINTF -> print.genPrintf(stmt);
            default -> throw new UnsupportedOperationException(
                    "Statement not supported yet: " + stmt.getStmtType());
        }
    }

    // Stmt 相关 //

    /**
     * 'switch' '(' Exp ')' '{' { CaseStmt } '}'
     * CaseStmt → 'case' Number ':' { Stmt } | 'default' ':' { Stmt }
     */
    private void genSwitchStmt(Stmt stmt) {
        Exp exp = findChild(stmt, Exp.class);
        Value selector = expr.genExp(exp);

        List<CaseStmt> cases = new ArrayList<>();

        for (Node child : stmt.getChildren()) {
            if (child instanceof CaseStmt clause) {
                cases.add(clause);
            }
        }

        List<BasicBlock> caseBlocks = new ArrayList<>();

        for (int i = 0; i < cases.size(); i++) {
            caseBlocks.add(context.newBlock("switch.case"));
        }

        BasicBlock endBlock = context.newBlock("switch.end");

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

            Value caseValue = expr.genNumber(number);

            BasicBlock nextTest = j + 1 < caseIndices.size()
                    ? context.newBlock("switch.test")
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

        ControlContext ctrlContext = new ControlContext(endBlock, null);

        // 无 default 时，匹配失败一定可以到达 endBlock
        boolean exitReachable = defaultIndex < 0;

        controlStack.push(ctrlContext);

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
        exitReachable |= ctrlContext.breakUsed;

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

        BasicBlock thenBlock = context.newBlock("if.then");

        if (branches.size() == 1) {
            // 无 else
            BasicBlock endBlock = context.newBlock("if.end");
            expr.genCond(cond, thenBlock, endBlock);

            builder.setInsertPoint(thenBlock);
            genStmt(branches.get(0));

            if (!builder.getCurBlock().isTerminated()) {
                builder.buildBr(endBlock);
            }
            builder.setInsertPoint(endBlock);
            return;
        }

        // 有 else
        BasicBlock elseBlock = context.newBlock("if.else");
        expr.genCond(cond, thenBlock, elseBlock);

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

        BasicBlock endBlock = context.newBlock("if.end");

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
     * 'if' '(' BType VarDef ')' Stmt [ 'else' Stmt ]
     */
    private void genIfDeclStmt(Stmt stmt) {
        VarDef varDef = findChild(stmt, VarDef.class);
        Value ptr = decl.genVarDef(varDef);
        List<Node> children = stmt.getChildren();
        Stmt stmt1 = (Stmt) children.get(5);
        Stmt stmt2;
        if (children.size() == 8) {
            stmt2 = (Stmt) children.get(7);
        }
        else {
            stmt2 = null;
        }
        context.getFlow().ifThenElse(
                "if",
                (t, f) -> {
                    Value cond = builder.buildLoad(ptr);
                    builder.buildBr(context.getScalarOps().toBool(cond), t, f);
                }, 
                () -> {
                    genStmt(stmt1);
                }, 
                stmt2 == null ? null : () -> genStmt(stmt2)
            );
    }

    /**
     * 'while' '(' Cond ')' Stmt
     */
    private void genWhileStmt(Stmt stmt) {
        Cond cond = findChild(stmt, Cond.class);
        Stmt body = findChild(stmt, Stmt.class);

        BasicBlock condBlock = context.newBlock("while.cond");
        BasicBlock bodyBlock = context.newBlock("while.body");
        BasicBlock endBlock = context.newBlock("while.end");

        builder.buildBr(condBlock);

        builder.setInsertPoint(condBlock);
        expr.genCond(cond, bodyBlock, endBlock);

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

    /**
     * 只要是通过 loop 生成的、包含 SysY 语句的循环体，就优先使用
     */
    private void genLoopBody(Stmt body, ControlFlowBuilder.LoopTargets targets) {
        ControlContext ctrl = new ControlContext(targets.breakTarget(), targets.continueTarget());
        controlStack.push(ctrl);

        try {
            genStmt(body);
        } finally {
            controlStack.pop();
        }
    }

    private void genBreakStmt() {
        ControlContext context = controlStack.peek();

        if (context == null) {
            throw new IllegalStateException(
                    "break outside while or switch");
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
                "continue outside while");
    }

    /**
     * LVal '=' Exp ';'
     */
    private void genAssignStmt(Stmt stmt) {
        List<Node> children = stmt.getChildren();
        LVal lval = (LVal) children.get(0);
        Exp exp = (Exp) children.get(2);

        expr.genAssign(lval, exp);
    }

    private void genExpStmt(Stmt stmt) {
        for (Node child : stmt.getChildren()) {
            if (child instanceof Exp exp) {
                expr.genExp(exp);
            }
        }
    }

    private void genRetStmt(Stmt stmt) {
        for (Node child : stmt.getChildren()) {
            if (child instanceof Exp exp) {
                Value val = expr.genExp(exp);
                builder.buildRet(val);
                return;
            }
        }
        // 没有返回值
        builder.buildRet();
    }
}
