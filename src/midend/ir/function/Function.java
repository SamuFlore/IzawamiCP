package midend.ir.function;

import midend.ir.block.BasicBlock;
import midend.ir.type.FunctionType;
import midend.ir.type.PointerType;
import midend.ir.value.Arg;
import midend.ir.value.Value;

import java.util.ArrayList;
import java.util.List;

/**
 * 函数通过 @ 前缀表示，名字是函数名，值类型是函数类型的指针类型
 */
public class Function extends Value {
    private FunctionType funcType;
    private List<Arg> args;
    private List<BasicBlock> basicBlocks;

    public Function(String name, FunctionType funcType) {
        super(new PointerType(funcType), name);
        this.funcType = funcType;
        this.args = new ArrayList<>();
        this.basicBlocks = new ArrayList<>();

        for (int i = 0; i < funcType.getParamTypes().size(); i++) {
            // 形参名字用数字代替
            args.add(new Arg(funcType.getParamTypes().get(i), String.valueOf(i), i));
        }
    }

    public FunctionType getFuncType() {
        return funcType;
    }

    public List<Arg> getArgs() {
        return args;
    }

    public List<BasicBlock> getBasicBlocks() {
        return basicBlocks;
    }

    public void addBasicBlock(BasicBlock block) {
        basicBlocks.add(block);
    }

    /**
     * declare IRTYPE @funcname
     */
    public boolean isDeclare() {
        return basicBlocks.isEmpty();
    }
}
