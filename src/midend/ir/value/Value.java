package midend.ir.value;

import midend.ir.type.IRType;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * LLVM IR 值的基类
 */
public abstract class Value {
    /**
     * 值类型
     */
    private IRType type;
    /**
     * 值名，可以是 null（比如常量），但不为空串
     */
    private String name;
    /**
     * 此 Value 的使用信息
     */
    private final Set<Use> uses = new LinkedHashSet<>();

    public Value(IRType type, String name) {
        this.type = type;


        if (name != null && name.isBlank()) {
            throw new IllegalArgumentException(
                    "Value name cannot be blank"
            );
        }
        if (name != null &&
                (name.startsWith("%") || name.startsWith("@"))) {
            throw new IllegalArgumentException(
                    "Value name contain '%' or '@'"
            );
        }
        this.name = name;
    }

    public IRType getType() {
        return type;
    }

    public String getName() {
        return name;
    }

    public boolean hasName() {
        return name != null;
    }


    public void addUse(Use use) {
        uses.add(use);
    }

    public void removeUse(Use use) {
        uses.remove(use);
    }

    public List<Use> getUses() {
        return List.copyOf(uses);
    }

    public boolean hasUses() {
        return !uses.isEmpty();
    }

    /**
     * 将当前 Value 的所有使用位置替换为另一个 Value
     */
    public void replaceAllUsesWith(Value replacement) {
        if (this == replacement) {
            return;
        }

        if (replacement == null
                || !getType().equals(replacement.getType())) {
            throw new IllegalArgumentException(
                    "Replacement type mismatch"
            );
        }

        for (Use use : getUses()) {
            use.user().setOperand(use.operandIndex(), replacement);
        }
    }

}
