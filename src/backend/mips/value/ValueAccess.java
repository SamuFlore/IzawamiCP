package backend.mips.value;

import backend.mips.operand.MipsReg;
import midend.ir.value.ConstInt;
import midend.ir.value.Value;

import static backend.mips.operand.MipsReg.ZERO;

public interface ValueAccess {

    /**
     * 将 IR Value 加载到 dst
     */
    void loadValue(Value value, MipsReg dst);

    /**
     * 将 src 保存到 IR Value 对应的 stackSlot
     */
    void storeValue(Value value, MipsReg src);

    MipsReg getRegister(Value value);

    /**
     * 如果 Value 已经位于物理寄存器，直接使用；
     * 否则加载到指定的临时寄存器。
     */
    default MipsReg readRegister(Value value, MipsReg fallback) {
        if (value instanceof ConstInt constant && (int) constant.getValue() == 0) {
            return ZERO;
        }

        MipsReg reg = getRegister(value);

        if (reg != null) {
            return reg;
        }

        loadValue(value, fallback);
        return fallback;
    }

    void storeNormalizedValue(Value value, MipsReg src);
}
