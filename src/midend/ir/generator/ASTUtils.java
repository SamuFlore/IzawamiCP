package midend.ir.generator;

import frontend.ast.Node;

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

}
