package midend.generator;

import midend.builder.IRBuilder;
import midend.ir.BasicBlock;
import midend.ir.type.IRType;
import midend.ir.value.Value;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * 封装基本块和跳转指令
 */
public class ControlFlowBuilder {
    private final IRGenContext context;
    private final IRBuilder builder;

    /**
     * 生成条件判断及其跳转
     */
    @FunctionalInterface
    public interface BranchCondition {
        void emit(BasicBlock trueBlock, BasicBlock falseBlock);
    }

    /**
     * 保存循环的 break、continue 目标
     */
    public record LoopTargets(BasicBlock breakTarget, BasicBlock continueTarget) {}

    /**
     * 保存一个分支的匹配条件及结果表达式
     */
    public record ValueCase(BranchCondition condition, Supplier<Value> value) {}

    public ControlFlowBuilder(IRGenContext context) {
        this.context = context;
        this.builder = context.getBuilder();
    }

    /**
     * 当前基本块未终结时生成跳转
     */
    public void jumpIfOpen(BasicBlock target) {
        if (!builder.getCurBlock().isTerminated()) {
            builder.buildBr(target);
        }
    }

    /**
     * 生成条件语句
     */
    public void ifThenElse(String prefix, BranchCondition condition,
                           Runnable thenBody, Runnable elseBody) {
        BasicBlock thenBlock = context.newBlock(prefix + ".then");

        if (elseBody == null) {
            BasicBlock endBlock = context.newBlock(prefix + ".end");
            condition.emit(thenBlock, endBlock);

            builder.setInsertPoint(thenBlock);
            thenBody.run();
            jumpIfOpen(endBlock);

            builder.setInsertPoint(endBlock);
            return;
        }

        BasicBlock elseBlock = context.newBlock(prefix + ".else");
        condition.emit(thenBlock, elseBlock);

        builder.setInsertPoint(thenBlock);
        thenBody.run();
        BasicBlock thenExit = builder.getCurBlock();

        builder.setInsertPoint(elseBlock);
        elseBody.run();
        BasicBlock elseExit = builder.getCurBlock();

        if (thenExit.isTerminated() && elseExit.isTerminated()) {
            return;
        }

        BasicBlock endBlock = context.newBlock(prefix + ".end");

        builder.setInsertPoint(thenExit);
        jumpIfOpen(endBlock);

        builder.setInsertPoint(elseExit);
        jumpIfOpen(endBlock);

        builder.setInsertPoint(endBlock);
    }

    /**
     * 生成二选一表达式
     */
    public Value choose(IRType type, BranchCondition condition,
                        Supplier<Value> thenValue, Supplier<Value> elseValue) {
        Value ptr = builder.buildAlloca(type);

        ifThenElse("choose", condition,
                () -> builder.buildStore(thenValue.get(), ptr),
                () -> builder.buildStore(elseValue.get(), ptr));

        return builder.buildLoad(ptr);
    }

    /**
     * 生成多选一表达式
     */
    public Value chooseCases(IRType type, List<ValueCase> cases, Supplier<Value> fallback) {
        Value ptr = builder.buildAlloca(type);
        BasicBlock endBlock = context.newBlock("choose.end");

        for (ValueCase arm : cases) {
            BasicBlock bodyBlock = context.newBlock("choose.case");
            BasicBlock nextBlock = context.newBlock("choose.next");

            arm.condition().emit(bodyBlock, nextBlock);

            builder.setInsertPoint(bodyBlock);
            builder.buildStore(arm.value().get(), ptr);
            builder.buildBr(endBlock);

            builder.setInsertPoint(nextBlock);
        }

        builder.buildStore(fallback.get(), ptr);
        builder.buildBr(endBlock);

        builder.setInsertPoint(endBlock);
        return builder.buildLoad(ptr);
    }

    /**
     * 生成前置条件循环
     */
    public void loop(String prefix, BranchCondition condition,
                     Consumer<LoopTargets> body, Runnable step) {
        BasicBlock condBlock = context.newBlock(prefix + ".cond");
        BasicBlock bodyBlock = context.newBlock(prefix + ".body");
        BasicBlock stepBlock = step == null ? condBlock : context.newBlock(prefix + ".step");
        BasicBlock endBlock = context.newBlock(prefix + ".end");

        builder.buildBr(condBlock);

        builder.setInsertPoint(condBlock);
        if (condition == null) {
            builder.buildBr(bodyBlock);
        } else {
            condition.emit(bodyBlock, endBlock);
        }

        builder.setInsertPoint(bodyBlock);
        body.accept(new LoopTargets(endBlock, stepBlock));
        jumpIfOpen(stepBlock);

        if (step != null) {
            builder.setInsertPoint(stepBlock);
            step.run();
            jumpIfOpen(condBlock);
        }

        builder.setInsertPoint(endBlock);
    }
}