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

public class SemanticConstTest {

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
    public void testModifyConst() {
        String source = """
                const int N = 1;
                const char a[2] = "a";
                int main() {
                    N = 2;
                    a[0] = 'b';
                    return 0;
                }
                """;

        ErrorHandler errors = analyze(source);

        List<String> actual = errors.sortErrors()
                .stream()
                .map(Object::toString)
                .toList();

        assertEquals(
                List.of("4 h", "5 h"),
                actual
        );
    }

    @Test
    public void testReadConstAndShadowing() {
        String source = """
                const int N = 10;
                int main() {
                    int x = N;
                    {
                        int N = 1;
                        N = 2;
                    }
                    return x;
                }
                """;

        ErrorHandler errors = analyze(source);

        assertFalse(errors.hasError());
    }

    @Test
    public void testUndefinedAssignment() {
        String source = """
                int main() {
                    unknown = 1;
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