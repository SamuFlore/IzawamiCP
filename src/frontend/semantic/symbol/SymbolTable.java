package frontend.semantic.symbol;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class SymbolTable {
    private int id;
    private SymbolTable parent;
    private Map<String, Symbol> symbols;

    public SymbolTable(int id, SymbolTable parent) {
        this.id = id;
        this.parent = parent;
        this.symbols = new LinkedHashMap<>();
    }

    // 重名返回 F
    public boolean addSymbol(Symbol symbol) {
        String name = symbol.getName();
        if (symbols.containsKey(name)) {
            return false;
        }
        else {
            symbols.put(name, symbol);
            return true;
        }
    }

    public Symbol findLocal(String name) {
        return symbols.get(name);
    }

    public int getId() {
        return id;
    }

    public SymbolTable getParent() {
        return parent;
    }

    public List<Symbol> getSymbols() {
        return List.copyOf(symbols.values());
    }
}
