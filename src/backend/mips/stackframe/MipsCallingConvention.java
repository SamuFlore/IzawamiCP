package backend.mips.stackframe;

import backend.mips.operand.MipsReg;

public final class MipsCallingConvention {
    /**
     * word 大小 4 字节
     */
    public static final int WORD_SIZE = 4;
    /**
     * a0 到 a3 寄存器传参
     */
    public static final int ARG_REGISTER_COUNT = 4;
    /**
     * 栈空间大小是 8 字节的整数倍
     */
    public static final int STACK_ALIGNMENT = 8;

    /**
     * 传参寄存器
     */
    private static final MipsReg[] ARG_REGS = {
            MipsReg.A0,
            MipsReg.A1,
            MipsReg.A2,
            MipsReg.A3
    };

    /**
     * 获取第 index 个参数对应的传参寄存器
     */
    public static MipsReg argRegister(int index) {
        return ARG_REGS[index];
    }

    /**
     * @param argCnt 参数数量
     * @return 函数调用时，需要预留多少字节用于传参
     */
    public static long outgoingArgSize(int argCnt) {
        return (long) Math.max(0, argCnt - ARG_REGISTER_COUNT) * WORD_SIZE;
    }

    /**
     * @param index 参数下标，>=4
     * @return 第 index 参数在栈空间的地址偏移量
     */
    public static long stackArgOffset(int index) {
        return (long) (index - ARG_REGISTER_COUNT) * WORD_SIZE;
    }
}
