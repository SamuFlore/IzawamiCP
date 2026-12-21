package config;

/**
 * 编译器优化开关配置
 *
 * <p>考场推荐用法：
 * <ol>
 *   <li>默认保持 {@code PROFILE = OptimProfile.FULL}（全部优化开启）；</li>
 *   <li>加完新指令若遇到疑似优化引起的 WA/RE，先将 {@code PROFILE} 切到 {@code OptimProfile.SAFE_CORE}
 *       （仅保留与新语法/新 BinaryOp 零耦合的安全底座：Mem2Reg + SimplifyCFG + DCE + 寄存器分配 +
 *       常量算术 + MIPS 生成/窥孔，既安全又不 TLE）：
 *       <ul>
 *         <li>切到 {@code SAFE_CORE} 仍 WA：说明是前端或 IR 生成本身的 Bug；</li>
 *         <li>切到 {@code SAFE_CORE} 变 AC：切回 {@code FULL} 后逐个/二分关闭第 2、3 层单个 Pass 定位。</li>
 *       </ul>
 *   </li>
 *   <li>{@code OptimProfile.OFF} 仅用于小样例 O0 对拍，不要用于大题提交（容易 TLE）。</li>
 * </ol>
 */
public final class CPConfig {

    public enum OptimProfile {
        /** 全量优化（第 1 + 2 + 3 层全开）。 */
        FULL,
        /** 安全底座（仅第 1 层：Mem2Reg、SimplifyCFG、DCE、寄存器分配、常量算术、MIPS 基础生成与窥孔）。 */
        SAFE_CORE,
        /** 关闭所有优化（纯 O0）。 */
        OFF
    }

    /** 全局优化档位（考场一键切换入口，也可通过 -Doptim.profile=FULL|SAFE_CORE|OFF 覆盖）。 */
    public static final OptimProfile PROFILE = profile("optim.profile", OptimProfile.FULL);

    /** 总开关（PROFILE != OFF 时为 true）。 */
    public static final boolean ENABLE_ALL_OPTIM = flag("optim.all", PROFILE != OptimProfile.OFF);

    /** 是否输出优化前后的 LLVM IR（llvm_ir_before.txt 与 llvm_ir_after.txt）。 */
    public static final boolean OUTPUT_IR = flag("optim.outputIr", true);

    // ======================== 分层开关（Tier 1 / 2 / 3） ========================

    /** 第 1 层：安全底座（与新语法/新 BinaryOp 零耦合，防 TLE 核心，通常永远保持 true）。 */
    public static final boolean ENABLE_SAFE_CORE = ENABLE_ALL_OPTIM && flag("optim.safeCore", true);

    /** 第 2 层：标准保守优化（对未知 BinaryOp 保守跳过，不新增 Instruction 子类时默认安全）。 */
    public static final boolean ENABLE_STANDARD_OPTIM =
            ENABLE_SAFE_CORE && flag("optim.standard", PROFILE == OptimProfile.FULL);

    /** 第 3 层：激进循环变换（计数循环闭式化、循环展开、强度削弱；疑似循环误优化时优先关闭本层）。 */
    public static final boolean ENABLE_AGGRESSIVE_LOOP_OPTIM =
            ENABLE_STANDARD_OPTIM && flag("optim.aggressiveLoops", PROFILE == OptimProfile.FULL);

    // ======================== 阶段总开关 ========================

    /** 中端 LLVM IR 优化总开关（控制是否进入 IROptimizer；兼容 -Doptim.ir=false）。 */
    public static final boolean ENABLE_IR_OPTIM = ENABLE_SAFE_CORE && flag("optim.ir", true);

    /** 后端 MIPS 代码生成期优化总开关（省略 $fp、叶子省 $ra、精简 $s 保存等；兼容 -Doptim.mips.gen=false）。 */
    public static final boolean ENABLE_MIPS_GEN_OPTIM = ENABLE_SAFE_CORE && flag("optim.mips.gen", true);

    /** 后端 MIPS 窥孔优化总开关（冗余 move、相邻 sw/lw 转发、顺序 j 消除、分支取反；兼容 -Doptim.mips=false）。 */
    public static final boolean ENABLE_MIPS_OPTIM = ENABLE_SAFE_CORE && flag("optim.mips", true);

    // ======================== 中端第 1 层：安全底座 Pass ========================

    /** 删除不可达基本块（RemoveUnreachableBlocks）。 */
    public static final boolean ENABLE_REMOVE_UNREACHABLE =
            ENABLE_IR_OPTIM && flag("optim.removeUnreachable", true);

    /** 局部标量转 SSA（Mem2Reg）：消除栈读写的最核心加速 Pass，与新指令无关。 */
    public static final boolean ENABLE_MEM2REG =
            ENABLE_IR_OPTIM && flag("optim.mem2reg", true);

    /** 基础控制流化简（SimplifyCFG：常量分支折叠、合并单入单出块、删空块）。 */
    public static final boolean ENABLE_SIMPLIFY_CFG =
            ENABLE_IR_OPTIM && flag("optim.simplifyCFG", true);

    /** 死代码删除（DCE）：依赖 FunctionEffects，纯运算未使用时删除。 */
    public static final boolean ENABLE_DCE =
            ENABLE_IR_OPTIM && flag("optim.dce", true);

    // ======================== 中端第 2 层：标准保守优化 Pass ========================

    /** 常量折叠与代数化简（ConstantFold）。 */
    public static final boolean ENABLE_CONSTANT_FOLD =
            ENABLE_IR_OPTIM && ENABLE_STANDARD_OPTIM && flag("optim.constantFold", true);

    /** 布尔比较化简（ConstantFold）：消除 icmp(zext i1 -> i32, C) 冗余序列。 */
    public static final boolean ENABLE_BOOL_COMPARE =
            ENABLE_CONSTANT_FOLD && flag("optim.boolCompare", true);

    /** 同值 Phi 空块消除（SimplifyCFG）：允许在各 Phi 输入相同时删掉重叠前驱的空块。 */
    public static final boolean ENABLE_SAME_PHI_CFG =
            ENABLE_SIMPLIFY_CFG && ENABLE_STANDARD_OPTIM && flag("optim.samePhiCFG", true);

    /** 全局变量局部化（Global2Local）：仅在非递归 main 中直接读写的全局标量提升为局部 Alloca。 */
    public static final boolean ENABLE_GLOBAL_TO_LOCAL =
            ENABLE_MEM2REG && ENABLE_STANDARD_OPTIM && flag("optim.globalToLocal", true);

    /** 内存优化总开关（MemoryOptimization）：只读全局标量折叠 + 块内 Load/Store 转发。 */
    public static final boolean ENABLE_MEMORY_OPTIM =
            ENABLE_IR_OPTIM && ENABLE_STANDARD_OPTIM && flag("optim.memory", true);

    /** 对象级内存优化（MemoryOptimization）：只读全局数组常量下标折叠 + 未读未逃逸对象 DSE。 */
    public static final boolean ENABLE_OBJECT_MEMORY =
            ENABLE_MEMORY_OPTIM && flag("optim.objectMemory", true);

    /** 表达式重结合（Reassociation）：同块单用加减链展开、连续常数乘法合并与冗余 cast 消除。 */
    public static final boolean ENABLE_REASSOCIATION =
            ENABLE_IR_OPTIM && ENABLE_STANDARD_OPTIM && flag("optim.reassoc", true);

    /** 稀疏条件常量传播（SCCP）：沿可执行控制流边做格上常量传播。 */
    public static final boolean ENABLE_SCCP =
            ENABLE_IR_OPTIM && ENABLE_STANDARD_OPTIM && flag("optim.sccp", true);

    /** 全局公共子表达式消除（GVN）。 */
    public static final boolean ENABLE_GVN =
            ENABLE_IR_OPTIM && ENABLE_STANDARD_OPTIM && flag("optim.gvn", true);

    /** 循环不变量外提（LICM）。 */
    public static final boolean ENABLE_LICM =
            ENABLE_IR_OPTIM && ENABLE_STANDARD_OPTIM && flag("optim.licm", true);

    /** 小函数内联（FunctionInliner）。 */
    public static final boolean ENABLE_FUNCTION_INLINER =
            ENABLE_IR_OPTIM && ENABLE_STANDARD_OPTIM && flag("optim.inliner", true);

    /** 不可达死函数删除（DeadFunctionElimination）。 */
    public static final boolean ENABLE_DEAD_FUNCTION_ELIM =
            ENABLE_IR_OPTIM && ENABLE_STANDARD_OPTIM && flag("optim.dfe", true);

    // ======================== 中端第 3 层：激进循环变换 Pass ========================

    /** 计数循环化简（SimplifyCountedLoops）：消除有限无副作用两块计数循环并直接算常量行程出口值。 */
    public static final boolean ENABLE_COUNTED_LOOPS =
            ENABLE_IR_OPTIM && ENABLE_AGGRESSIVE_LOOP_OPTIM && flag("optim.countedLoops", true);

    /** 符号（动态）行程闭式化（SimplifyCountedLoops）：动态上界单位步长循环用无分支三角数公式求出口值。 */
    public static final boolean ENABLE_SYMBOLIC_COUNTED_LOOPS =
            ENABLE_COUNTED_LOOPS && flag("optim.symbolicCountedLoops", true);

    /** 小循环完全展开（LoopUnroll）。 */
    public static final boolean ENABLE_LOOP_UNROLL =
            ENABLE_IR_OPTIM && ENABLE_AGGRESSIVE_LOOP_OPTIM && flag("optim.loopUnroll", true);

    /** 归纳变量乘法/GEP 强度削弱（StrengthReduction）。 */
    public static final boolean ENABLE_STRENGTH_REDUCTION =
            ENABLE_IR_OPTIM && ENABLE_AGGRESSIVE_LOOP_OPTIM && flag("optim.strengthReduction", true);

    // ======================== 后端第 1 层：安全底座 ========================

    /** 全局图着色寄存器分配（RegisterAllocator：T4-T8、S0-S7）；关闭后退回全栈槽读写。 */
    public static final boolean ENABLE_REG_ALLOC =
            ENABLE_MIPS_GEN_OPTIM && flag("optim.regAlloc", true);

    /** 常量乘除法优化（ConstArithmetic：移位乘法与 Magic Number 除法/取余）。 */
    public static final boolean ENABLE_CONST_ARITH =
            ENABLE_MIPS_GEN_OPTIM && flag("optim.constArith", true);

    /** ICmp 与 Branch 条件分支融合（MipsFunctionGenerator.canFuseCompare）。 */
    public static final boolean ENABLE_BRANCH_FUSION =
            ENABLE_MIPS_GEN_OPTIM && flag("optim.branchFusion", true);

    /** GEP 常量偏移合并与 2 的幂移位寻址（MipsInstructionGenerator.genGEPOptimized）。 */
    public static final boolean ENABLE_GEP_OPTIM =
            ENABLE_MIPS_GEN_OPTIM && flag("optim.gep", true);

    // ======================== 后端第 2 层：进阶指令选择与布局 ========================

    /**
     * MIPS 立即数选择与局部地址/常量优化：
     * ADD 交换左侧常量、SLTI/SLTIU/XORI、原生零分支（bltz/bgez/bgtz/blez）、
     * 双移位乘法、热循环大常量寄存器缓存、相邻 GEP+Load/Store 固定偏移融合。
     */
    public static final boolean ENABLE_MIPS_IMMEDIATES =
            ENABLE_MIPS_GEN_OPTIM && ENABLE_STANDARD_OPTIM && flag("optim.mips.immediates", true);

    /** MIPS 基本块重排（MipsBlockLayout）：按自然循环深度合并热边减少无条件跳转。 */
    public static final boolean ENABLE_MIPS_LAYOUT =
            ENABLE_MIPS_GEN_OPTIM && ENABLE_STANDARD_OPTIM && flag("optim.mips.layout", true);

    private static boolean flag(String property, boolean defaultValue) {
        String value = System.getProperty(property);
        return value == null ? defaultValue : Boolean.parseBoolean(value);
    }

    private static OptimProfile profile(String property, OptimProfile defaultProfile) {
        String value = System.getProperty(property);
        if (value == null || value.isBlank()) {
            return defaultProfile;
        }
        return OptimProfile.valueOf(value.trim().toUpperCase());
    }

    private CPConfig() {}
}
