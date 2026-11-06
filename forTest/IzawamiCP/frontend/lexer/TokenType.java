package frontend.lexer;

public enum TokenType {
    // 标识符
    IDENFR,
    // 数字常量
    INTCON,
    // 字符串常量
    STRCON,
    // 字符常量
    CHARCON,

    // main
    MAINTK,

    // const
    CONSTTK,
    // int
    INTTK,
    // char
    CHARTK,
    // void
    VOIDTK,
    // static
    STATICTK,

    // while
    WHILETK,
    // break
    BREAKTK,
    // continue
    CONTINUETK,

    // case
    CASETK,
    // default
    DEFAULTTK,
    // switch
    SWITCHTK,

    // if
    IFTK,
    // else
    ELSETK,

    // !
    NOT,
    // &&
    AND,
    // ||
    OR,

    // printf()
    PRINTFTK,
    // return
    RETURNTK,

    // for
    FORTK,

    // +
    PLUS,
    // -
    MINU,
    // *
    MULT,
    // /
    DIV,
    // %
    MOD,

    // <
    LSS,
    // <=
    LEQ,
    // >
    GRE,
    // >=
    GEQ,
    // ==
    EQL,
    // !=
    NEQ,
    // =
    ASSIGN,

    // ~
    BNOT,
    // ~=
    BNEQ,

    // t / f
    BOOLCON,

    // ...
    ELLIPSIS,

    // await
    AWAITTK,

    // ;
    SEMICN,
    // ,
    COMMA,
    // colon
    COLON,

    // (
    LPARENT,
    // )
    RPARENT,
    // [
    LBRACK,
    // ]
    RBRACK,
    // {
    LBRACE,
    // }
    RBRACE,

    // EOF
    EOF,
    // error
    ERROR;

}
