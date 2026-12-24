package midend.generator;

import frontend.ast.CompUnit;
import frontend.error.ErrorHandler;
import frontend.lexer.Lexer;
import frontend.lexer.Token;
import frontend.parser.Parser;
import frontend.semantic.SemanticAnalyzer;
import midend.ir.IRModule;
import midend.printer.IRPrinter;
import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class IRGeneratorDeclTest {

    private String generate(String source) {
        ErrorHandler errors = new ErrorHandler();

        List<Token> tokens =
                new Lexer(source, errors).tokenize();

        Parser parser =
                new Parser(tokens, errors);

        CompUnit root =
                parser.parseCompUnit();

        assertFalse(errors.hasError());

        SemanticAnalyzer analyzer =
                new SemanticAnalyzer(errors);

        analyzer.analyze(root);

        assertFalse(errors.hasError());

        IRGenerator generator =
                new IRGenerator(
                        analyzer.getSemanticModel()
                );

        IRModule module =
                generator.generateIR(root);

        return new IRPrinter().print(module);
    }


    @Test
    public void testGlobalIntVariable() {
        String ir = generate("""
                int x = 42;

                int main() {
                    return x;
                }
                """);

        assertTrue(ir.contains(
                "@.sysy.x = global i32 42"
        ));

        assertTrue(ir.contains(
                "load i32"
        ));
    }


    @Test
    public void testGlobalVariableWithoutInitializer() {
        String ir = generate("""
                int x;

                int main() {
                    return x;
                }
                """);

        assertTrue(ir.contains(
                "@.sysy.x = global i32 zeroinitializer"
        ));
    }


    @Test
    public void testGlobalConst() {
        String ir = generate("""
                const int x = 42;

                int main() {
                    return x;
                }
                """);

        assertTrue(ir.contains(
                "@.sysy.x = constant i32 42"
        ));
    }


    @Test
    public void testGlobalConstReferenceInInitializer() {
        String ir = generate("""
                const int x = 10;
                int y = x + 20;

                int main() {
                    return y;
                }
                """);

        assertTrue(ir.contains(
                "@.sysy.x = constant i32 10"
        ));

        assertTrue(ir.contains(
                "@.sysy.y = global i32 30"
        ));
    }


    @Test
    public void testGlobalIntArray() {
        String ir = generate("""
                int a[3] = {10, 20, 30};

                int main() {
                    return a[1];
                }
                """);

        assertTrue(ir.contains(
                "@.sysy.a = global [3 x i32] " +
                        "[i32 10, i32 20, i32 30]"
        ));

        assertTrue(ir.contains(
                "getelementptr [3 x i32]"
        ));

        assertTrue(ir.contains(
                "load i32"
        ));
    }


    @Test
    public void testGlobalArrayZeroFill() {
        String ir = generate("""
                int a[4] = {1, 2};

                int main() {
                    return a[3];
                }
                """);

        assertTrue(ir.contains(
                "@.sysy.a = global [4 x i32] " +
                        "[i32 1, i32 2, i32 0, i32 0]"
        ));
    }


    @Test
    public void testGlobalCharArrayString() {
        String ir = generate("""
                char s[3] = "abc";

                int main() {
                    return (int)s[1];
                }
                """);

        assertTrue(ir.contains(
                "@.sysy.s = global [3 x i8] c\"abc\""
        ));

        assertTrue(ir.contains(
                "getelementptr [3 x i8]"
        ));
    }


    @Test
    public void testLocalConst() {
        String ir = generate("""
                int main() {
                    const int x = 42;
                    return x;
                }
                """);

        assertTrue(ir.contains(
                "alloca i32"
        ));

        assertTrue(ir.contains(
                "store i32 42"
        ));

        assertTrue(ir.contains(
                "load i32"
        ));
    }


    @Test
    public void testLocalConstArray() {
        String ir = generate("""
                int main() {
                    const int a[3] = {1, 2, 3};
                    return a[1];
                }
                """);

        assertTrue(ir.contains(
                "alloca [3 x i32]"
        ));

        assertTrue(ir.contains(
                "store i32 1"
        ));

        assertTrue(ir.contains(
                "store i32 2"
        ));

        assertTrue(ir.contains(
                "store i32 3"
        ));

        assertTrue(ir.contains(
                "getelementptr [3 x i32]"
        ));
    }


    @Test
    public void testLocalArray() {
        String ir = generate("""
                int main() {
                    int a[3] = {1, 2};
                    return a[2];
                }
                """);

        assertTrue(ir.contains(
                "alloca [3 x i32]"
        ));

        assertTrue(ir.contains(
                "store i32 1"
        ));

        assertTrue(ir.contains(
                "store i32 2"
        ));

        // 未显式初始化的第三个元素置 0
        assertTrue(ir.contains(
                "store i32 0"
        ));

        assertTrue(ir.contains(
                "getelementptr [3 x i32]"
        ));
    }


    @Test
    public void testLocalCharArrayString() {
        String ir = generate("""
                int main() {
                    char s[4] = "abc";
                    return (int)s[2];
                }
                """);

        assertTrue(ir.contains(
                "alloca [4 x i8]"
        ));

        assertTrue(ir.contains(
                "store i8 97"
        ));

        assertTrue(ir.contains(
                "store i8 98"
        ));

        assertTrue(ir.contains(
                "store i8 99"
        ));

        assertTrue(ir.contains(
                "store i8 0"
        ));
    }


    @Test
    public void testStaticLocal() {
        String ir = generate("""
                int main() {
                    static int x = 42;
                    return x;
                }
                """);

        assertTrue(ir.contains(
                "@.static.0.x = global i32 42"
        ));

        // static 不应该生成 alloca
        assertTrue(ir.contains(
                "load i32"
        ));
    }


    @Test
    public void testStaticLocalWithoutInitializer() {
        String ir = generate("""
                int main() {
                    static int x;
                    return x;
                }
                """);

        assertTrue(ir.contains(
                "@.static.0.x = global i32 zeroinitializer"
        ));
    }


    @Test
    public void testMultipleStaticLocals() {
        String ir = generate("""
                int main() {
                    static int x = 10;
                    static int y = 20;
                    return x + y;
                }
                """);

        assertTrue(ir.contains(
                "@.static.0.x = global i32 10"
        ));

        assertTrue(ir.contains(
                "@.static.1.y = global i32 20"
        ));

        assertTrue(ir.contains(
                "add i32"
        ));
    }
}
