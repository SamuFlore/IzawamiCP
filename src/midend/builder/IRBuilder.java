package midend.builder;

import midend.ir.BasicBlock;
import midend.ir.Function;
import midend.ir.instruction.*;
import midend.ir.type.IRType;
import midend.ir.type.IRTypes;
import midend.ir.type.IntegerType;
import midend.ir.value.Value;

import java.util.List;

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

    public BasicBlock getCurBlock() {
        return curBlock;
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

        BasicBlock entry = curFunc.getBasicBlocks().get(0);

        int index = 0;
        while (index < entry.getInstructions().size()
                && entry.getInstructions().get(index) instanceof AllocaInstr) {
            index++;
        }

        entry.insertInstr(index, instr);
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

    public Value buildICmp(ICmpPredicate predicate, Value operand1, Value operand2) {
        ICmpInstr instr = new ICmpInstr(predicate, operand1, operand2, nextTmpName());
        emit(instr);
        return instr;
    }

    public void buildBr(BasicBlock target) {
        checkBrTarget(target);
        emit(new BranchInstr(target));
    }
    public void buildBr(Value cond, BasicBlock t, BasicBlock f) {
        checkBrTarget(t);
        checkBrTarget(f);
        emit(new BranchInstr(cond, t, f));
    }

    public Value buildCall(Function callee, List<Value> rArgs) {
        String name = callee.getFuncType().getRetType().equals(IRTypes.VOID) ? null : nextTmpName();
        CallInstr instr = new CallInstr(callee, rArgs, name);
        emit(instr);
        return instr;
    }

    public Value buildGEP(Value ptr, List<Value> indices) {
        GEPInstr instr = new GEPInstr(ptr, indices, nextTmpName());
        emit(instr);
        return instr;
    }

    public Value buildCast(CastOp op, Value src, IntegerType targType) {
        CastInstr instr = new CastInstr(op, src, targType, nextTmpName());
        emit(instr);
        return instr;
    }

    public PhiInstr buildPhi(IRType type) {
        PhiInstr instr = new PhiInstr(type, nextTmpName());
        emit(instr);
        return instr;
    }

    public void buildRet(Value val) {
        emit(new ReturnInstr(val));
    }

    public void buildRet() {
        emit(new ReturnInstr());
    }

    public void buildUnreachable() {
        emit(new UnreachableInstr());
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
     * 检查 block 是否在当前函数，br 只允许同一个函数内跳转
     */
    private void checkBrTarget(BasicBlock block) {
        if (curFunc == null
                || !curFunc.getBasicBlocks().contains(block)) {
            throw new IllegalArgumentException(
                    "BR target not belong to current function"
            );
        }
    }

    /**
     *
     * @return 下一个临时变量名
     */
    private String nextTmpName() {
        return "t" + tmpCount++;
    }
}
