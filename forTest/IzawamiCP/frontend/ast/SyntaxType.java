package frontend.ast;

public enum SyntaxType {
    COMP_UNIT("CompUnit"),

    DECL("Decl"),
    CONST_DECL("ConstDecl"),
    B_TYPE("BType"),
    CONST_DEF("ConstDef"),
    CONST_INIT_VAL("ConstInitVal"),

    VAR_DECL("VarDecl"),
    VAR_DEF("VarDef"),
    INIT_VAL("InitVal"),

    FUNC_DEF("FuncDef"),
    MAIN_FUNC_DEF("MainFuncDef"),
    FUNC_TYPE("FuncType"),
    FUNC_F_PARAMS("FuncFParams"),
    FUNC_F_PARAM("FuncFParam"),

    BLOCK("Block"),
    BLOCK_ITEM("BlockItem"),
    STMT("Stmt"),
    CASE_STMT("CaseStmt"),

    EXP("Exp"),
    COND("Cond"),
    L_VAL("LVal"),
    PRIMARY_EXP("PrimaryExp"),
    NUMBER("Number"),
    UNARY_EXP("UnaryExp"),
    UNARY_OP("UnaryOp"),
    FUNC_R_PARAMS("FuncRParams"),

    MUL_EXP("MulExp"),
    ADD_EXP("AddExp"),
    REL_EXP("RelExp"),
    EQ_EXP("EqExp"),
    L_AND_EXP("LAndExp"),
    L_OR_EXP("LOrExp"),

    FOR_STMT("ForStmt"),
    FOR_ASSIGN_LIST("ForAssignList"),

    CONST_EXP("ConstExp");

    private String name;

    SyntaxType(String name) {
        this.name = name;
    }

    public String getName() {
        return this.name;
    }

    // 在文法中出现（除了<BlockItem>, <Decl>, <BType> 之外）的语法分析成分分析结束前，
    // 另起一行输出当前语法成分的名字，形如“<Stmt>”
    // （注：未要求输出的语法成分仍需要进行分析，但无需输出）
    public boolean shouldPrint() {
        return this != DECL
                && this != B_TYPE
                && this != BLOCK_ITEM;
    }
}
