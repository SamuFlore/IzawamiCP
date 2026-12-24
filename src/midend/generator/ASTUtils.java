package midend.generator;

import frontend.ast.Node;
import frontend.ast.token.TokenNode;
import frontend.lexer.Token;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.Function;

public final class ASTUtils {
    private ASTUtils() {}

    public static <T extends Node> T findChild(Node node, Class<T> type) {
        for (Node child : node.getChildren()) {
            if (type.isInstance(child)) {
                return type.cast(child);
            }
        }

        return null;
    }

    @FunctionalInterface
    interface BinaryOperation<T> {
        T apply(Token operator, T left, T right);
    }

    static <T, N extends Node> T foldLeft(Node node, Class<N> operandType,
                                          Function<N, T> operand, BinaryOperation<T> operation) {
        Deque<Node> pending = new ArrayDeque<>();
        while (node.getChildren().size() == 3) {
            pending.push(node);
            node = node.getChildren().get(0);
        }
        T result = operand.apply(operandType.cast(node.getChildren().get(0)));
        while (!pending.isEmpty()) {
            var children = pending.pop().getChildren();
            Token operator = ((TokenNode) children.get(1)).getToken();
            T right = operand.apply(operandType.cast(children.get(2)));
            result = operation.apply(operator, result, right);
        }
        return result;
    }
}
