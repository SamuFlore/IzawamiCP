package frontend.semantic;

import frontend.ast.Node;
import frontend.semantic.symbol.Symbol;

import java.util.IdentityHashMap;
import java.util.Map;

/**
 * 建立 AST 到 Symbol 的连接
 */
public class SemanticModel {
    private Map<Node, Symbol> nodeSymbolMap = new IdentityHashMap<>();

    public void bindSymbol(Node node, Symbol symbol) {
        if (nodeSymbolMap.containsKey(node)) {
            if (nodeSymbolMap.get(node) == symbol) {
                return;
            }
            throw new IllegalStateException();
        }
        nodeSymbolMap.put(node, symbol);
    }

    public Symbol getSymbol(Node node) {
        if (!nodeSymbolMap.containsKey(node)) {
            return null;
        }
        return nodeSymbolMap.get(node);
    }
}
