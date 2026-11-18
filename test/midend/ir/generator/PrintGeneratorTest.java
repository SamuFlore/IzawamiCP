
package midend.ir.generator;

import frontend.ast.CompUnit;
import frontend.error.ErrorHandler;
import frontend.lexer.Lexer;
import frontend.lexer.Token;
import frontend.parser.Parser;
import frontend.semantic.SemanticAnalyzer;
import midend.ir.module.IRModule;
import midend.ir.printer.IRPrinter;
import org.junit.Test;

import java.util.List;

import static org.junit.Assert.*;

public class PrintGeneratorTest {

    private IRModule generate(String source) {
        ErrorHandler errors = new ErrorHandler();

        List<Token> tokens =
                new Lexer(source, errors).tokenize();

        CompUnit root =
                new Parser(tokens, errors).parseCompUnit();

        assertFalse(
                "Syntax errors: " + errors.sortErrors(),
                errors.hasError()
        );

        SemanticAnalyzer analyzer =
                new SemanticAnalyzer(errors);

        analyzer.analyze(root);

        assertFalse(
                "Semantic errors: " + errors.sortErrors(),
                errors.hasError()
        );

        return new IRGenerator(
                analyzer.getSemanticModel()
        ).generateIR(root);
    }

    private String print(IRModule module) {
        return new IRPrinter().print(module);
    }

    private int count(String text, String fragment) {
        int result = 0;
        int index = 0;

        while ((index = text.indexOf(fragment, index)) >= 0) {
            result++;
            index += fragment.length();
        }

        return result;
    }

    @Test
    public void testPlainText() {
        String ir = print(generate("""
                int main() {
                    printf("Hello");
                    return 0;
                }
                """));

        assertTrue(ir.contains("c\"Hello\\00\""));
        assertEquals(
                1,
                count(ir, "call void @put_string(")
        );
    }

    @Test
    public void testNewline() {
        String ir = print(generate("""
                int main() {
                    printf("Hello\\n");
                    return 0;
                }
                """));

        assertTrue(ir.contains("c\"Hello\\0A\\00\""));
        assertEquals(
                1,
                count(ir, "call void @put_string(")
        );
    }

    @Test
    public void testAllFormatSpecifiers() {
        String ir = print(generate("""
                int main() {
                    char name[4] = "Tom";
                    printf("%d-%c-%s", 42, 'A', name);
                    return 0;
                }
                """));

        assertTrue(ir.contains("call void @put_int(i32 42)"));
        assertTrue(ir.contains("call void @put_char(i8 65)"));
        assertTrue(ir.contains("call void @put_string(i8*"));

        // 两个相同的 "-" 共用一个字符串常量
        assertEquals(1, count(ir, "c\"-\\00\""));
    }

    @Test
    public void testMultipleIntegerFormats() {
        String ir = print(generate("""
                int main() {
                    printf("%d%d%d", 1, 2, 3);
                    return 0;
                }
                """));

        assertEquals(3, count(ir, "call void @put_int("));
        assertEquals(0, count(ir, "call void @put_string("));
    }

    @Test
    public void testEmptyFormat() {
        String ir = print(generate("""
                int main() {
                    printf("");
                    return 0;
                }
                """));

        assertEquals(0, count(ir, "call void @put_string("));
        assertEquals(0, count(ir, "call void @put_int("));
        assertEquals(0, count(ir, "call void @put_char("));
    }

    @Test
    public void testLiteralPooling() {
        IRModule module = generate("""
                int main() {
                    printf("Repeated");
                    printf("Repeated");
                    return 0;
                }
                """);

        long literalCount = module.getGlobalVars()
                .stream()
                .filter(v -> v.getName()
                        .startsWith(".printf.str."))
                .count();

        assertEquals(1L, literalCount);

        String ir = print(module);
        assertEquals(
                2,
                count(ir, "call void @put_string(")
        );
    }

    @Test
    public void testArgumentsEvaluatedBeforePrinting() {
        String ir = print(generate("""
                int side() {
                    put_int(9);
                    return 42;
                }

                int main() {
                    printf("value=%d", side());
                    return 0;
                }
                """));

        String mainIR = ir.substring(
                ir.indexOf("define i32 @main()")
        );

        int callSide = mainIR.indexOf(
                "call i32 @side()"
        );

        int callText = mainIR.indexOf(
                "call void @put_string("
        );

        int callInt = mainIR.indexOf(
                "call void @put_int("
        );

        assertTrue(callSide >= 0);
        assertTrue(callText > callSide);
        assertTrue(callInt > callText);
    }

    @Test
    public void testPrintfInControlFlow() {
        String ir = print(generate("""
                int main() {
                    int i = 0;

                    while (i < 3) {
                        printf("%d", i);
                        i = i + 1;
                    }

                    printf("\\n");
                    return 0;
                }
                """));

        assertTrue(ir.contains("while.cond."));
        assertTrue(ir.contains("while.body."));
        assertEquals(1, count(ir, "call void @put_int("));
        assertEquals(1, count(ir, "call void @put_string("));
    }

    @Test
    public void testStringArrayParameter() {
        String ir = print(generate("""
                void display(char s[]) {
                    printf("%s", s);
                }

                int main() {
                    char text[4] = "abc";
                    display(text);
                    return 0;
                }
                """));

        assertTrue(ir.contains("define void @display(i8* %0)"));
        assertTrue(ir.contains("call void @put_string(i8* %0)"));
    }
}
