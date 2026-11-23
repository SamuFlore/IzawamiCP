package backend.mips.instr;

/**
 * Directives: .global
 */
public class MipsGlobal implements MipsTextItem {
    private String name;

    /**
     * .global name
     */
    public MipsGlobal(String name) {
        this.name = name;
    }

    public String getName() {
        return name;
    }
}
