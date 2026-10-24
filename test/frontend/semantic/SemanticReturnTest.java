package frontend.semantic;

import frontend.ast.CompUnit;
import frontend.error.ErrorHandler;
import frontend.lexer.Lexer;
import frontend.parser.Parser;
import org.junit.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;

public class SemanticReturnTest {

    private void check(String source, String... expected) {
        ErrorHandler errors = new ErrorHandler();

        Lexer lexer = new Lexer(source, errors);
        Parser parser = new Parser(lexer.tokenize(), errors);
        CompUnit root = parser.parseCompUnit();

        SemanticAnalyzer analyzer = new SemanticAnalyzer(errors);
        analyzer.analyze(root);

        List<String> actual = errors.sortErrors()
                .stream()
                .map(Object::toString)
                .toList();

        assertEquals(Arrays.asList(expected), actual);
    }

    @Test
    public void testVoidReturnValue() {
        String src = """
                void f() {
                    return 1;
                }
                int main() {
                    return 0;
                }
                """;

        check(src, "2 f");
    }

    @Test
    public void testVoidReturnWithoutValue() {
        String src = """
                void f() {
                    return;
                }
                int main() {
                    return 0;
                }
                """;

        check(src);
    }

    @Test
    public void testMissingReturn() {
        String src = """
                int f() {
                    int x = 1;
                }
                int main() {
                    return 0;
                }
                """;

        check(src, "3 g");
    }

    @Test
    public void testMainMissingReturn() {
        String src = """
                int main() {
                    int a = 1;
                }
                """;

        check(src, "3 g");
    }

    @Test
    public void testNestedReturn() {
        String src = """
                int f() {
                    if (1) {
                        return 1;
                    }
                }
                int main() {
                    return 0;
                }
                """;

        check(src, "5 g");
    }

    @Test
    public void testReturnNotLast() {
        String src = """
                int f() {
                    return 1;
                    int x;
                }
                int main() {
                    return 0;
                }
                """;

        check(src, "4 g");
    }

    @Test
    public void testCorrectReturn() {
        String src = """
                char f() {
                    return 'a';
                }
                int main() {
                    return 0;
                }
                """;

        check(src);
    }

    @Test
    public void testWrongReturnType() {
        String src = """
                char f() {
                    return 1;
                }
                int main() {
                    return 0;
                }
                """;

        check(src, "2 e");
    }
}