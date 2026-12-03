package config;

/**
 * 优化设置
 */
public final class CPConfig {
    // 中间代码
    public static final boolean ENABLE_IR_OPTIM = true;

    // MIPS 生成时
    public static final boolean ENABLE_MIPS_GEN_OPTIM = true;

    // MIPS
    public static final boolean ENABLE_MIPS_OPTIM = true;

    // 输出中间代码？
    public static final boolean OUTPUT_IR = true;

    private CPConfig() {}
}
