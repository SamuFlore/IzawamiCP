package backend.mips.value;

import backend.mips.generator.MipsEmitter;
import backend.mips.generator.MipsLabelGenerator;
import backend.mips.instruction.MipsOpcode;
import backend.mips.layout.FrameLayout;
import backend.mips.operand.MipsImm;
import backend.mips.operand.MipsLabelOp;
import backend.mips.operand.MipsReg;
import midend.ir.GlobalVar;
import midend.ir.instruction.AllocaInstr;
import midend.ir.type.IRTypes;
import midend.ir.value.ConstInt;
import midend.ir.value.Value;

public class StackValueAccess implements ValueAccess {
    private FrameLayout frame;
    private MipsEmitter emitter;

    public StackValueAccess(FrameLayout frame, MipsEmitter emitter) {
        this.frame = frame;
        this.emitter = emitter;
    }

    @Override
    public void loadValue(Value value, MipsReg dst) {
        MipsReg reg = getRegister(value);
        if (reg != null) {
            if (reg != dst) {
                emitter.emit(MipsOpcode.MOVE, dst, reg);
            }
            return;
        }

        // li dst, imm
        if (value instanceof ConstInt constant) {
            emitter.emit(MipsOpcode.LI, dst, new MipsImm(constantValue(constant)));
        }
        else if (value instanceof AllocaInstr alloca) {
            long offset = frame.getObject(alloca).getOffset();
            emitter.emitCalAddr(dst, MipsReg.FP, offset);
        }
        else if (value instanceof GlobalVar global) {
            // la dst, label
            emitter.emit(MipsOpcode.LA, dst, new MipsLabelOp(MipsLabelGenerator.genGlobalLabel(global)));
        }
        else {
            // 普通 IR value
            long offset = frame.getSlot(value).getOffset();
            emitter.emitLoad(MipsOpcode.LW, dst, MipsReg.FP, offset);
        }
    }


    @Override
    public void storeValue(Value value, MipsReg src) {
        MipsReg reg = getRegister(value);

        boolean isI1 = value.getType().equals(IRTypes.I1);
        boolean isI8 = value.getType().equals(IRTypes.I8);

        // 已分配物理寄存器
        if (reg != null) {
            if (isI1 || isI8) {
                emitter.emit(MipsOpcode.ANDI, reg, src, new MipsImm(isI1 ? 1 : 255));
            }
            else if (reg != src) {
                emitter.emit(MipsOpcode.MOVE, reg, src);
            }
            return;
        }

        // 未分配物理寄存器，写入栈槽
        if (isI1 || isI8) {
            // 可以覆盖计算用的临时寄存器，
            // 但不能覆盖其他活跃 Value 所在寄存器
            MipsReg temp = switch (src) {
                case T0, T1, T2 -> src;
                default -> MipsReg.T2;
            };

            emitter.emit(MipsOpcode.ANDI, temp, src, new MipsImm(isI1 ? 1 : 255));
            src = temp;
        }

        long offset = frame.getSlot(value).getOffset();

        emitter.emitStore(MipsOpcode.SW, src, MipsReg.FP, offset);
    }

    // HELPER //

    /**
     * 将 IR ConstInt 转为寄存器值
     */
    private int constantValue(ConstInt constant) {
        int value = (int) constant.getValue();

        if (constant.getType().equals(IRTypes.I1)) {
            return value & 1;
        }

        if (constant.getType().equals(IRTypes.I8)) {
            return value & 0xFF;
        }

        return value;
    }

    @Override
    public MipsReg getRegister(Value value) {
        return frame.getRegister(value);
    }
}
