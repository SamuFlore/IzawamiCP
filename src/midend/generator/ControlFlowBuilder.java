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
    public record LoopTargets(BasicBlock breakTarget, BasicBlock continueTarget) {
    }

    /**
     * 表示多选一表达式中的一个分支
     * 
     * @param condition (t, f) -> {Value cond = ...; builder.buildBr(cond, t, f);}
     * @param value     () -> {...; return value;} 生成该分支的返回值
     */
    public record ValueCase(BranchCondition condition, Supplier<Value> value) {
    }

    public ControlFlowBuilder(IRGenContext context) {
        this.context = context;
        this.builder = context.getBuilder();
    }

    /**
     * 如果当前基本块尚未终结，则生成无条件跳转
     * 已经存在 br 或 ret 等终结指令时，不进行任何操作
     * 
     * @param target 要跳转到的目标基本块
     */
    public void jumpIfOpen(BasicBlock target) {
        if (!builder.getCurBlock().isTerminated()) {
            builder.buildBr(target);
        }
    }

    /**
     * 生成 if-else 条件语句，不返回表达式值
     * 
     * @param prefix    分支的标签名前缀，随便取
     * @param condition (t, f) -> {Value cond = ...; builder.buildBr(cond, t, f);}
     * @param thenBody  () -> {} 翻译条件成立时执行的语句
     * @param elseBody  () -> {} 翻译条件不成立时执行的语句，没有 else 就填 null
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
     * 生成二选一表达式，返回被选中的表达式值
     * 
     * @param type      返回值的 LLVM 类型，例如 IRTypes.I32
     * @param condition (t, f) -> {Value cond = ...; builder.buildBr(cond, t, f);}
     * @param thenValue () -> {...; return value;} 生成条件成立时的值
     * @param elseValue () -> {...; return value;} 生成条件不成立时的值
     * @return 被选中的表达式值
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
     * 生成多选一表达式，按照顺序选择第一个条件成立的分支
     * 
     * @param type     返回值的 LLVM 类型，例如 IRTypes.I32
     * @param cases    多个 ValueCase 组成的列表，每个 ValueCase 包含条件和返回值
     * @param fallback () -> {...; return value;} 所有条件均不成立时的默认值
     * @return 被选中的表达式值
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
     * 
     * @param prefix    循环的标签名，随便
     * @param condition (t, f) -> {Value cond = ...; builder.buildBr(cond, t, f)}
     * @param body      targets -> {} 翻译循环体
     * @param step      () -> {} 翻译步进，for 里面可以用，while 一般步进在循环体，这里就是 null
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