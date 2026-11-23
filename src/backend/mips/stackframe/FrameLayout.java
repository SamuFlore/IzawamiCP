package backend.mips.stackframe;

import midend.ir.instruct.AllocaInstr;
import midend.ir.value.Value;

import java.util.IdentityHashMap;
import java.util.Map;

/**
 * 一个函数的栈帧布局。栈帧从低到高包括 传参区, stackObj, stackSlot, 旧 $fp, 旧 $ra
 */
public class FrameLayout {
    private Map<AllocaInstr, StackObject> objects;
    private Map<Value, StackSlot> slots;

    /**
     * 调用其他函数时需要的最大传参空间大小
     */
    private long outgoingArgSize;

    /**
     * 调用此函数的函数，其 $fp 相对于当前 $fp 的偏移
     */
    private long fpOffset;
    /**
     * 此函数的 $ra 的偏移量
     */
    private long raOffset;

    /**
     * 栈帧大小
     */
    private long frameSize;

    public FrameLayout(
            Map<AllocaInstr, StackObject> objects,
            Map<Value, StackSlot> slots,
            long outgoingArgSize,
            long fpOffset,
            long raOffset,
            long frameSize
    ) {
        this.objects = new IdentityHashMap<>(objects);
        this.slots = new IdentityHashMap<>(slots);
        this.outgoingArgSize = outgoingArgSize;
        this.fpOffset = fpOffset;
        this.raOffset = raOffset;
        this.frameSize = frameSize;
    }

    /**
     * @return alloca 指令
     */
    public StackObject getObject(AllocaInstr instr) {
        return objects.get(instr);
    }

    /**
     * @return 临时值
     */
    public StackSlot getSlot(Value value) {
        return slots.get(value);
    }
    public long getOutgoingArgSize() {
        return outgoingArgSize;
    }

    public long getFpOffset() {
        return fpOffset;
    }

    public long getRaOffset() {
        return raOffset;
    }

    public long getFrameSize() {
        return frameSize;
    }

    /**
     * @return 传入的第 index >= 4 参数相对当前栈帧基地址的偏移量
     */
    public long getInputStackArgOffset(int index) {
        return frameSize + MipsCallingConvention.stackArgOffset(index);
    }
}
