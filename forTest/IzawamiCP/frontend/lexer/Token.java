package frontend.lexer;

public class Token {
    private TokenType type;
    private String content;
    private int line; // 行号

    public Token(TokenType type, String content, int line) {
        this.type = type;
        this.content = content;
        this.line = line;
    }

    public TokenType getType() {
        return type;
    }

    public String getContent() {
        return content;
    }

    public int getLine() {
        return line;
    }

    @Override
    public String toString() {
        return type + " " + content;
    }
}
