package backend.mips.value;

import backend.mips.operand.MipsReg;
import midend.ir.value.Value;

public interface ValueAccess {

    /**
     * 将 IR Value 加载到 dst
     */
    void loadValue(Value value, MipsReg dst);

    /**
     * 将 src 保存到 IR Value 对应的 stackSlot
     */
    void storeValue(Value value, MipsReg src);
}
