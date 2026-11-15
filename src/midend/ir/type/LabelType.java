package midend.ir.type;

public class LabelType extends IRType {
    private static final LabelType INSTANCE = new LabelType();
    private LabelType() {}

    public static LabelType getInstance() {
        return INSTANCE;
    }

    @Override
    public String toString() {
        return "label";
    }
}
