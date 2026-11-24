
package midend.ir.instruction;

/**
 * 整数比较的若干谓词
 */
public enum ICmpPredicate {

    EQ("eq"),
    NE("ne"),

    UGT("ugt"),
    UGE("uge"),
    ULT("ult"),
    ULE("ule"),

    SGT("sgt"),
    SGE("sge"),
    SLT("slt"),
    SLE("sle");

    private final String text;

    ICmpPredicate(String text) {
        this.text = text;
    }

    public String getText() {
        return text;
    }
}
