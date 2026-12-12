
package backend.optimize;

import backend.mips.generator.MipsEmitter;
import backend.mips.operand.MipsImm;
import backend.mips.operand.MipsReg;
import backend.mips.value.ValueAccess;
import config.CPConfig;
import midend.ir.instruction.BinaryInstr;
import midend.ir.instruction.BinaryOp;
import midend.ir.type.IRTypes;
import midend.ir.value.ConstInt;
import midend.ir.value.Value;

import static backend.mips.instruction.MipsOpcode.*;
import static backend.mips.operand.MipsReg.*;

public class ConstArithmetic {

    private final MipsEmitter emitter;
    private final ValueAccess values;

    private record MagicNumber(int multiplier, int shift) {}

    public ConstArithmetic(MipsEmitter emitter, ValueAccess values) {
        this.emitter = emitter;
        this.values = values;
    }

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

    private MipsReg resultRegister(BinaryInstr instr) {
        MipsReg reg = values.getRegister(instr);
        return reg != null ? reg : T2;
    }

    private boolean tryMult(BinaryInstr instr) {
        Value operand;
        int factor;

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

        if (factor == 0) {
            values.storeNormalizedValue(instr, ZERO);
            return true;
        }

        long magnitude = Math.abs((long) factor);

        if (!isPowerOfTwo(magnitude) && !isPowerOfTwo(magnitude - 1)
                && !isPowerOfTwo(magnitude + 1)) {
            return CPConfig.ENABLE_MIPS_IMMEDIATES && factor > 0
                    && tryTwoShiftMultiply(instr, operand, magnitude);
        }

        MipsReg src = values.readRegister(operand, T0);
        MipsReg dst = resultRegister(instr);

        if (factor == 1) {
            values.storeNormalizedValue(instr, src);
            return true;
        }

        if (factor == -1) {
            emitter.emit(SUBU, dst, ZERO, src);
        }
        else {
            if (isPowerOfTwo(magnitude)) {
                emitter.emit(SLL, dst, src, new MipsImm(Long.numberOfTrailingZeros(magnitude)));
            }
            else {
                boolean plus = isPowerOfTwo(magnitude - 1);
                long power = plus ? magnitude - 1 : magnitude + 1;

                // 如果 dst 与 src 相同，必须保留 src 供第二条指令使用
                MipsReg temp = dst == src ? T2 : dst;

                emitter.emit(SLL, temp, src, new MipsImm(Long.numberOfTrailingZeros(power)));
                emitter.emit(plus ? ADDU : SUBU, dst, temp, src);
            }

            if (factor < 0 && factor != Integer.MIN_VALUE) {
                emitter.emit(SUBU, dst, ZERO, dst);
            }
        }

        values.storeNormalizedValue(instr, dst);
        return true;
    }

    /**
     * 乘法转左移
     */
    private boolean tryTwoShiftMultiply(BinaryInstr instr, Value operand, long magnitude) {
        long low = Long.lowestOneBit(magnitude);
        boolean plus = isPowerOfTwo(magnitude - low);
        long high = plus ? magnitude - low : magnitude + low;
        if (!isPowerOfTwo(high)) {
            return false;
        }

        // 两次移位都读原操作数，最后一条加减才写结果寄存器。
        MipsReg src = values.readRegister(operand, T0);
        MipsReg dst = resultRegister(instr);
        emitter.emit(SLL, T1, src, new MipsImm(Long.numberOfTrailingZeros(high)));
        emitter.emit(SLL, T2, src, new MipsImm(Long.numberOfTrailingZeros(low)));
        emitter.emit(plus ? ADDU : SUBU, dst, T1, T2);
        values.storeNormalizedValue(instr, dst);
        return true;
    }

    /**
     * 除法转乘法或右移
     */
    private boolean tryDivRem(BinaryInstr instr) {
        if (!(instr.getOperand2() instanceof ConstInt constant)) {
            return false;
        }

        int divisor = (int) constant.getValue();

        if (divisor == 0) {
            return false;
        }

        boolean signed = instr.getOp() == BinaryOp.SDIV || instr.getOp() == BinaryOp.SREM;
        boolean remainder = instr.getOp() == BinaryOp.SREM || instr.getOp() == BinaryOp.UREM;

        long magnitude = signed ? Math.abs((long) divisor) : Integer.toUnsignedLong(divisor);

        if (!isPowerOfTwo(magnitude) && !signed) {
            return false;
        }

        MipsReg src = values.readRegister(instr.getOperand1(), T0);
        MipsReg dst = resultRegister(instr);

        if (!isPowerOfTwo(magnitude)) {
            genSignedMagicDiv(src, dst, divisor, remainder);
        }
        else {
            int shift = Long.numberOfTrailingZeros(magnitude);

            if (shift == 0) {
                if (remainder) {
                    values.storeNormalizedValue(instr, ZERO);
                    return true;
                }

                if (signed && divisor < 0) {
                    emitter.emit(SUBU, dst, ZERO, src);
                }
                else {
                    values.storeNormalizedValue(instr, src);
                    return true;
                }
            }
            else if (signed) {
                genSignedPowerOfTwoDiv(src, dst, shift, divisor, remainder);
            }
            else {
                genUnsignedPowerOfTwoDiv(src, dst, shift, remainder);
            }
        }

        values.storeNormalizedValue(instr, dst);
        return true;
    }

    private MagicNumber computeMagic(int divisor) {
        for (int shift = 0; shift <= 30; shift++) {
            long scale = 1L << (32 + shift);
            long multiplier = (scale + divisor - 1) / divisor;
            long error = multiplier * divisor - scale;

            if (error <= (1L << (shift + 1))) {
                return new MagicNumber((int) multiplier, shift);
            }
        }

        throw new IllegalStateException("Cannot compute magic number: " + divisor);
    }

    private void genSignedMagicDiv(MipsReg src, MipsReg dst, int divisor, boolean remainder) {
        int magnitude = Math.abs(divisor);
        MagicNumber magic = computeMagic(magnitude);

        // 求余时还需要原始被除数；负魔数修正也需要原始被除数
        MipsReg quotient = remainder || (magic.multiplier() < 0 && dst == src) ? T2 : dst;

        emitter.emit(LI, T1, new MipsImm(magic.multiplier()));
        emitter.emit(MULT, src, T1);
        emitter.emit(MFHI, quotient);

        if (magic.multiplier() < 0) {
            emitter.emit(ADDU, quotient, quotient, src);
        }

        if (magic.shift() != 0) {
            emitter.emit(SRA, quotient, quotient, new MipsImm(magic.shift()));
        }

        emitter.emit(SRL, T1, quotient, new MipsImm(31));

        if (remainder) {
            emitter.emit(ADDU, quotient, quotient, T1);
            emitter.emit(LI, T1, new MipsImm(magnitude));
            emitter.emit(MUL, T1, quotient, T1);
            emitter.emit(SUBU, dst, src, T1);
        }
        else {
            emitter.emit(ADDU, dst, quotient, T1);

            if (divisor < 0) {
                emitter.emit(SUBU, dst, ZERO, dst);
            }
        }
    }

    private void genSignedPowerOfTwoDiv(MipsReg src, MipsReg dst, int shift,
                                        int divisor, boolean remainder) {
        if (shift == 1) {
            emitter.emit(SRL, T1, src, new MipsImm(31));
        }
        else {
            emitter.emit(SRA, T1, src, new MipsImm(31));
            emitter.emit(SRL, T1, T1, new MipsImm(32 - shift));
        }

        MipsReg quotient = remainder ? T2 : dst;

        emitter.emit(ADDU, quotient, src, T1);
        emitter.emit(SRA, quotient, quotient, new MipsImm(shift));

        if (remainder) {
            emitter.emit(SLL, T1, quotient, new MipsImm(shift));
            emitter.emit(SUBU, dst, src, T1);
        }
        else if (divisor < 0) {
            emitter.emit(SUBU, dst, ZERO, dst);
        }
    }

    private void genUnsignedPowerOfTwoDiv(MipsReg src, MipsReg dst, int shift, boolean remainder) {
        if (!remainder) {
            emitter.emit(SRL, dst, src, new MipsImm(shift));
        }
        else if (shift <= 16) {
            emitter.emit(ANDI, dst, src, new MipsImm((1 << shift) - 1));
        }
        else {
            emitter.emit(SLL, dst, src, new MipsImm(32 - shift));
            emitter.emit(SRL, dst, dst, new MipsImm(32 - shift));
        }
    }

    private boolean isPowerOfTwo(long value) {
        return value > 0 && (value & (value - 1)) == 0;
    }
}
