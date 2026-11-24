
package midend.generator.binding;

import frontend.semantic.symbol.Symbol;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * 管理 Symbol 与 IRBinding 的映射
 */
public final class IRBindingTable {

    private final Map<Symbol, IRBinding> bindings = new IdentityHashMap<>();

    /**
     * 建立符号表符号到 IR 变量的映射
     */
    public void bind(Symbol symbol, IRBinding binding) {
        IRBinding old = bindings.get(symbol);

        if (old == binding) {
            return;
        }

        if (old != null) {
            throw new IllegalStateException(
                    "Symbol already has an IR binding: "
                            + symbol.getName()
            );
        }

        bindings.put(symbol, binding);
    }

    /**
     * 查询映射，不存在时返回 null
     */
    public IRBinding get(Symbol symbol) {
        return bindings.get(
                Objects.requireNonNull(symbol)
        );
    }

    /**
     * 获取变量绑定
     */
    public IRBinding.VariableBinding getVariable(Symbol symbol) {
        IRBinding binding = requireBinding(symbol);

        if (binding instanceof IRBinding.VariableBinding variable) {
            return variable;
        }

        throw new IllegalStateException(
                "Expected variable binding: " + symbol.getName()
        );
    }

    /**
     * 获取函数绑定
     */
    public IRBinding.FunctionBinding getFunction(Symbol symbol) {
        IRBinding binding = requireBinding(symbol);

        if (binding instanceof IRBinding.FunctionBinding function) {
            return function;
        }

        throw new IllegalStateException(
                "Expected function binding: " + symbol.getName()
        );
    }

    public boolean contains(Symbol symbol) {
        return bindings.containsKey(
                Objects.requireNonNull(symbol)
        );
    }

    private IRBinding requireBinding(Symbol symbol) {
        IRBinding binding = get(symbol);

        if (binding == null) {
            throw new IllegalStateException(
                    "No IR binding for symbol: " + symbol.getName()
            );
        }

        return binding;
    }
}
