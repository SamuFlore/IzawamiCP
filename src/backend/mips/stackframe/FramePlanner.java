package backend.mips.stackframe;

import backend.mips.layout.TypeLayout;
import midend.ir.block.BasicBlock;
import midend.ir.function.Function;
import midend.ir.instruct.AllocaInstr;
import midend.ir.instruct.CallInstr;
import midend.ir.instruct.Instruction;
import midend.ir.type.IRType;
import midend.ir.type.IRTypes;
import midend.ir.value.Arg;
import midend.ir.value.Value;

import java.util.IdentityHashMap;
import java.util.Map;

/**
 * 计算一个函数所需要的栈空间布局
 */
public class FramePlanner {
    private TypeLayout typeLayout;

    public FramePlanner(TypeLayout typeLayout) {
        this.typeLayout = typeLayout;
    }

    /**
     * @param func IR Function
     * @return 栈帧布局
     */
    public FrameLayout plan(Function func) {
        Map<AllocaInstr, StackObject> objects = new IdentityHashMap<>();
        Map<Value, StackSlot> slots = new IdentityHashMap<>();

        long outgoingSize = 0;
        // 确定最大传参空间
        for (BasicBlock block : func.getBasicBlocks()) {
            for (Instruction instr : block.getInstructions()) {
                if (instr instanceof CallInstr call) {
                    long size = MipsCallingConvention.outgoingArgSize(call.getRArgs().size());
                    outgoingSize = Math.max(outgoingSize, size);
                }
            }
        }

        long offset = outgoingSize; // 栈帧最低地址部分留给传参

        // 为 alloca 分配栈空间 stackObj
        for (BasicBlock block : func.getBasicBlocks()) {
            for (Instruction instr : block.getInstructions()) {
                if (instr instanceof AllocaInstr alloca) {
                    IRType type = alloca.getAllocaType();
                    long size = typeLayout.sizeof(type);
                    int align = typeLayout.alignof(type);
                    // 调整起始偏移
                    offset = typeLayout.alignup(offset, align);
                    objects.put(alloca, new StackObject(offset, size, align));

                    offset += size;
                }
            }
        }

        // 为形参分配 stackSlot
        for (Arg arg : func.getArgs()) {
            // slots 固定为 1 word
            offset = typeLayout.alignup(offset, MipsCallingConvention.WORD_SIZE);
            slots.put(arg, new StackSlot(offset));
            offset += MipsCallingConvention.WORD_SIZE;
        }

        // 为运行时产生的临时值分配 stackSlot
        for (BasicBlock block : func.getBasicBlocks()) {
            for (Instruction instr : block.getInstructions()) {
                // alloca 或 void 类型的指令不产生临时值
                if (instr instanceof AllocaInstr || instr.getType().equals(IRTypes.VOID)) {
                    continue;
                }
                offset = typeLayout.alignup(offset, MipsCallingConvention.WORD_SIZE);
                slots.put(instr, new StackSlot(offset));
                offset += MipsCallingConvention.WORD_SIZE;
            }
        }

        // 保存调用者的 $fp, $ra 然后对齐栈帧
        long needRegSize = 2L * MipsCallingConvention.WORD_SIZE;
        long frameSize = typeLayout.alignup(offset + needRegSize, MipsCallingConvention.STACK_ALIGNMENT);

        long fpOffset = frameSize - needRegSize;
        long raOffset = fpOffset + MipsCallingConvention.WORD_SIZE;

        return new FrameLayout(objects, slots, outgoingSize, fpOffset, raOffset, frameSize);
    }
}
