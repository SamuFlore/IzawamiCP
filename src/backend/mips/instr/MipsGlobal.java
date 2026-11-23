package backend.mips.instr;

/**
 * Directives: .globl
 */
public class MipsGlobal implements MipsTextItem {
    private String name;

    /**
     * .globl name
     */
    public MipsGlobal(String name) {
        this.name = name;
    }

    public String getName() {
        return name;
    }
}
