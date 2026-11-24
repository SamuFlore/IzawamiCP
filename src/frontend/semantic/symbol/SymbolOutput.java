package frontend.semantic.symbol;

import frontend.semantic.ValueType;

import java.util.ArrayList;
import java.util.List;

public class SymbolOutput {
    public static List<String> generateOutput(SymbolManager manager) {
        List<String> output = new ArrayList<String>();

        for (SymbolTable scope : manager.getAllScopes()) {
            for (Symbol symbol : scope.getSymbols()) {
                String line = scope.getId()
                        + " "
                        + symbol.getName()
                        + " "
                        + getTypeName(symbol);
                output.add(line);
            }
        }
        return output;
    }

    // 类型全名
    private static String getTypeName(Symbol symbol) {
        SymbolType symType = symbol.getSymType();
        ValueType valType = symbol.getValType();

        if (symType == SymbolType.FUNC) {
            return switch (valType) {
                case INT -> "IntFunc";
                case CHAR -> "CharFunc";
                case VOID -> "VoidFunc";
                default -> throw new IllegalStateException("Invalid function return type: " + valType);
            };
        }

        String base = switch (valType) {
            case INT -> "Int";
            case CHAR -> "Char";
            case INT_ARRAY ->  "IntArray";
            case CHAR_ARRAY ->  "CharArray";
            default -> throw new IllegalStateException("Invalid variable type: " + valType);
        };
        return switch (symType) {
            case CONST -> "Const" + base;
            case VAR -> (symbol.isStatic() ? "Static" : "") + base;
            default -> throw new IllegalStateException("Invalid symbol type: " + symType);
        };
    }
}
