package frontend.ast.token;

import frontend.ast.Node;
import frontend.lexer.Token;

// 叶子节点（终结符）
public class TokenNode extends Node {
    private Token token;

    public TokenNode(Token token) {
        super();
        this.token = token;
    }

    public Token getToken() {
        return token;
    }
}
