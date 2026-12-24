package frontend.semantic;

import frontend.ast.CompUnit;
import frontend.error.ErrorHandler;
import frontend.lexer.Lexer;
import frontend.parser.Parser;
import org.junit.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;

public class SemanticTypeMismatchTest {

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
    public void testAssignment() {
        String src = """
                int main() {
                    int a;
                    char b;
                    a = b;
                    b = (char)a;
                    return 0;
                }
                """;

        check(src, "4 e");
    }

    @Test
    public void testFunctionArguments() {
        String src = """
                int f(int x, char a[]) { return x; }
                int main() {
                    char arr[3];
                    f('a', arr);
                    put_int('b');
                    f(1, arr);
                    return 0;
                }
                """;

        check(src, "4 e", "5 e");
    }

    @Test
    public void testInitializerTypes() {
        check("""
                const int global = 'A';
                void f() { return; }
                int main() {
                    int local = 'B';
                    int array[2] = {1, 'C'};
                    int noValue = f();
                    char converted = (char)68;
                    char narrowed[2] = {255, get_int()};
                    return 0;
                }
                """, "1 e", "4 e", "5 e", "6 e");
    }

    @Test
    public void testBinaryExpressions() {
        String src = """
                int main() {
                    int a = 1;
                    char b = 'a';
                    a = a + b;
                    if (a == b) { a = 1; }
                    if (a && b) { a = 2; }
                    return 0;
                }
                """;

        check(src, "4 e", "5 e", "6 e");
    }

    @Test
    public void testArrayAccessAndLength() {
        String src = """
                int main() {
                    int x;
                    int a[3];
                    x = a['c'];
                    x[0] = 1;
                    int b['a'];
                    return 0;
                }
                """;

        check(src, "4 e", "5 e", "6 e");
    }

    @Test
    public void testFunctionVariableMisuse() {
        String src = """
                int x;
                int f() { return 1; }
                int main() {
                    x();
                    x = f;
                    return 0;
                }
                """;

        check(src, "4 e", "5 e");
    }

    @Test
    public void testReturnType() {
        String src = """
                char f() { return 1; }
                int main() {
                    return 'a';
                }
                """;

        check(src, "1 e", "3 e");
    }

    @Test
    public void testSwitchCaseType() {
        String src = """
                int main() {
                    int x = 1;
                    switch (x) {
                        case 'a':
                            break;
                    }
                    return 0;
                }
                """;

        check(src, "4 e");
    }

    @Test
    public void testPrintf() {
        String src = """
                int main() {
                    int x;
                    char y;
                    char s[3];
                    printf("%d %c %s", x, y, s);
                    printf("%d", y);
                    printf("%c", x);
                    printf("%s", y);
                    printf("%d %c", x);
                    return 0;
                }
                """;

        check(src, "6 e", "7 e", "8 e", "9 l");
    }

    @Test
    public void testUnaryAndVoid() {
        String src = """
                void ping() { return; }
                int main() {
                    int x;
                    x = ping() + 1;
                    return 0;
                }
                """;

        check(src, "4 e");
    }

    @Test
    public void testValidConversions() {
        String src = """
                int main() {
                    int a = 1;
                    char b = 'a';
                    a = (int)b + a;
                    b = (char)a + b;
                    return 0;
                }
                """;

        check(src);
    }
}
