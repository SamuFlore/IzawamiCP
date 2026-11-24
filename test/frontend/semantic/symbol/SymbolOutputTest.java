package frontend.semantic.symbol;

import frontend.semantic.ValueType;
import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;

public class SymbolOutputTest {

    @Test
    public void testSymbolOutput() {
        SymbolManager manager = new SymbolManager();

        // 全局作用域：1
        manager.addSymbol(
                Symbol.constSym("N", ValueType.INT, 1)
        );

        manager.addSymbol(
                Symbol.varSym("a", ValueType.INT_ARRAY, true, 2)
        );

        manager.addSymbol(
                Symbol.funcSym(
                        "foo",
                        ValueType.CHAR,
                        List.of(ValueType.CHAR_ARRAY),
                        3
                )
        );

        // 函数作用域：2
        manager.enterScope();

        manager.addSymbol(
                Symbol.varSym("s", ValueType.CHAR_ARRAY, false, 3)
        );

        manager.addSymbol(
                Symbol.varSym("i", ValueType.INT, false, 4)
        );

        // 嵌套作用域：3
        manager.enterScope();

        manager.addSymbol(
                Symbol.constSym("c", ValueType.CHAR, 5)
        );

        manager.exitScope();
        manager.exitScope();

        // main 的作用域：4（无符号）
        manager.enterScope();
        manager.exitScope();

        List<String> expected = List.of(
                "1 N ConstInt",
                "1 a StaticIntArray",
                "1 foo CharFunc",
                "2 s CharArray",
                "2 i Int",
                "3 c ConstChar"
        );

        assertEquals(
                expected,
                SymbolOutput.generateOutput(manager)
        );
    }
}