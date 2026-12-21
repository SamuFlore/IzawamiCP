package backend.mips.instruction;

public enum MipsOpcode {
    // 算术
    ADDU("addu"),
    ADDIU("addiu"),
    SUBU("subu"),
    MUL("mul"),
    MULT("mult"),
    MULTU("multu"),
    DIV("div"),
    DIVU("divu"),
    MFLO("mflo"),
    MFHI("mfhi"),

    // 逻辑
    AND("and"),
    ANDI("andi"),
    OR("or"),
    ORI("ori"),
    XOR("xor"),
    XORI("xori"),
    NOR("nor"),

    // 移位
    SLL("sll"),
    SRL("srl"),
    SRA("sra"),
    SLLV("sllv"),
    SRLV("srlv"),
    SRAV("srav"),

    // 比较
    SLT("slt"),
    SLTU("sltu"),
    SLTI("slti"),
    SLTIU("sltiu"),

    // 内存访问
    LW("lw"),
    SW("sw"),
    LB("lb"),
    LBU("lbu"),
    SB("sb"),
    LH("lh"),
    LHU("lhu"),
    SH("sh"),

    // 跳转和分支
    BEQ("beq"),
    BNE("bne"),
    BLTZ("bltz"),
    BGEZ("bgez"),
    BGTZ("bgtz"),
    BLEZ("blez"),
    J("j"),
    JAL("jal"),
    JR("jr"),

    // 立即数和地址
    LUI("lui"),

    // 系统调用
    SYSCALL("syscall"),
    NOP("nop"),

    // 伪指令
    LI("li"),
    LA("la"),
    MOVE("move");

    private final String name;

    MipsOpcode(String name) {
        this.name = name;
    }

    public String getName() {
        return name;
    }
}
