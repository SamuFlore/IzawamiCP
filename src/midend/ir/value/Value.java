package midend.ir.value;

import midend.ir.type.IRType;

import java.util.Objects;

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
}
