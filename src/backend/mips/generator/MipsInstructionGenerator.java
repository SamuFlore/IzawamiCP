package backend.mips.generator;

import backend.mips.instruction.MipsOpcode;
import backend.mips.layout.TypeLayout;
import backend.mips.operand.MipsImm;
import backend.mips.operand.MipsReg;
import backend.mips.value.ValueAccess;
import backend.optimize.ConstArithmetic;
import config.CPConfig;
import midend.ir.instruction.*;
import midend.ir.type.ArrayType;
import midend.ir.type.IRType;
import midend.ir.type.IRTypes;
import midend.ir.type.PointerType;
import midend.ir.value.ConstInt;
import midend.ir.value.Value;

import java.util.List;

import static backend.mips.instruction.MipsOpcode.*;
import static backend.mips.operand.MipsReg.*;


/**
 * MIPS 指令生成
 */
public class MipsInstructionGenerator {
    private MipsEmitter emitter;
    private ValueAccess values;
    private TypeLayout typeLayout;
    private ConstArithmetic constArithmetic;

    public MipsInstructionGenerator(MipsEmitter emitter, ValueAccess values) {
        this.emitter = emitter;
        this.values = values;
        this.typeLayout = new TypeLayout();
        this.constArithmetic = new ConstArithmetic(emitter, values);
    }

    /**
     * @param instr IR Instruction
     * 生成 MIPS 指令
     */
    public void generate(Instruction instr) {
        if (instr instanceof AllocaInstr) {
            return; // alloca 的空间已由 FramePlanner 规划，无需生成指令
        }
        if (instr instanceof BinaryInstr binary) {
            genBinary(binary);
        }
        else if (instr instanceof ICmpInstr cmp) {
            genICmp(cmp);
        }
        else if (instr instanceof CastInstr cast) {
            genCast(cast);
        }
        else if (instr instanceof LoadInstr load) {
            genLoad(load);
        }
        else if (instr instanceof StoreInstr store) {
            genStore(store);
        }
        else if (instr instanceof GEPInstr gep) {
            genGEP(gep);
        }
        else {
            throw new UnsupportedOperationException("Unsupported instruction" + instr.getOpcode());
        }
    }


    private void genBinary(BinaryInstr instr) {
        if (CPConfig.ENABLE_MIPS_GEN_OPTIM && constArithmetic.tryOptimize(instr)) {
            return; // 能优化则直接结束
        }
        values.loadValue(instr.getOperand1(), T0);
        values.loadValue(instr.getOperand2(), T1);
        switch (instr.getOp()) {
            case ADD -> emitter.emit(ADDU, T2, T0, T1);
            case SUB -> emitter.emit(SUBU, T2, T0, T1);
            case MUL -> emitter.emit(MUL, T2, T0, T1); // 不是 mult
            case SDIV -> {
                emitter.emit(DIV, T0, T1);
                emitter.emit(MFLO, T2);
            }
            case UDIV -> {
                emitter.emit(DIVU, T0, T1);
                emitter.emit(MFLO, T2);
            }
            case SREM -> {
                emitter.emit(DIV, T0, T1);
                emitter.emit(MFHI, T2);
            }
            case UREM -> {
                emitter.emit(DIVU, T0, T1);
                emitter.emit(MFHI, T2);
            }
        }
        values.storeValue(instr, T2);
    }

    private void genICmp(ICmpInstr instr) {
        values.loadValue(instr.getOperand1(), T0);
        values.loadValue(instr.getOperand2(), T1);

        switch (instr.getPredicate()) {
            case EQ -> {
                emitter.emit(XOR, T2, T0, T1);
                emitter.emit(SLTIU, T2, T2, new MipsImm(1));
            }
            case NE -> {
                emitter.emit(XOR, T2, T0, T1);
                emitter.emit(SLTU, T2, ZERO, T2);
            }

            case SLT -> emitter.emit(SLT, T2, T0, T1);
            case SGT -> emitter.emit(SLT, T2, T1, T0);
            case SLE -> {
                emitter.emit(SLT, T2, T1, T0);
                invertBoolean();
            }
            case SGE -> {
                emitter.emit(SLT, T2, T0, T1);
                invertBoolean();
            }

            case ULT -> emitter.emit(SLTU, T2, T0, T1);
            case UGT -> emitter.emit(SLTU, T2, T1, T0);
            case ULE -> {
                emitter.emit(SLTU, T2, T1, T0);
                invertBoolean();
            }
            case UGE -> {
                emitter.emit(SLTU, T2, T0, T1);
                invertBoolean();
            }
        }
        values.storeValue(instr, T2);
    }

    private void genCast(CastInstr instr) {
        values.loadValue(instr.getOperand(), T0);
        values.storeValue(instr, T0);
    }

    private void genLoad(LoadInstr instr) {
        values.loadValue(instr.getPointer(), T0); // addr
        IRType type = instr.getType();
        MipsOpcode opcode = null;

        if (type.equals(IRTypes.I1) || type.equals(IRTypes.I8)) {
            opcode = LBU; // boolean or char
        }
        else if (type.equals(IRTypes.I32) || type instanceof PointerType){
            opcode = LW;
        }

        emitter.emitLoad(opcode, T1, T0, 0);
        values.storeValue(instr, T1);
    }

    private void genStore(StoreInstr instr) {
        values.loadValue(instr.getValue(), T0); // value
        values.loadValue(instr.getPointer(), T1); // addr

        IRType type = instr.getValue().getType();
        MipsOpcode opcode = null;

        if (type.equals(IRTypes.I1) || type.equals(IRTypes.I8)) {
            opcode = SB;
        }
        else if (type.equals(IRTypes.I32) || type instanceof PointerType) {
            opcode = SW;
        }

        emitter.emitStore(opcode, T0, T1, 0);
    }

    private void genGEP(GEPInstr instr) {
        if (CPConfig.ENABLE_MIPS_GEN_OPTIM) {
            genGEPOptimized(instr);
        }
        else {
            genGEPUnoptimized(instr);
        }
    }
    // 未优化
    private void genGEPUnoptimized(GEPInstr instr) {
        values.loadValue(instr.getPointer(), T0);

        IRType type = instr.getSourceType();
        List<Value> indices = instr.getIndices();

        for (int i = 0; i < indices.size(); i++) {
            values.loadValue(indices.get(i), T1); // T1: 当前索引
            long stride = typeLayout.sizeof(type); // 索引增加 1，地址需要移动的大小
            if (stride != 1) {
                emitter.emit(LI, T2, new MipsImm((int) stride));
                emitter.emit(MUL, T1, T1, T2);
            }
            emitter.emit(ADDU, T0, T0, T1);

            if (i + 1 < indices.size()) { // 进入数组元素类型
                type = ((ArrayType) type).getElemType();
            }
        }

        values.storeValue(instr, T0);
    }
    // 优化版本
    private void genGEPOptimized(GEPInstr instr) {
        values.loadValue(instr.getPointer(), T0);

        IRType type = instr.getSourceType();
        List<Value> indices = instr.getIndices();

        int constOffset = 0;

        for (int i = 0; i < indices.size(); i++) {
            Value index = indices.get(i);
            long stride = typeLayout.sizeof(type);

            if (index instanceof ConstInt constant && constant.getType().equals(IRTypes.I32)) {
                // 常量下标在编译时计算偏移量
                constOffset += (int) constant.getValue() * (int) stride;
            }
            else {
                // 动态下标在运行时计算
                values.loadValue(index, T1);

                if (stride != 1) {
                    if (isPowerOfTwo(stride) && stride <= (1L << 31)) {
                        int shift = Long.numberOfTrailingZeros(stride);
                        // 2 的幂用 sll 加速
                        emitter.emit(SLL, T1, T1, new MipsImm(shift));
                    }
                    else {
                        emitter.emit(LI, T2, new MipsImm((int) stride));
                        emitter.emit(MUL, T1, T1, T2);
                    }
                }
                emitter.emit(ADDU, T0, T0, T1);
            }

            if (i + 1 < indices.size()) {
                type = ((ArrayType) type).getElemType();
            }
        }

        if (constOffset != 0) {
            emitter.emitCalAddr(T0, T0, constOffset);
        }
        values.storeValue(instr, T0);
    }

    // HELPER //
    private void invertBoolean() {
        emitter.emit(XORI, T2, T2, new MipsImm(1));
    }

    private boolean isPowerOfTwo(long value) {
        return value > 0 && (value & (value - 1)) == 0;
    }
}
