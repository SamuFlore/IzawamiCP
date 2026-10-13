package frontend.parser;

import frontend.lexer.Token;
import frontend.lexer.TokenType;

import java.util.ArrayList;
import java.util.List;

public class TokenStream {
    private List<Token> tokens;
    private int pos;

    public TokenStream(List<Token> tokens) {
        this.tokens = new ArrayList<Token>(tokens);
        this.pos = 0;

        if (this.tokens.isEmpty()
                || this.tokens.get(this.tokens.size() - 1).getType() != TokenType.EOF) {
            int lastLineNo = this.tokens.isEmpty() ? 1 : this.tokens.get(this.tokens.size() - 1).getLine();

            this.tokens.add(new Token(TokenType.EOF, "", lastLineNo));
        }
    }

    public Token peek(int offset) {
        int target = Math.min(this.pos + offset, tokens.size() - 1);
        return tokens.get(target);
    }

    public boolean check(TokenType type) {
        return peek(0).getType() == type;
    }

    public boolean isEnd() {
        return check(TokenType.EOF);
    }

    public Token consume() {
        if (isEnd()) {
            throw new IllegalStateException("Cannot consume end of file");
        }
        return tokens.get(pos++);
    }

    // 匹配则消费
    public boolean match(TokenType type) {
        if (!isEnd() && check(type)) {
            consume();
            return true;
        }
        return false;
    }

    public int prevLine() {
        if (pos == 0) {
            return peek(0).getLine();
        }
        return tokens.get(pos - 1).getLine();
    }
}
