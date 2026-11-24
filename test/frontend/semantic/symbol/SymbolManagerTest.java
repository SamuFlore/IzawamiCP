package frontend.semantic.symbol;

import frontend.semantic.ValueType;
import org.junit.Test;

import static org.junit.Assert.*;

public class SymbolManagerTest {

    @Test
    public void testScopeId() {
        SymbolManager manager = new SymbolManager();

        // 全局作用域编号为 1
        assertEquals(1, manager.getCurScope().getId());

        manager.enterScope();
        assertEquals(2, manager.getCurScope().getId());

        manager.enterScope();
        assertEquals(3, manager.getCurScope().getId());

        manager.exitScope();
        assertEquals(2, manager.getCurScope().getId());

        manager.exitScope();
        assertEquals(1, manager.getCurScope().getId());

        // 退出后再次进入，编号不能重复
        manager.enterScope();
        assertEquals(4, manager.getCurScope().getId());

        assertEquals(4, manager.getAllScopes().size());
    }

    @Test
    public void testLookup() {
        SymbolManager manager = new SymbolManager();

        Symbol a = Symbol.varSym(
                "a", ValueType.INT, false, 1
        );

        manager.addSymbol(a);

        // 进入局部作用域
        manager.enterScope();

        Symbol b = Symbol.varSym(
                "b", ValueType.CHAR, false, 2
        );

        manager.addSymbol(b);

        // 可以访问当前作用域的 b
        assertSame(b, manager.findAll("b"));

        // 可以访问外层作用域的 a
        assertSame(a, manager.findAll("a"));

        // 但当前作用域中没有定义 a
        assertNull(manager.findCur("a"));

        manager.exitScope();

        // 退出后，局部变量 b 不再可见
        assertNull(manager.findAll("b"));

        // 全局变量 a 仍然可见
        assertSame(a, manager.findAll("a"));
    }

    @Test
    public void testShadowing() {
        SymbolManager manager = new SymbolManager();

        Symbol globalA = Symbol.varSym(
                "a", ValueType.INT, false, 1
        );

        manager.addSymbol(globalA);

        manager.enterScope();

        Symbol localA = Symbol.varSym(
                "a", ValueType.CHAR, false, 2
        );

        // 不同作用域允许同名
        assertTrue(manager.addSymbol(localA));

        // 应当优先找到局部变量
        assertSame(localA, manager.findAll("a"));

        manager.exitScope();

        // 退出后恢复为全局变量
        assertSame(globalA, manager.findAll("a"));
    }

    @Test
    public void testRedefinition() {
        SymbolManager manager = new SymbolManager();

        Symbol a1 = Symbol.varSym(
                "a", ValueType.INT, false, 1
        );

        Symbol a2 = Symbol.constSym(
                "a", ValueType.INT, 2
        );

        assertTrue(manager.addSymbol(a1));

        // 同一作用域下，变量和常量也不能同名
        assertFalse(manager.addSymbol(a2));

        assertSame(a1, manager.findAll("a"));
    }

    @Test
    public void testEmptyScope() {
        SymbolManager manager = new SymbolManager();

        manager.enterScope(); // Scope 2
        manager.exitScope();

        manager.enterScope(); // Scope 3

        assertEquals(3, manager.getCurScope().getId());

        // 空作用域仍然保存在历史记录中
        assertEquals(3, manager.getAllScopes().size());

        assertTrue(
                manager.getAllScopes().get(1)
                        .getSymbols().isEmpty()
        );
    }

    @Test(expected = IllegalStateException.class)
    public void testCannotExitGlobalScope() {
        SymbolManager manager = new SymbolManager();

        manager.exitScope();
    }
}