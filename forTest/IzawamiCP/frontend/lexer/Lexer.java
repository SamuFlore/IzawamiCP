package frontend.lexer;

import frontend.error.ErrorHandler;
import frontend.error.ErrorType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class Lexer {
    private String src; // 源文件
    private ErrorHandler errorHandler;

    private List<Token> tokens;

    private int pos;

    private int line; // 行号从 1 开始

    // 关键字
    private static final Map<String, TokenType> KEYWORDS = new HashMap<>();
    static {
        KEYWORDS.put("main", TokenType.MAINTK);
        KEYWORDS.put("const", TokenType.CONSTTK);
        KEYWORDS.put("int", TokenType.INTTK);
        KEYWORDS.put("char", TokenType.CHARTK);
        KEYWORDS.put("void", TokenType.VOIDTK);
        KEYWORDS.put("static", TokenType.STATICTK);

        KEYWORDS.put("while", TokenType.WHILETK);
        KEYWORDS.put("break", TokenType.BREAKTK);
        KEYWORDS.put("continue", TokenType.CONTINUETK);

        KEYWORDS.put("switch", TokenType.SWITCHTK);
        KEYWORDS.put("case", TokenType.CASETK);
        KEYWORDS.put("default", TokenType.DEFAULTTK);

        KEYWORDS.put("if", TokenType.IFTK);
        KEYWORDS.put("else", TokenType.ELSETK);

        KEYWORDS.put("printf", TokenType.PRINTFTK);
        KEYWORDS.put("return", TokenType.RETURNTK);

        KEYWORDS.put("for", TokenType.FORTK);
        KEYWORDS.put("true", TokenType.BOOLCON);
        KEYWORDS.put("false", TokenType.BOOLCON);

        KEYWORDS.put("await",  TokenType.AWAITTK);
    }

    public Lexer(String src, ErrorHandler errorHandler) {
        this.src = src;
        this.errorHandler = errorHandler;

        this.tokens = new ArrayList<>();
        this.pos = 0;
        this.line = 1;
    }

    public List<Token> tokenize() {
        while (!isEnd()) {
            char c = curChar();

            if (Character.isWhitespace(c)) {
                skipWhitespace();
            }
            else if (isIdentStart(c)) {
                scanIdent();
            }
            else if (isDigit(c)) {
                scanIntConst();
            }
            else if (c == '\'') {
                scanCharConst();
            }
            else if (c == '"') {
                scanStringConst();
            }
            else if (c == '/') {
                scanSlash();
            }
            else if (c == '.') {
                scanEllipsis();
            }
            else {
                scanSymbol();
            }
        }
        return new ArrayList<>(tokens);
    }

    private void scanEllipsis() {
        int tokenline = line;
        goAhead();
        if (!isEnd() && curChar() == '.' && peekChar() == '.') {
            goAhead();
            goAhead();
            addToken(TokenType.ELLIPSIS, "...", tokenline);
        }
    }

    private boolean isEnd() {
        return pos >= src.length();
    }

    private char curChar() {
        return src.charAt(pos);
    }

    private char peekChar() {
        if (pos + 1 >= src.length()) {
            return '\0';
        }
        return src.charAt(pos + 1);
    }

    private void goAhead() {
        pos++;
    }

    private void addToken(TokenType tokenType, String content, int tokenline) {
        tokens.add(new Token(tokenType, content, tokenline));
    }

    private void skipWhitespace() {
        char c = curChar();
        if (c == '\n') {
            line++;
        }
        goAhead();
    }

    private boolean isAlphabet(char c) {
        return ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z'));
    }

    private boolean isDigit(char c) {
        return (c >= '0' && c <= '9');
    }

    private boolean isIdentStart(char c) {
        return isAlphabet(c) || c == '_';
    }

    private boolean isIdentPart(char c) {
        return isIdentStart(c) || isDigit(c);
    }

    private void scanIdent() {
        int start = pos;
        int tokenline = line;

        while (!isEnd() && isIdentPart(curChar())) {
            goAhead();
        }

        String content = src.substring(start, pos);

        TokenType tokenType = KEYWORDS.getOrDefault(content, TokenType.IDENFR);

        addToken(tokenType, content, tokenline);
    }

    private void scanIntConst() {
        int start = pos;
        int tokenline = line;

        while (!isEnd() && isDigit(curChar())) {
            goAhead();
        }

        String content = src.substring(start, pos);

        addToken(TokenType.INTCON, content, tokenline);
    }

    private void scanCharConst() {
        int start = pos;
        int tokenline = line;

        goAhead(); // 跳过单引号

        if (!isEnd()) {
            if (curChar() == '\\') {
                goAhead(); // 跳过 \
                if (!isEnd()) {
                    goAhead();
                }
            }
            else {
                goAhead();
            }
        }
        if (!isEnd() && curChar() == '\'') {
            goAhead(); // 跳过单引号
        }

        String content = src.substring(start, pos);
        addToken(TokenType.CHARCON, content, tokenline);
    }

    private void scanStringConst() {
        int start = pos;
        int tokenline = line;

        goAhead(); // 跳过双引号

        while (!isEnd() && curChar() != '"') {
            if (curChar() == '\n') {
                line++;
            }
            goAhead();
        }
        if (!isEnd()) {
            goAhead(); // 跳过双引号
        }

        String content = src.substring(start, pos);
        addToken(TokenType.STRCON, content, tokenline);
    }

    private void scanSlash() {
        int tokenline = line;

        if (peekChar() == '/') { // 读到双斜杠注释，无换行
            goAhead();
            goAhead();
            while (!isEnd() && curChar() != '\n') {
                goAhead();
            }
            return;
        }
        else if (peekChar() == '*') { // 读到注释块，可能有换行
            goAhead();
            goAhead();
            while (!isEnd()) {
                if (curChar() == '*' && peekChar() == '/') {
                    goAhead();
                    goAhead();
                    return;
                }
                if (curChar() == '\n') {
                    line++;
                }
                goAhead();
            }

        }
        else { // 一般除号
            goAhead();
            addToken(TokenType.DIV, "/", tokenline);
        }
    }

    private void scanSymbol() {
        int tokenline = line;
        char c = curChar();

        switch(c) {
            case '+':
                goAhead();
                addToken(TokenType.PLUS, "+", tokenline);
                break;

            case '~':
                goAhead();
                if (!isEnd() && curChar() == '=') {
                    goAhead();
                    addToken(TokenType.BNEQ, "~=", tokenline);
                }
                else {
                    addToken(TokenType.BNOT, "~", tokenline);
                }
                break;

            case '-':
                goAhead();
                addToken(TokenType.MINU, "-", tokenline);
                break;

            case '*':
                goAhead();
                addToken(TokenType.MULT, "*", tokenline);
                break;

            case '%':
                goAhead();
                addToken(TokenType.MOD, "%", tokenline);
                break;

            case ';':
                goAhead();
                addToken(TokenType.SEMICN, ";", tokenline);
                break;

            case ',':
                goAhead();
                addToken(TokenType.COMMA, ",", tokenline);
                break;

            case ':':
                goAhead();
                addToken(TokenType.COLON, ":", tokenline);
                break;

            case '(':
                goAhead();
                addToken(TokenType.LPARENT, "(", tokenline);
                break;

            case ')':
                goAhead();
                addToken(TokenType.RPARENT, ")", tokenline);
                break;

            case '[':
                goAhead();
                addToken(TokenType.LBRACK, "[", tokenline);
                break;

            case ']':
                goAhead();
                addToken(TokenType.RBRACK, "]", tokenline);
                break;

            case '{':
                goAhead();
                addToken(TokenType.LBRACE, "{", tokenline);
                break;

            case '}':
                goAhead();
                addToken(TokenType.RBRACE, "}", tokenline);
                break;

            case '!':
                goAhead();

                if (!isEnd() && curChar() == '=') {
                    goAhead();
                    addToken(TokenType.NEQ, "!=", tokenline);
                } else {
                    addToken(TokenType.NOT, "!", tokenline);
                }
                break;

            case '=':
                goAhead();

                if (!isEnd() && curChar() == '=') {
                    goAhead();
                    addToken(TokenType.EQL, "==", tokenline);
                } else {
                    addToken(TokenType.ASSIGN, "=", tokenline);
                }
                break;

            case '<':
                goAhead();

                if (!isEnd() && curChar() == '=') {
                    goAhead();
                    addToken(TokenType.LEQ, "<=", tokenline);
                } else {
                    addToken(TokenType.LSS, "<", tokenline);
                }
                break;

            case '>':
                goAhead();

                if (!isEnd() && curChar() == '=') {
                    goAhead();
                    addToken(TokenType.GEQ, ">=", tokenline);
                } else {
                    addToken(TokenType.GRE, ">", tokenline);
                }
                break;

            case '&':
                scanAnd(tokenline);
                break;

            case '|':
                scanOr(tokenline);
                break;

            default:
                // 防止 Lexer 卡死
                goAhead();
                break;
        }
    }

    private void scanAnd(int tokenline) {
        goAhead(); // 跳过 &
        if (!isEnd() && curChar() == '&') {
            goAhead();
            addToken(TokenType.AND, "&&", tokenline);
        }
        else {
            errorHandler.addError(tokenline, ErrorType.ILLEGAL_SYMBOL); // a 类错误
            addToken(TokenType.AND, "&", tokenline); // 作为 && 处理
        }

    }

    private void scanOr(int tokenline) {
        goAhead(); // 跳过 |
        if (!isEnd() && curChar() == '|') {
            goAhead();
            addToken(TokenType.OR, "||", tokenline);
        }
        else {
            errorHandler.addError(tokenline, ErrorType.ILLEGAL_SYMBOL);
            addToken(TokenType.OR, "|", tokenline);
        }
    }
}
