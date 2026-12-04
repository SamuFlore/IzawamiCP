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

import static backend.mips.value.ValueAccess.constantRegisterValue;

public class MipsValueAccess implements ValueAccess {
    private FrameLayout frame;
    private MipsEmitter emitter;
    private ConstInt cachedConstant;

    public MipsValueAccess(FrameLayout frame, MipsEmitter emitter) {
        this.frame = frame;
        this.emitter = emitter;
    }

    public void initializeConstant(ConstInt constant) {
        emitter.emit(MipsOpcode.LI, frame.getRegister(constant), new MipsImm(constantRegisterValue(constant)));
        cachedConstant = constant;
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
            emitter.emit(MipsOpcode.LI, dst, new MipsImm(constantRegisterValue(constant)));
        }
        else if (value instanceof AllocaInstr alloca) {
            long offset = frame.getObject(alloca).getOffset();
            emitter.emitCalAddr(dst, frame.getBaseRegister(), offset);
        }
        else if (value instanceof GlobalVar global) {
            // la dst, label
            emitter.emit(MipsOpcode.LA, dst, new MipsLabelOp(MipsLabelGenerator.genGlobalLabel(global)));
        }
        else {
            // 普通 IR value
            long offset = frame.getSlot(value).getOffset();
            emitter.emitLoad(MipsOpcode.LW, dst, frame.getBaseRegister(), offset);
        }
    }


    @Override
    public void storeValue(Value value, MipsReg src) {
        boolean isI1 = value.getType().equals(IRTypes.I1);
        boolean isI8 = value.getType().equals(IRTypes.I8);

        if (!isI1 && !isI8) {
            storeNormalizedValue(value, src);
            return;
        }

        MipsReg reg = getRegister(value);

        if (reg != null) {
            emitter.emit(MipsOpcode.ANDI, reg, src, new MipsImm(isI1 ? 1 : 255));
            return;
        }

        MipsReg temp = switch (src) {
            case T0, T1, T2 -> src;
            default -> MipsReg.T2;
        };

        emitter.emit(MipsOpcode.ANDI, temp, src, new MipsImm(isI1 ? 1 : 255));
        storeNormalizedValue(value, temp);
    }

    @Override
    public void storeNormalizedValue(Value value, MipsReg src) {
        MipsReg reg = getRegister(value);

        if (reg != null) {
            if (reg != src) {
                emitter.emit(MipsOpcode.MOVE, reg, src);
            }
            return;
        }

        long offset = frame.getSlot(value).getOffset();
        emitter.emitStore(MipsOpcode.SW, src, frame.getBaseRegister(), offset);
    }

    @Override
    public MipsReg getRegister(Value value) {
        if (cachedConstant != null && cachedConstant.equals(value)) {
            return frame.getRegister(cachedConstant);
        }
        return frame.getRegister(value);
    }
}
