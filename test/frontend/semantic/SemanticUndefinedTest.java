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

public class SemanticUndefinedTest {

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
    public void testUndefinedVariableAndFunction() {
        String source = """
                int main() {
                    int x = missing;
                    unknown(x);
                    return 0;
                }
                """;

        ErrorHandler errors = analyze(source);

        List<String> actual = errors.sortErrors()
                .stream()
                .map(Object::toString)
                .toList();

        assertEquals(
                List.of("2 c", "3 c"),
                actual
        );
    }

    @Test
    public void testDefinedNamesAndBuiltinFunctions() {
        String source = """
                int f(int a) {
                    return a;
                }

                int main() {
                    int x = f(1);
                    {
                        int y = x;
                        put_int(y);
                    }
                    return 0;
                }
                """;

        ErrorHandler errors = analyze(source);

        assertFalse(errors.hasError());
    }

    @Test
    public void testUndefinedArrayIndex() {
        String source = """
                int a[10];

                int main() {
                    int x = a[missing];
                    return 0;
                }
                """;

        ErrorHandler errors = analyze(source);

        List<String> actual = errors.sortErrors()
                .stream()
                .map(Object::toString)
                .toList();

        assertEquals(List.of("4 c"), actual);
    }
}