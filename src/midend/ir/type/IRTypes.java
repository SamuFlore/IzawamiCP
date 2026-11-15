package midend.ir.type;

/**
 * 这是全局类型定义
 */
public final class IRTypes {
    /**
     * boolean
     */
    public static final IntegerType I1 = new IntegerType(1);
    /**
     * char
     */
    public static final IntegerType I8 = new IntegerType(8);
    /**
     * int
     */
    public static final IntegerType I32 = new IntegerType(32);
    /**
     * void
     */
    public static final VoidType VOID = VoidType.getInstance();
    /**
     * label
     */
    public static final LabelType LABEL = LabelType.getInstance();

    public IRTypes() {}
}
