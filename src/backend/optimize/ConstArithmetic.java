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
            return false; // 非 int 的不能优化
        }

        if (instr.getOp() == BinaryOp.MUL) {
            return tryMult(instr);
        }

        return false;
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

    private boolean isPowerOfTwo(long value) {
        return value > 0 && (value & (value - 1)) == 0;
    }

}
