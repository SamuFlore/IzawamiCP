package frontend.error;

public enum ErrorType {
    ILLEGAL_SYMBOL('a'),
    REDEFINED_IDENT('b'),
    UNDEFINED_IDENT('c'),
    PARAM_CNT_MISMATCH('d'),
    TYPE_MISMATCH('e'),
    VOID_BUT_RETURN('f'),
    MISSING_RETURN('g'),
    EDIT_CONST('h'),
    MISSING_SEMICN('i'), // ;
    MISSING_RPARENT('j'), // )
    MISSING_RBRACK('k'), // ]
    PRINTF_MISMATCH('l'),
    INVALID_BREAK_CONTINUE('m'),
    DUP_CASE_DEFAULT('n');

    private char code;

    ErrorType(char code) {
        this.code = code;
    }

    public char getCode() {
        return code;
    }
}
