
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

    public ICmpPredicate negate() {
        return switch (this) {
            case EQ -> NE;
            case NE -> EQ;
            case UGT -> ULE;
            case UGE -> ULT;
            case ULT -> UGE;
            case ULE -> UGT;
            case SGT -> SLE;
            case SGE -> SLT;
            case SLT -> SGE;
            case SLE -> SGT;
        };
    }

    public ICmpPredicate swap() {
        return switch (this) {
            case EQ, NE -> this;
            case UGT -> ULT;
            case UGE -> ULE;
            case ULT -> UGT;
            case ULE -> UGE;
            case SGT -> SLT;
            case SGE -> SLE;
            case SLT -> SGT;
            case SLE -> SGE;
        };
    }
}
