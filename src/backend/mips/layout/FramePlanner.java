package backend.mips.layout;

import backend.mips.operand.MipsReg;
import backend.optimize.regalloc.RegisterAllocator;
import config.CPConfig;
import midend.ir.BasicBlock;
import midend.ir.Function;
import midend.ir.instruction.AllocaInstr;
import midend.ir.instruction.CallInstr;
import midend.ir.instruction.Instruction;
import midend.ir.type.IRType;
import midend.ir.type.IRTypes;
import midend.ir.value.Arg;
import midend.ir.value.Value;

import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 优化：已经分配寄存器的变量不分配栈空间，只保存实际使用的寄存器值，叶子函数不保存 ra，一次性分配好栈空间
 */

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
    public FrameLayout plan(Function func, Map<Value, MipsReg> registers) {
        Map<AllocaInstr, StackObject> objects = new IdentityHashMap<>();
        Map<Value, StackSlot> slots = new IdentityHashMap<>();
        boolean optimized = CPConfig.ENABLE_MIPS_GEN_OPTIM;
        boolean isMain = func.getName().equals("main");
        boolean hasCall = false;

        long outgoingSize = 0;
        // 确定最大传参空间
        for (BasicBlock block : func.getBasicBlocks()) {
            for (Instruction instr : block.getInstructions()) {
                if (instr instanceof CallInstr call) {
                    long size = MipsCallingConvention.outgoingArgSize(call.getRArgs().size());
                    outgoingSize = Math.max(outgoingSize, size);

                    if (!call.getCallee().isDeclare()) {
                        hasCall = true;
                    }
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
            if (registers.containsKey(arg) || (optimized && !arg.hasUses())) {
                continue;
            }
            offset = typeLayout.alignup(
                    offset, MipsCallingConvention.WORD_SIZE
            );
            slots.put(arg, new StackSlot(offset));
            offset += MipsCallingConvention.WORD_SIZE;
        }

        // 为运行时产生的临时值分配 stackSlot
        for (BasicBlock block : func.getBasicBlocks()) {
            for (Instruction instr : block.getInstructions()) {
                // alloca 或 void 类型的指令不产生临时值
                if (instr instanceof AllocaInstr || instr.getType().equals(IRTypes.VOID)
                        || registers.containsKey(instr)
                        || (optimized && instr instanceof CallInstr && !instr.hasUses())) {
                    continue;
                }
                offset = typeLayout.alignup(offset, MipsCallingConvention.WORD_SIZE);
                slots.put(instr, new StackSlot(offset));
                offset += MipsCallingConvention.WORD_SIZE;
            }
        }

        // 保存调用者的 $fp, $ra 然后对齐栈帧

        Map<MipsReg, Long> savedRegisterOffsets = new LinkedHashMap<>();

        // 只保存当前函数实际使用到的 S 寄存器
        // main 不需要返回调用者，因此不需要保存
        if (!func.getName().equals("main")) {
            for (MipsReg reg : RegisterAllocator.CALLEE_SAVED) {
                if (registers.containsValue(reg)) {
                    offset = typeLayout.alignup(offset, MipsCallingConvention.WORD_SIZE);

                    savedRegisterOffsets.put(reg, offset);

                    offset += MipsCallingConvention.WORD_SIZE;
                }
            }
        }

        long fpOffset = -1;
        long raOffset = -1;
        long frameSize;

        if (optimized) {
            if (hasCall && !isMain) {
                offset = typeLayout.alignup(offset, MipsCallingConvention.WORD_SIZE);
                raOffset = offset;
                offset += MipsCallingConvention.WORD_SIZE;
            }

            frameSize = typeLayout.alignup(offset, MipsCallingConvention.STACK_ALIGNMENT);
        }
        else {
            long needRegSize = 2L * MipsCallingConvention.WORD_SIZE;

            frameSize = typeLayout.alignup(offset + needRegSize, MipsCallingConvention.STACK_ALIGNMENT);
            fpOffset = frameSize - needRegSize;
            raOffset = fpOffset + MipsCallingConvention.WORD_SIZE;
        }

        return new FrameLayout(objects, slots, fpOffset, raOffset, frameSize,
                registers, savedRegisterOffsets);
    }
}
