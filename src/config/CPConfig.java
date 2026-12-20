package config;

/**
 * 编译器优化开关配置
 */
public final class CPConfig {
    /** 总开关 */
    public static final boolean ENABLE_ALL_OPTIM = true;

    /** 是否输出优化前后的 LLVM IR（llvm_ir_before.txt 与 llvm_ir_after.txt）。 */
    public static final boolean OUTPUT_IR = true;

    
    /**
     * 中端 LLVM IR 优化总开关
     * 开启后执行：Mem2Reg、不可达块删除、ConstantFold、SimplifyCFG、GVN、块内内存转发、
     * DCE、LICM、小循环完全展开（LoopUnroll）、归纳变量/GEP 强度削弱（StrengthReduction）、
     * 函数内联（FunctionInliner）、死函数删除（DeadFunctionElimination）及下方中端细粒度子优化。
     */
    public static final boolean ENABLE_IR_OPTIM = ENABLE_ALL_OPTIM && true;

    /**
     * 后端 MIPS 代码生成期优化总开关
     * 直接控制：省略 $fp、叶子函数省略 $ra、精简 $s 保存、跳过未使用形参/返回值拷贝、
     * ICmp 与 Branch 分支融合、常数乘除法与 Magic Number 化简（ConstArithmetic）、
     * ADDIU 立即数加减、GEP 直接寄存器运算；同时作为下方三个后端生成子开关的前置总开关。
     */
    public static final boolean ENABLE_MIPS_GEN_OPTIM = ENABLE_ALL_OPTIM && true;

    /**
     * 后端 MIPS 窥孔优化总开关
     * 包含：删除冗余 move、相邻 sw/lw 内存转发、消除跳向紧邻下一标签的无条件 j、
     * 条件分支取反以消去紧随其后的无条件 j。
     */
    public static final boolean ENABLE_MIPS_OPTIM = ENABLE_ALL_OPTIM && true;

    // ======================== 中端细粒度子开关（需 ENABLE_IR_OPTIM 为 true） ========================

    /** 全局变量局部化（Global2Local）：将仅在非递归 main 中直接读写的全局标量提升为局部 Alloca 交由 Mem2Reg 转 SSA。 */
    public static final boolean ENABLE_GLOBAL_TO_LOCAL = ENABLE_IR_OPTIM && true;

    /** 对象级内存优化（MemoryOptimization）：只读全局数组常量下标折叠 + 未被读取且未逃逸的全局/局部 Alloca 死存储消除（DSE）。 */
    public static final boolean ENABLE_OBJECT_MEMORY = ENABLE_IR_OPTIM && true;

    /** 表达式重结合（Reassociation）：同块单用加减链展开与连续常数乘法合并，配合常数折叠与强度削弱。 */
    public static final boolean ENABLE_REASSOCIATION = ENABLE_IR_OPTIM && true;

    /** 稀疏条件常量传播（SCCP）：沿可执行控制流边做格上常量传播，消除常量条件分支与循环常量 Phi。 */
    public static final boolean ENABLE_SCCP = ENABLE_IR_OPTIM && true;

    /** 布尔比较化简（ConstantFold）：消除 icmp(zext i1 -> i32, C) 冗余序列，激活零分支融合、EQ/NE 融合与 LoopUnroll。 */
    public static final boolean ENABLE_BOOL_COMPARE = ENABLE_IR_OPTIM && true;

    /** 同值 Phi 空块消除（SimplifyCFG）：当前驱与目标前驱重叠但各 Phi 对应输入值相等时，安全删除仅含无条件跳转的空块。 */
    public static final boolean ENABLE_SAME_PHI_CFG = ENABLE_IR_OPTIM && true;

    /** 计数循环化简（SimplifyCountedLoops）：删除可证明有限且无副作用的两块计数循环，并用仿射/几何/交替公式直接计算常量行程出口值。 */
    public static final boolean ENABLE_COUNTED_LOOPS = ENABLE_IR_OPTIM && true;

    /** 符号（动态）行程闭式化（SimplifyCountedLoops）：对动态上界单位步长循环（<、>、!= 及带极值守卫的 <=、>=）用无分支模 2^32 三角数公式求出口值。 */
    public static final boolean ENABLE_SYMBOLIC_COUNTED_LOOPS = ENABLE_COUNTED_LOOPS && true;

    // ======================== 后端细粒度子开关（需 ENABLE_MIPS_GEN_OPTIM 为 true） ========================

    /** 全局寄存器分配（RegisterAllocator）：基于活跃变量分析与循环深度加权的图着色寄存器分配（T4-T8、S0-S7）；关闭后退回全栈槽读写。 */
    public static final boolean ENABLE_REG_ALLOC = ENABLE_MIPS_GEN_OPTIM && true;

    /**
     * MIPS 立即数选择与局部地址/常量优化（MipsInstructionGenerator / MipsFunctionGenerator / ConstArithmetic）：
     * ADD 交换左侧常量、SLTI/SLTIU/XORI、原生有符号零分支（bltz/bgez/bgtz/blez）、
     * 正常量 2^n ± 2^m 双移位乘法、热循环大常量寄存器缓存、相邻 GEP+Load/Store 固定偏移融合。
     */
    public static final boolean ENABLE_MIPS_IMMEDIATES = ENABLE_MIPS_GEN_OPTIM && true;

    /** MIPS 基本块重排（MipsBlockLayout）：按自然循环深度优先合并循环回边与循环内单侧 if 直通边，减少热路径无条件跳转 j。 */
    public static final boolean ENABLE_MIPS_LAYOUT = ENABLE_MIPS_GEN_OPTIM && true;

    private CPConfig() {}
}
