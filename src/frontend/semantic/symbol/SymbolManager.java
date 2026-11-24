package frontend.semantic.symbol;

import java.util.ArrayList;
import java.util.List;

public class SymbolManager {
    // 所有作用域
    private List<SymbolTable> allScopes;
    private SymbolTable curScope;
    private int nextScopeId; // 1 开始自增

    public SymbolManager() {
        this.allScopes = new ArrayList<SymbolTable>();
        this.curScope = null;
        this.nextScopeId = 0;

        enterScope(); // 全局作用域，id 为 1
    }

    // 创建、进入新作用域
    public SymbolTable enterScope() {
        SymbolTable newScope = new SymbolTable(++nextScopeId, curScope);
        allScopes.add(newScope);
        curScope = newScope;
        return newScope;
    }

    public void exitScope() {
        if (curScope.getParent() != null) {
            curScope = curScope.getParent();
            return;
        }
        throw new IllegalStateException(
                "Error: Cannot exit global scope"
        );
    }

    public boolean addSymbol(Symbol symbol) {
        return curScope.addSymbol(symbol);
    }

    /**
     * 本作用域查询
     * */
    public Symbol findCur(String name) {
        return curScope.findLocal(name);
    }

    /** 从本作用域开始向外找*/
    public Symbol findAll(String name) {
        SymbolTable scope = curScope;
        while (scope != null) {
            Symbol s = scope.findLocal(name);
            if (s != null) {
                return s;
            }
            scope = scope.getParent();
        }
        return null;
    }

    public SymbolTable getCurScope() {
        return curScope;
    }

    public List<SymbolTable> getAllScopes() {
        return List.copyOf(allScopes);
    }

}
