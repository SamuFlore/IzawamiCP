package frontend.semantic;

import frontend.ast.exp.Exp;
import frontend.error.ErrorHandler;
import frontend.lexer.Lexer;
import frontend.lexer.Token;
import frontend.parser.Parser;
import frontend.semantic.symbol.Symbol;
import frontend.semantic.symbol.SymbolManager;
import org.junit.Test;

import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;

public class ExpTypeResolverTest {

    private Exp parseExp(String source) {
        ErrorHandler errors = new ErrorHandler();

        Lexer lexer = new Lexer(source, errors);
        List<Token> tokens = lexer.tokenize();

        Parser parser = new Parser(tokens, errors);
        return parser.parseExp();
    }

    @Test
    public void testBasicExpTypes() {
        SymbolManager manager = new SymbolManager();

        manager.addSymbol(
                Symbol.varSym("a", ValueType.INT, false, 1)
        );

        manager.addSymbol(
                Symbol.varSym("s", ValueType.CHAR_ARRAY, false, 1)
        );

        manager.addSymbol(
                Symbol.funcSym(
                        "f",
                        ValueType.CHAR,
                        List.of(ValueType.INT),
                        1
                )
        );

        ExpTypeResolver resolver =
                new ExpTypeResolver(manager, Map.of());

        assertEquals(
                ValueType.INT,
                resolver.infer(parseExp("a"))
        );

        assertEquals(
                ValueType.CHAR_ARRAY,
                resolver.infer(parseExp("s"))
        );

        assertEquals(
                ValueType.CHAR,
                resolver.infer(parseExp("s[0]"))
        );

        assertEquals(
                ValueType.CHAR,
                resolver.infer(parseExp("f(1)"))
        );

        assertEquals(
                ValueType.INT,
                resolver.infer(parseExp("(int)'A'"))
        );

        assertEquals(
                ValueType.INT,
                resolver.infer(parseExp("a + 1"))
        );

        assertEquals(
                ValueType.ERROR,
                resolver.infer(parseExp("a + 'A'"))
        );

        assertEquals(
                ValueType.ERROR,
                resolver.infer(parseExp("a[0]"))
        );
    }
}