package backend.mips.generator;

import backend.mips.instruction.MipsOpcode;
import backend.mips.layout.TypeLayout;
import backend.mips.operand.MipsImm;
import backend.mips.operand.MipsLabelOp;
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
import static backend.mips.value.ValueAccess.constantRegisterValue;

/**
 * 优化：立即数优化，简化分支指令
 */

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

        Value left = instr.getOperand1();
        Value right = instr.getOperand2();
        if (CPConfig.ENABLE_MIPS_IMMEDIATES && instr.getOp() == BinaryOp.ADD
                && left instanceof ConstInt && !(right instanceof ConstInt)) {
            left = right;
            right = instr.getOperand1();
        }
        MipsReg lhs = values.readRegister(left, T0);

        MipsReg dst = resultRegister(instr, T2);

        // 普通常量加减法使用 ADDIU
        if (CPConfig.ENABLE_MIPS_GEN_OPTIM
                && instr.getType().equals(IRTypes.I32)
                && right instanceof ConstInt c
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

        MipsReg rhs = values.readRegister(right, T1);

        switch (instr.getOp()) {
            case ADD -> emitter.emit(ADDU, dst, lhs, rhs);
            case SUB -> emitter.emit(SUBU, dst, lhs, rhs);
            case MUL -> emitter.emit(MUL, dst, lhs, rhs);
            case AND -> emitter.emit(AND, dst, lhs, rhs);
            case OR  -> emitter.emit(OR, dst, lhs, rhs);
            case XOR -> emitter.emit(XOR, dst, lhs, rhs);

            case SHL  -> emitter.emit(SLLV, dst, lhs, rhs);
            case LSHR -> emitter.emit(SRLV, dst, lhs, rhs);
            case ASHR -> emitter.emit(SRAV, dst, lhs, rhs);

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
            default -> throw new UnsupportedOperationException(
                "Unsupported binary operation: " + instr.getOp()
            );
        }
        values.storeValue(instr, dst);
    }



    private void genICmp(ICmpInstr instr) {
        MipsReg dst = resultRegister(instr, T2);
        ICmpPredicate pred = instr.getPredicate();
        if (pred == ICmpPredicate.EQ || pred == ICmpPredicate.NE) {
            MipsReg diff = emitCompareDifference(instr, dst);
            if (pred == ICmpPredicate.EQ) {
                emitter.emit(SLTIU, dst, diff, new MipsImm(1));
            }
            else {
                emitter.emit(SLTU, dst, ZERO, diff);
            }
        }
        else if (emitLessThan(instr, dst, false)) {
            invertBoolean(dst);
        }
        values.storeNormalizedValue(instr, dst);
    }

    private MipsReg emitCompareDifference(ICmpInstr cmp, MipsReg dst) {
        Value left = cmp.getOperand1();
        Value right = cmp.getOperand2();
        if (CPConfig.ENABLE_MIPS_IMMEDIATES) {
            if (left instanceof ConstInt) {
                left = right;
                right = cmp.getOperand1();
            }
            if (right instanceof ConstInt c) {
                int imm = constantRegisterValue(c);
                if (imm >= 0 && imm <= 0xffff) {
                    MipsReg lhs = values.readRegister(left, T0);
                    if (imm == 0) {
                        return lhs;
                    }
                    emitter.emit(XORI, dst, lhs, new MipsImm(imm));
                    return dst;
                }
            }
        }

        MipsReg lhs = values.readRegister(left, T0);
        MipsReg rhs = values.readRegister(right, T1);
        emitter.emit(XOR, dst, lhs, rhs);
        return dst;
    }

    void emitCompareBranch(ICmpInstr cmp, MipsLabelOp label, boolean jumpOnTrue) {
        ICmpPredicate pred = cmp.getPredicate();
        if (pred == ICmpPredicate.EQ || pred == ICmpPredicate.NE) {
            MipsReg lhs = values.readRegister(cmp.getOperand1(), T0);
            MipsReg rhs = values.readRegister(cmp.getOperand2(), T1);
            emitter.emit(jumpOnTrue == (pred == ICmpPredicate.EQ) ? BEQ : BNE, lhs, rhs, label);
            return;
        }

        if (CPConfig.ENABLE_MIPS_IMMEDIATES && emitSignedZeroBranch(cmp, label, jumpOnTrue)) {
            return;
        }

        boolean inverted = emitLessThan(cmp, T2, true);
        emitter.emit(jumpOnTrue != inverted ? BNE : BEQ, T2, ZERO, label);
    }

    private boolean emitSignedZeroBranch(ICmpInstr cmp, MipsLabelOp label, boolean jumpOnTrue) {
        Value operand = cmp.getOperand1();
        boolean reversed = isZero(operand);
        if (reversed) {
            operand = cmp.getOperand2();
        }
        else if (!isZero(cmp.getOperand2())) {
            return false;
        }

        MipsOpcode opcode = switch (cmp.getPredicate()) {
            case SLT -> reversed ? (jumpOnTrue ? BGTZ : BLEZ) : (jumpOnTrue ? BLTZ : BGEZ);
            case SLE -> reversed ? (jumpOnTrue ? BGEZ : BLTZ) : (jumpOnTrue ? BLEZ : BGTZ);
            case SGT -> reversed ? (jumpOnTrue ? BLTZ : BGEZ) : (jumpOnTrue ? BGTZ : BLEZ);
            case SGE -> reversed ? (jumpOnTrue ? BLEZ : BGTZ) : (jumpOnTrue ? BGEZ : BLTZ);
            default -> null;
        };
        if (opcode == null) {
            return false;
        }
        emitter.emit(opcode, values.readRegister(operand, T0), label);
        return true;
    }

    /** 返回 SLT 系列结果是否还需取反。 */
    private boolean emitLessThan(ICmpInstr cmp, MipsReg dst, boolean branch) {
        ICmpPredicate pred = cmp.getPredicate();
        boolean unsigned = switch (pred) {
            case ULT, UGT, ULE, UGE -> true;
            default -> false;
        };
        boolean swap = switch (pred) {
            case SGT, SLE, UGT, ULE -> true;
            default -> false;
        };
        boolean inverted = switch (pred) {
            case SLE, SGE, ULE, UGE -> true;
            default -> false;
        };
        Value left = swap ? cmp.getOperand2() : cmp.getOperand1();
        Value right = swap ? cmp.getOperand1() : cmp.getOperand2();

        if (CPConfig.ENABLE_MIPS_IMMEDIATES) {
            MipsOpcode opcode = unsigned ? SLTIU : SLTI;
            if (right instanceof ConstInt c) {
                int imm = constantRegisterValue(c);
                // SLTIU 的立即数同样符号扩展，再作无符号比较。
                if ((short) imm == imm) {
                    emitter.emit(opcode, dst, values.readRegister(left, T0), new MipsImm(imm));
                    return inverted;
                }
            }
            else if (left instanceof ConstInt c) {
                int imm = constantRegisterValue(c);
                // C < x 等价于 !(x < C+1)，前提是阈值不溢出。
                // 分支可免费取反，直接生成值时需省掉原取反或两条物化指令才有收益。
                boolean savesInstruction = branch ? imm != 0 : inverted || imm == -32769;
                if (savesInstruction && imm != (unsigned ? -1 : Integer.MAX_VALUE)
                        && (short) (imm + 1) == imm + 1) {
                    emitter.emit(opcode, dst, values.readRegister(right, T0), new MipsImm(imm + 1));
                    return !inverted;
                }
            }
        }

        MipsReg lhs = values.readRegister(left, T0);
        MipsReg rhs = values.readRegister(right, T1);
        emitter.emit(unsigned ? SLTU : SLT, dst, lhs, rhs);
        return inverted;
    }

    private static boolean isZero(Value value) {
        return value instanceof ConstInt c && constantRegisterValue(c) == 0;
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
        genLoad(instr, instr.getPointer(), 0);
    }

    private void genLoad(LoadInstr instr, Value pointer, int displacement) {
        MipsReg addr = values.readRegister(pointer, T0);

        MipsReg dst = resultRegister(instr, T1);

        IRType type = instr.getType();

        MipsOpcode opcode = type.equals(IRTypes.I1) || type.equals(IRTypes.I8)
                ? LBU
                : LW;

        emitter.emitLoad(opcode, dst, addr, displacement);
        values.storeNormalizedValue(instr, dst);
    }


    private void genStore(StoreInstr instr) {
        genStore(instr, instr.getPointer(), 0);
    }

    private void genStore(StoreInstr instr, Value pointer, int displacement) {
        MipsReg src = values.readRegister(instr.getValue(), T0);

        MipsReg addr = values.readRegister(pointer, T1);

        IRType type = instr.getValue().getType();

        MipsOpcode opcode = type.equals(IRTypes.I1) || type.equals(IRTypes.I8)
                ? SB
                : SW;

        emitter.emitStore(opcode, src, addr, displacement);
    }

    /**
     * 调用方传入同一基本块中相邻的 GEP 和 load/store；成功时成对生成并返回 true。
     */
    boolean tryGenerateFusedMemory(GEPInstr gep, Instruction consumer) {
        if (!CPConfig.ENABLE_MIPS_IMMEDIATES
                || gep.getUses().size() != 1
                || gep.getUses().get(0).user() != consumer) {
            return false;
        }

        Integer displacement = constantGEPDisplacement(gep);
        if (displacement == null) {
            return false;
        }

        if (consumer instanceof LoadInstr load && load.getPointer() == gep) {
            genLoad(load, gep.getPointer(), displacement);
            return true;
        }
        if (consumer instanceof StoreInstr store && store.getPointer() == gep) {
            genStore(store, gep.getPointer(), displacement);
            return true;
        }
        return false;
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


    private Integer constantGEPDisplacement(GEPInstr gep) {
        IRType type = gep.getSourceType();
        List<Value> indices = gep.getIndices();
        int displacement = 0;

        for (int i = 0; i < indices.size(); i++) {
            Value index = indices.get(i);
            if (!(index instanceof ConstInt constant)
                    || !constant.getType().equals(IRTypes.I32)) {
                return null;
            }

            int stride = (int) typeLayout.sizeof(type);
            displacement += (int) constant.getValue() * stride;

            if (i + 1 < indices.size()) {
                type = ((ArrayType) type).getElemType();
            }
        }

        return displacement >= Short.MIN_VALUE && displacement <= Short.MAX_VALUE
                ? displacement
                : null;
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
