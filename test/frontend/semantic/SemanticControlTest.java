package frontend.semantic;

import frontend.ast.CompUnit;
import frontend.error.ErrorHandler;
import frontend.lexer.Lexer;
import frontend.parser.Parser;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;

public class SemanticControlTest {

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
    public void testInvalidBreakContinue() {
        String src = """
                int main() {
                    break;
                    continue;
                    return 0;
                }
                """;

        check(src, "2 m", "3 m");
    }

    @Test
    public void testValidWhile() {
        String src = """
                int main() {
                    while (1) {
                        break;
                        continue;
                    }
                    return 0;
                }
                """;

        check(src);
    }

    @Test
    public void testContinueInsideSwitch() {
        String src = """
                int main() {
                    switch (1) {
                        case 1:
                            break;
                        default:
                            continue;
                    }
                    return 0;
                }
                """;

        check(src, "6 m");
    }

    @Test
    public void testContinueInsideWhileAndSwitch() {
        String src = """
                int main() {
                    while (1) {
                        switch (1) {
                            case 1:
                                continue;
                            default:
                                break;
                        }
                        break;
                    }
                    return 0;
                }
                """;

        check(src);
    }

    @Test
    public void testDuplicateCase() {
        String src = """
                int main() {
                    switch (1) {
                        case 1:
                            break;
                        case 2:
                            break;
                        case 1:
                            break;
                    }
                    return 0;
                }
                """;

        check(src, "7 n");
    }

    @Test
    public void testDuplicateDefault() {
        String src = """
                int main() {
                    switch (1) {
                        default:
                            break;
                        default:
                            break;
                    }
                    return 0;
                }
                """;

        check(src, "5 n");
    }

    @Test
    public void testDuplicateCharCase() {
        String src = """
                int main() {
                    char c = 'a';
                    switch (c) {
                        case 'a':
                            break;
                        case 'b':
                            break;
                        case 'a':
                            break;
                    }
                    return 0;
                }
                """;

        check(src, "8 n");
    }

    @Test
    public void testDifferentSwitches() {
        String src = """
                int main() {
                    switch (1) {
                        case 1:
                            break;
                    }
                    switch (1) {
                        case 1:
                            break;
                    }
                    return 0;
                }
                """;

        check(src);
    }

    @Test
    public void testNestedSwitches() {
        String src = """
                int main() {
                    switch (1) {
                        case 1:
                            switch (1) {
                                case 1:
                                    break;
                            }
                            break;
                    }
                    return 0;
                }
                """;

        check(src);
    }
}