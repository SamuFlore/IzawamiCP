package frontend.semantic.symbol;

import frontend.semantic.ValueType;
import org.junit.Test;

import java.util.List;

import static org.junit.Assert.*;

public class SymbolTableTest {

    @Test
    public void testAddAndFindSymbol() {
        SymbolTable table = new SymbolTable(1, null);

        Symbol a = Symbol.varSym(
                "a", ValueType.INT, false, 1
        );

        Symbol b = Symbol.constSym(
                "b", ValueType.CHAR, 2
        );

        assertTrue(table.addSymbol(a));
        assertTrue(table.addSymbol(b));

        assertSame(a, table.findLocal("a"));
        assertSame(b, table.findLocal("b"));
        assertNull(table.findLocal("c"));
    }

    @Test
    public void testRedefinition() {
        SymbolTable table = new SymbolTable(1, null);

        Symbol a1 = Symbol.varSym(
                "a", ValueType.INT, false, 1
        );

        Symbol a2 = Symbol.varSym(
                "a", ValueType.CHAR, false, 2
        );

        assertTrue(table.addSymbol(a1));
        assertFalse(table.addSymbol(a2));

        // 第二次插入不能覆盖第一次定义
        assertSame(a1, table.findLocal("a"));
    }

    @Test
    public void testSymbolOrder() {
        SymbolTable table = new SymbolTable(1, null);

        Symbol a = Symbol.varSym(
                "a", ValueType.INT, false, 1
        );
        Symbol b = Symbol.varSym(
                "b", ValueType.CHAR, false, 2
        );
        Symbol c = Symbol.constSym(
                "c", ValueType.INT, 3
        );

        table.addSymbol(a);
        table.addSymbol(b);
        table.addSymbol(c);

        assertEquals(
                List.of(a, b, c),
                table.getSymbols()
        );
    }

    @Test
    public void testParent() {
        SymbolTable global = new SymbolTable(1, null);
        SymbolTable local = new SymbolTable(2, global);

        assertNull(global.getParent());
        assertSame(global, local.getParent());

        assertEquals(1, global.getId());
        assertEquals(2, local.getId());
    }
}