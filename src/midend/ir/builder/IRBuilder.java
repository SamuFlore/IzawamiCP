package midend.ir.builder;

import midend.ir.block.BasicBlock;
import midend.ir.function.Function;
import midend.ir.instruct.AllocaInstr;
import midend.ir.instruct.BinaryInstr;
import midend.ir.instruct.BinaryOp;
import midend.ir.instruct.Instruction;
import midend.ir.instruct.LoadInstr;
import midend.ir.instruct.ReturnInstr;
import midend.ir.instruct.StoreInstr;
import midend.ir.type.IRType;
import midend.ir.value.Value;

public class IRBuilder {
    private Function curFunc;
    private BasicBlock curBlock;
    private int tmpCount = 0;

    /**
     * 设置基本块插入在此函数中
     */
    public void setCurFunc(Function func) {
        this.curFunc = func;
        this.curBlock = null;
    }

    /**
     * 创建基本块
     */
    public BasicBlock createBlock(String name) {
        if (curFunc == null) {
            throw new IllegalArgumentException("No current function");
        }
        BasicBlock block = new BasicBlock(name);
        curFunc.addBasicBlock(block);
        return block;
    }

    /**
     * 设置指令插入在此基本块中
     */
    public void setInsertPoint(BasicBlock block) {
        if (curFunc == null
                || !curFunc.getBasicBlocks().contains(block)) {
            throw new IllegalArgumentException(
                    "BasicBlock not belong to current function"
            );
        }
        curBlock = block;
    }

    public Value buildAlloca(IRType type) {
        AllocaInstr instr = new AllocaInstr(type, nextTmpName());
        emit(instr);
        return instr;
    }

    public Value buildLoad(Value ptr) {
        LoadInstr instr = new LoadInstr(ptr, nextTmpName());
        emit(instr);
        return instr;
    }

    public void buildStore(Value val, Value ptr) {
        StoreInstr instr = new StoreInstr(val, ptr);
        emit(instr);
    }

    public Value buildBinary(BinaryOp op, Value operand1, Value operand2) {
        BinaryInstr instr = new BinaryInstr(op, operand1, operand2, nextTmpName());
        emit(instr);
        return instr;
    }

    public void buildRet(Value val) {
        emit(new ReturnInstr(val));
    }

    public void buildRet() {
        emit(new ReturnInstr());
    }

    /**
     * 插入指令 instr
     */
    private void emit(Instruction instr) {
        if (curBlock == null) {
            throw new IllegalArgumentException("No insertion point");
        }
        curBlock.addInstr(instr);
    }

    /**
     *
     * @return 下一个临时变量名
     */
    private String nextTmpName() {
        return "t" + tmpCount++;
    }
}
