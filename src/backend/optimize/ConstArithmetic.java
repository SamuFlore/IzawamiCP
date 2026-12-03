package backend.optimize;

import backend.mips.generator.MipsEmitter;
import backend.mips.operand.MipsImm;
import backend.mips.operand.MipsReg;
import backend.mips.value.ValueAccess;
import midend.ir.instruction.BinaryInstr;
import midend.ir.instruction.BinaryOp;
import midend.ir.type.IRTypes;
import midend.ir.value.ConstInt;
import midend.ir.value.Value;

import static backend.mips.instruction.MipsOpcode.*;
import static backend.mips.operand.MipsReg.*;

/**
 * 常数运算优化
 */
public class ConstArithmetic {
    private  MipsEmitter emitter;
    private  ValueAccess values;

    public ConstArithmetic(MipsEmitter emitter, ValueAccess values) {
        this.emitter = emitter;
        this.values = values;
    }

    /**
     * 尝试优化二元运算
     * @return 是否优化成功
     */
    public boolean tryOptimize(BinaryInstr instr) {
        if (!instr.getType().equals(IRTypes.I32)) {
            return false;
        }

        return switch (instr.getOp()) {
            case MUL -> tryMult(instr);
            case SDIV, SREM, UDIV, UREM -> tryDivRem(instr);
            default -> false;
        };
    }

    // HELPER //
    private boolean tryMult(BinaryInstr instr) {
        Value operand;
        int factor;

        // 乘法交换律
        if (instr.getOperand2() instanceof ConstInt constant) {
            factor = (int) constant.getValue();
            operand = instr.getOperand1();
        }
        else if (instr.getOperand1() instanceof ConstInt constant) {
            factor = (int) constant.getValue();
            operand = instr.getOperand2();
        }
        else {
            return false;
        }

        // 乘 0
        if (factor == 0) {
            values.storeValue(instr, ZERO);
            return true;
        }
        // 乘 1
        if (factor == 1) {
            values.loadValue(operand, T0);
            values.storeValue(instr, T0);
            return true;
        }
        // 乘 -1
        if (factor == -1) {
            values.loadValue(operand, T0);
            // 乘法转加法
            emitter.emit(SUBU, T2, ZERO, T0);
            values.storeValue(instr, T2);
            return true;
        }

        long magnitude = Math.abs((long) factor);

        if (isPowerOfTwo(magnitude)) {
            // 乘法转左移
            values.loadValue(operand, T0);
            int shift = Long.numberOfTrailingZeros(magnitude);
            emitter.emit(SLL, T2, T0, new MipsImm(shift));
        }
        else if (isPowerOfTwo(magnitude - 1)) {
            //2^k + 1
            values.loadValue(operand, T0);
            int shift = Long.numberOfTrailingZeros(magnitude - 1);
            emitter.emit(SLL, T2, T0, new MipsImm(shift));
            emitter.emit(ADDU, T2, T2, T0);
        }
        else if (isPowerOfTwo(magnitude + 1)) {
            // 2^k - 1
            values.loadValue(operand, T0);
            int shift = Long.numberOfTrailingZeros(magnitude + 1);
            emitter.emit(SLL, T2, T0, new MipsImm(shift));
            emitter.emit(SUBU, T2, T2, T0);
        }
        else {
            return false;
        }

        if (factor < 0 && factor != Integer.MIN_VALUE) {
            emitter.emit(SUBU, T2, ZERO, T2);
        }

        values.storeValue(instr, T2);
        return true;

    }


    private boolean tryDivRem(BinaryInstr instr) {
        // 除数必须为常量
        if (!(instr.getOperand2() instanceof ConstInt constant)) {
            return false;
        }

        int divisor = (int) constant.getValue();

        // 不处理除以零
        if (divisor == 0) {
            return false;
        }

        boolean signed = instr.getOp() == BinaryOp.SDIV
                        || instr.getOp() == BinaryOp.SREM;

        boolean remainder = instr.getOp() == BinaryOp.SREM
                        || instr.getOp() == BinaryOp.UREM;

        long magnitude = signed ? Math.abs((long) divisor)
                : Integer.toUnsignedLong(divisor);

        // 此处只处理二次幂
        if (!isPowerOfTwo(magnitude)) {
            return false;
        }

        int shift = Long.numberOfTrailingZeros(magnitude);

        // 除数为 1 或有符号的 -1
        if (shift == 0) {
            if (remainder) {
                values.storeValue(instr, ZERO);
            }
            else {
                values.loadValue(instr.getOperand1(), T0);

                if (signed && divisor < 0) {
                    emitter.emit(SUBU, T2, ZERO, T0);
                    values.storeValue(instr, T2);
                }
                else {
                    values.storeValue(instr, T0);
                }
            }

            return true;
        }
        values.loadValue(instr.getOperand1(), T0);

        if (signed) {
            genSignedPowerOfTwoDiv(shift, divisor, remainder);
        }
        else {
            genUnsignedPowerOfTwoDiv(shift, remainder);
        }

        values.storeValue(instr, T2);
        return true;
    }


    private boolean isPowerOfTwo(long value) {
        return value > 0 && (value & (value - 1)) == 0;
    }


    /**
     * 有符号除法和取余
     */
    private void genSignedPowerOfTwoDiv(int shift, int divisor, boolean remainder) {
        // 先有符号扩展
        emitter.emit(SRA, T1, T0, new MipsImm(31));

        // 右移 32 - shift 得到 bias
        emitter.emit(SRL, T1, T1, new MipsImm(32 - shift));

        // x + bias
        emitter.emit(ADDU, T2, T0, T1);

        // q = (x + bias) >> shift
        emitter.emit(SRA, T2, T2, new MipsImm(shift));

        if (remainder) {
            // r = x - q * |divisor|
            emitter.emit(SLL, T1, T2, new MipsImm(shift));
            emitter.emit(SUBU, T2, T0, T1);
        }
        else if (divisor < 0) {
            // 除以负数时，商需要取反
            emitter.emit(SUBU, T2, ZERO, T2);
        }
    }

    /**
     * 无符号除法和取余
     */
    private void genUnsignedPowerOfTwoDiv(int shift, boolean remainder) {
        if (!remainder) {
            // 无符号除法直接逻辑右移
            emitter.emit(SRL, T2, T0, new MipsImm(shift));
        }
        else if (shift <= 16) {
            // 立即数可以由 andi 表示
            int mask = (1 << shift) - 1;
            emitter.emit(ANDI, T2, T0, new MipsImm(mask));
        }
        else {
            // 保留最低 shift 位
            emitter.emit(SLL, T2, T0, new MipsImm(32 - shift));
            emitter.emit(SRL, T2, T2, new MipsImm(32 - shift));
        }
    }


}
