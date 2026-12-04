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

    public static final boolean ENABLE_REASSOCIATION =
            Boolean.parseBoolean(System.getProperty("optim.reassoc", "true"));

    public static final boolean ENABLE_SCCP =
            Boolean.parseBoolean(System.getProperty("optim.sccp", "true"));

    private CPConfig() {}
}
