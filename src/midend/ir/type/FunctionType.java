package midend.ir.type;


import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * RET_TYPE (PARAM_TYPE1, ...)
 */
public class FunctionType extends IRType {
    private IRType retType;
    private List<IRType> paramTypes;

    public FunctionType(IRType retType, List<IRType> paramTypes) {
        if (!isRetTypeValid(retType)) {
            throw new IllegalArgumentException(
                    "Invalid function return type: " + retType
            );
        }
        for (IRType type : paramTypes) {
            if (!isParamTypeValid(type)) {
                throw new IllegalArgumentException(
                        "Invalid function parameter type: " + type
                );
            }
        }
        this.retType = retType;
        this.paramTypes = List.copyOf(paramTypes);
    }

    public boolean isRetTypeValid(IRType retType) {
        if (retType instanceof ArrayType
                || retType instanceof FunctionType
                || retType instanceof LabelType) {
            return false;
        }
        return true;
    }

    public IRType getRetType() {
        return retType;
    }

    public List<IRType> getParamTypes() {
        return paramTypes;
    }

    @Override
    public String toString() {
        String params = paramTypes.stream()
                .map(IRType::toString)
                .collect(Collectors.joining(", "));

        return retType + " (" + params + ")";
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof FunctionType other)) {
            return false;
        }

        return retType.equals(other.retType)
                && paramTypes.equals(other.paramTypes);
    }

    @Override
    public int hashCode() {
        return Objects.hash(retType, paramTypes);
    }

    public boolean isParamTypeValid(IRType paramType) {
        if (paramType instanceof VoidType
                || paramType instanceof FunctionType
                || paramType instanceof LabelType
                || paramType instanceof ArrayType) {
            return false;
        }
        return true;
    }
}
