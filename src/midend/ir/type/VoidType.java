package midend.ir.type;

public class VoidType extends IRType {

    private static final VoidType INSTANCE = new VoidType();

    private VoidType() {}

    /**
     *
     * @return 编译器中只有一个 void 实例
     */
    public static VoidType getInstance() {
        return INSTANCE;
    }

    @Override
    public String toString() {
        return "void";
    }
}
