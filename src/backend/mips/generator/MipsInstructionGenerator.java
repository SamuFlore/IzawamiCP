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
        if (CPConfig.ENABLE_MIPS_GEN_OPTIM
                && constArithmetic.tryOptimize(instr)) {
            return;
        }

        MipsReg lhs = values.readRegister(instr.getOperand1(), T0);

        MipsReg dst = resultRegister(instr, T2);

        // 普通常量加减法使用 ADDIU
        if (CPConfig.ENABLE_MIPS_GEN_OPTIM
                && instr.getType().equals(IRTypes.I32)
                && instr.getOperand2() instanceof ConstInt c
                && (instr.getOp() == BinaryOp.ADD
                || instr.getOp() == BinaryOp.SUB)) {

            long imm = (int) c.getValue();

            if (instr.getOp() == BinaryOp.SUB) {
                imm = -imm;
            }

            if (imm >= Short.MIN_VALUE && imm <= Short.MAX_VALUE) {
                emitter.emit(ADDIU, dst, lhs, new MipsImm((int) imm));
                values.storeValue(instr, dst);
                return;
            }
        }

        MipsReg rhs = values.readRegister(instr.getOperand2(), T1);

        switch (instr.getOp()) {
            case ADD -> emitter.emit(ADDU, dst, lhs, rhs);
            case SUB -> emitter.emit(SUBU, dst, lhs, rhs);
            case MUL -> emitter.emit(MUL, dst, lhs, rhs);

            case SDIV -> {
                emitter.emit(DIV, lhs, rhs);
                emitter.emit(MFLO, dst);
            }

            case UDIV -> {
                emitter.emit(DIVU, lhs, rhs);
                emitter.emit(MFLO, dst);
            }

            case SREM -> {
                emitter.emit(DIV, lhs, rhs);
                emitter.emit(MFHI, dst);
            }

            case UREM -> {
                emitter.emit(DIVU, lhs, rhs);
                emitter.emit(MFHI, dst);
            }
        }
        values.storeValue(instr, dst);
    }



    private void genICmp(ICmpInstr instr) {
        MipsReg lhs = values.readRegister(
                instr.getOperand1(), T0
        );

        MipsReg rhs = values.readRegister(
                instr.getOperand2(), T1
        );

        MipsReg dst = resultRegister(instr, T2);

        switch (instr.getPredicate()) {
            case EQ -> {
                emitter.emit(XOR, dst, lhs, rhs);
                emitter.emit(
                        SLTIU, dst, dst, new MipsImm(1)
                );
            }

            case NE -> {
                emitter.emit(XOR, dst, lhs, rhs);
                emitter.emit(SLTU, dst, ZERO, dst);
            }

            case SLT -> emitter.emit(SLT, dst, lhs, rhs);
            case SGT -> emitter.emit(SLT, dst, rhs, lhs);

            case SLE -> {
                emitter.emit(SLT, dst, rhs, lhs);
                invertBoolean(dst);
            }

            case SGE -> {
                emitter.emit(SLT, dst, lhs, rhs);
                invertBoolean(dst);
            }

            case ULT -> emitter.emit(SLTU, dst, lhs, rhs);
            case UGT -> emitter.emit(SLTU, dst, rhs, lhs);

            case ULE -> {
                emitter.emit(SLTU, dst, rhs, lhs);
                invertBoolean(dst);
            }

            case UGE -> {
                emitter.emit(SLTU, dst, lhs, rhs);
                invertBoolean(dst);
            }
        }
        values.storeNormalizedValue(instr, dst);
    }

    private void genCast(CastInstr instr) {
        MipsReg src = values.readRegister(instr.getOperand(), T0);

        if (instr.getOp() == CastOp.ZEXT) {
            values.storeNormalizedValue(instr, src);
        }
        else {
            values.storeValue(instr, src);
        }
    }


    private void genLoad(LoadInstr instr) {
        MipsReg addr = values.readRegister(instr.getPointer(), T0);

        MipsReg dst = resultRegister(instr, T1);

        IRType type = instr.getType();

        MipsOpcode opcode = type.equals(IRTypes.I1) || type.equals(IRTypes.I8)
                ? LBU
                : LW;

        emitter.emitLoad(opcode, dst, addr, 0);
        values.storeNormalizedValue(instr, dst);
    }


    private void genStore(StoreInstr instr) {
        MipsReg src = values.readRegister(instr.getValue(), T0);

        MipsReg addr = values.readRegister(instr.getPointer(), T1);

        IRType type = instr.getValue().getType();

        MipsOpcode opcode = type.equals(IRTypes.I1) || type.equals(IRTypes.I8)
                ? SB
                : SW;

        emitter.emitStore(opcode, src, addr, 0);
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
        IRType type = instr.getSourceType();
        List<Value> indices = instr.getIndices();
        List<Value> dynamicIndices = new java.util.ArrayList<>();
        List<Long> strides = new java.util.ArrayList<>();

        int constOffset = 0;

        for (int i = 0; i < indices.size(); i++) {
            Value index = indices.get(i);
            long stride = typeLayout.sizeof(type);

            if (index instanceof ConstInt constant && constant.getType().equals(IRTypes.I32)) {
                constOffset += (int) constant.getValue() * (int) stride;
            }
            else {
                dynamicIndices.add(index);
                strides.add(stride);
            }

            if (i + 1 < indices.size()) {
                type = ((ArrayType) type).getElemType();
            }
        }

        MipsReg addr = values.readRegister(instr.getPointer(), T0);
        MipsReg dst = resultRegister(instr, T2);

        for (int i = 0; i < dynamicIndices.size(); i++) {
            MipsReg index = values.readRegister(dynamicIndices.get(i), T1);
            long stride = strides.get(i);

            if (stride != 1) {
                if (isPowerOfTwo(stride) && stride <= (1L << 31)) {
                    emitter.emit(SLL, T1, index, new MipsImm(Long.numberOfTrailingZeros(stride)));
                }
                else {
                    emitter.emit(LI, T2, new MipsImm((int) stride));
                    emitter.emit(MUL, T1, index, T2);
                }

                index = T1;
            }

            boolean last = i + 1 == dynamicIndices.size();
            MipsReg result = last && constOffset == 0 ? dst : T0;

            emitter.emit(ADDU, result, addr, index);
            addr = result;
        }

        if (constOffset != 0) {
            emitter.emitCalAddr(dst, addr, constOffset);
            addr = dst;
        }

        values.storeNormalizedValue(instr, addr);
    }


    // HELPER //
    private void invertBoolean(MipsReg reg) {
        emitter.emit(XORI, reg, reg, new MipsImm(1));
    }


    private boolean isPowerOfTwo(long value) {
        return value > 0 && (value & (value - 1)) == 0;
    }

    private MipsReg resultRegister(Instruction instr, MipsReg fallback) {
        MipsReg reg = values.getRegister(instr);
        return reg != null ? reg : fallback;
    }
}
