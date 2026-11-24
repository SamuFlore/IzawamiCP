package frontend.semantic.symbol;

import frontend.semantic.ValueType;

import java.util.List;

public class Symbol {
    private String name;
    private SymbolType symType;
    private ValueType valType;
    private boolean isStatic;
    private int line;

    // 函数形参
    private List<ValueType> parameterType;

    public Symbol(
            String name,
            SymbolType symType,
            ValueType valType,
            boolean isStatic,
            int line,
            List<ValueType> parameterType
                  ) {
        this.name = name;
        this.symType = symType;
        this.valType = valType;
        this.isStatic = isStatic;
        this.line = line;
        this.parameterType = List.copyOf(parameterType);
    }

    public static Symbol varSym(
            String name,
            ValueType valType,
            boolean isStatic,
            int line
    ) {
        return new Symbol(name, SymbolType.VAR, valType, isStatic, line, List.of());
    }

    public static Symbol constSym(
            String name,
            ValueType valType,
            int line
    ) {
        return new Symbol(name, SymbolType.CONST, valType, false, line, List.of());
    }

    public static Symbol funcSym(
            String name,
            ValueType valType,
            List<ValueType> parameterType,
            int line
    ) {
        return new Symbol(name, SymbolType.FUNC, valType, false, line, parameterType);
    }

    public String getName() {
        return name;
    }

    public SymbolType getSymType() {
        return symType;
    }

    public ValueType getValType() {
        return valType;
    }

    public boolean isStatic() {
        return isStatic;
    }

    public int getLine() {
        return line;
    }

    public List<ValueType> getParameterType() {
        return parameterType;
    }
}
