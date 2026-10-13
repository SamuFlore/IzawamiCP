package frontend.parser;

import frontend.ast.Node;
import frontend.ast.NonTerminalNode;
import frontend.ast.SyntaxType;
import frontend.ast.token.TokenNode;
import frontend.lexer.Token;
import frontend.lexer.TokenType;

import java.util.ArrayList;
import java.util.List;


public class ParserOutput {
    public static List<String> generateOutput(Node root) {
        List<String> output = new ArrayList<>();
        visit(root, output);
        return output;
    }

    // 后序遍历
    private static void visit(Node node, List<String> output) {
        // 子节点
        for (Node child: node.getChildren()) {
            visit(child, output);
        }

        // 终结符
        if (node instanceof TokenNode) {
            Token token = ((TokenNode) node).getToken();
            if (token.getType() != TokenType.EOF && token.getType() != TokenType.ERROR) {
                output.add(token.toString());
            }
        }

        // 非终结符
        else if (node instanceof NonTerminalNode) {
            SyntaxType syntaxType = ((NonTerminalNode) node).getSyntaxType();
            if (syntaxType.shouldPrint()) {
                output.add("<" + syntaxType.getName() + ">");
            }
        }
    }
}
