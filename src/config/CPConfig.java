package config;

/**
 * 优化设置
 */
public final class CPConfig {
    // 中间代码
    public static final boolean ENABLE_IR_OPTIM =
            Boolean.parseBoolean(
                    System.getProperty("optim.ir", "true")
            );

    // MIPS 生成时
    public static final boolean ENABLE_MIPS_GEN_OPTIM =
            Boolean.parseBoolean(
                    System.getProperty("optim.mips.gen", "true")
            );

    // MIPS
    public static final boolean ENABLE_MIPS_OPTIM =
            Boolean.parseBoolean(
                    System.getProperty("optim.mips", "true")
            );

    // 输出中间代码？
    public static final boolean OUTPUT_IR = true;
    // 开启寄存器分配优化？
    public static final boolean ENABLE_REG_ALLOC =
            Boolean.parseBoolean(
                    System.getProperty("optim.regalloc", Boolean.toString(ENABLE_MIPS_GEN_OPTIM))
            );

    // 代数重结合
    public static final boolean ENABLE_REASSOCIATION =
            Boolean.parseBoolean(System.getProperty("optim.reassoc", "true"));

    // 常量传播
    public static final boolean ENABLE_SCCP =
            Boolean.parseBoolean(System.getProperty("optim.sccp", "true"));

    //
    public static final boolean ENABLE_BOOL_COMPARE =
            Boolean.parseBoolean(System.getProperty("optim.boolCompare", "true"));

    public static final boolean ENABLE_COUNTED_LOOPS =
            Boolean.parseBoolean(System.getProperty("optim.countedLoops", "true"));

    public static final boolean ENABLE_SYMBOLIC_COUNTED_LOOPS =
            Boolean.parseBoolean(System.getProperty("optim.symbolicCountedLoops", "true"));

    public static final boolean ENABLE_GLOBAL_TO_LOCAL =
            Boolean.parseBoolean(System.getProperty("optim.globalToLocal", "true"));

    public static final boolean ENABLE_OBJECT_MEMORY =
            Boolean.parseBoolean(System.getProperty("optim.objectMemory", "true"));

    public static final boolean ENABLE_SAME_PHI_CFG =
            Boolean.parseBoolean(System.getProperty("optim.samePhiCFG", "true"));

    public static final boolean ENABLE_MIPS_IMMEDIATES = ENABLE_MIPS_GEN_OPTIM
            && Boolean.parseBoolean(System.getProperty("optim.mips.immediates", "true"));

    public static final boolean ENABLE_MIPS_LAYOUT = ENABLE_MIPS_GEN_OPTIM
            && Boolean.parseBoolean(System.getProperty("optim.mips.layout", "true"));

    private CPConfig() {}
}
