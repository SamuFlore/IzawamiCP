package frontend.semantic;

import frontend.ast.CompUnit;
import frontend.error.ErrorHandler;
import frontend.lexer.Lexer;
import frontend.lexer.Token;
import frontend.parser.Parser;
import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

public class SemanticParamCntTest {

    private ErrorHandler analyze(String source) {
        ErrorHandler errors = new ErrorHandler();

        Lexer lexer = new Lexer(source, errors);
        List<Token> tokens = lexer.tokenize();

        Parser parser = new Parser(tokens, errors);
        CompUnit root = parser.parseCompUnit();

        SemanticAnalyzer analyzer = new SemanticAnalyzer(errors);
        analyzer.analyze(root);

        return errors;
    }

    @Test
    public void testParameterCountMismatch() {
        String source = """
                int f(int x, char y[]) { return x; }
                int main() {
                    char s[3];
                    f(1);
                    f(1, s, 2);
                    return 0;
                }
                """;

        ErrorHandler errors = analyze(source);

        List<String> actual = errors.sortErrors()
                .stream()
                .map(Object::toString)
                .toList();

        assertEquals(
                List.of("4 d", "5 d"),
                actual
        );
    }

    @Test
    public void testBuiltinParameterCount() {
        String source = """
                int main() {
                    get_int(1);
                    put_char();
                    return 0;
                }
                """;

        ErrorHandler errors = analyze(source);

        List<String> actual = errors.sortErrors()
                .stream()
                .map(Object::toString)
                .toList();

        assertEquals(
                List.of("2 d", "3 d"),
                actual
        );
    }

    @Test
    public void testCorrectParameterCount() {
        String source = """
                int f(int x, char y[]) { return x; }
                int main() {
                    char s[2];
                    f(1, s);
                    put_int(1);
                    return 0;
                }
                """;

        ErrorHandler errors = analyze(source);

        assertFalse(errors.hasError());
    }

    @Test
    public void testUndefinedFunction() {
        String source = """
                int main() {
                    unknown(1, 2);
                    return 0;
                }
                """;

        ErrorHandler errors = analyze(source);

        List<String> actual = errors.sortErrors()
                .stream()
                .map(Object::toString)
                .toList();

        assertEquals(
                List.of("2 c"),
                actual
        );
    }
}