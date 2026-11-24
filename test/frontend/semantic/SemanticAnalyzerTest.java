package frontend.semantic;

import frontend.ast.CompUnit;
import frontend.error.ErrorHandler;
import frontend.lexer.Lexer;
import frontend.lexer.Token;
import frontend.parser.Parser;
import frontend.semantic.symbol.SymbolManager;
import frontend.semantic.symbol.SymbolTable;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.*;

public class SemanticAnalyzerTest {

    private SymbolManager analyze(String source, ErrorHandler errors) {
        Lexer lexer = new Lexer(source, errors);
        List<Token> tokens = lexer.tokenize();

        Parser parser = new Parser(tokens, errors);
        CompUnit root = parser.parseCompUnit();

        SemanticAnalyzer analyzer = new SemanticAnalyzer(errors);
        analyzer.analyze(root);

        return analyzer.getSymbolManager();
    }

    @Test
    public void testScopeAndSymbols() {
        String source = """
                const int N = 3;
                int a;

                int f(int x, char y[]) {
                    int z = 0;
                    {
                        int a = 1;
                    }
                    return x;
                }

                int main() {
                    return 0;
                }
                """;

        ErrorHandler errors = new ErrorHandler();
        SymbolManager manager = analyze(source, errors);

        assertFalse(errors.hasError());

        // Scope 1：全局
        assertEquals(4, manager.getAllScopes().size());

        SymbolTable global = manager.getAllScopes().get(0);
        assertEquals(1, global.getId());

        assertNotNull(global.findLocal("N"));
        assertNotNull(global.findLocal("a"));
        assertNotNull(global.findLocal("f"));

        // main 不应加入全局符号表
        assertNull(global.findLocal("main"));

        // Scope 2：f 的函数体
        SymbolTable functionScope = manager.getAllScopes().get(1);

        assertNotNull(functionScope.findLocal("x"));
        assertNotNull(functionScope.findLocal("y"));
        assertNotNull(functionScope.findLocal("z"));

        assertEquals(
                ValueType.CHAR_ARRAY,
                functionScope.findLocal("y").getValType()
        );

        // Scope 3：f 内部的 Block
        SymbolTable innerScope = manager.getAllScopes().get(2);

        assertNotNull(innerScope.findLocal("a"));
        assertSame(functionScope, innerScope.getParent());

        // Scope 4：main 函数体
        SymbolTable mainScope = manager.getAllScopes().get(3);

        assertEquals(4, mainScope.getId());
        assertTrue(mainScope.getSymbols().isEmpty());

        // 整个程序分析结束，恢复到全局作用域
        assertEquals(1, manager.getCurScope().getId());
    }

    @Test
    public void testRedefinition() {
        String source = """
                int a;
                int a;

                int main() {
                    return 0;
                }
                """;

        ErrorHandler errors = new ErrorHandler();
        SymbolManager manager = analyze(source, errors);

        assertTrue(errors.hasError());

        // 两次定义不能导致符号被重复插入
        SymbolTable global = manager.getAllScopes().get(0);
        assertEquals(1, global.getSymbols().size());

        // 应当恰好记录一个 b 类错误
        assertEquals(1, errors.getCompileErrors().size());
    }

}