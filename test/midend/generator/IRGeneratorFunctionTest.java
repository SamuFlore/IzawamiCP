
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

import static org.junit.Assert.*;

public class IRGeneratorFunctionTest {

    private String generate(String source) {
        ErrorHandler errors = new ErrorHandler();

        List<Token> tokens = new Lexer(source, errors).tokenize();
        CompUnit root = new Parser(tokens, errors).parseCompUnit();

        assertFalse(
                "Lexical / syntax errors: " + errors.sortErrors(),
                errors.hasError()
        );

        SemanticAnalyzer analyzer = new SemanticAnalyzer(errors);
        analyzer.analyze(root);

        assertFalse(
                "Semantic errors: " + errors.sortErrors(),
                errors.hasError()
        );

        IRGenerator generator =
                new IRGenerator(analyzer.getSemanticModel());

        IRModule module = generator.generateIR(root);
        return new IRPrinter().print(module);
    }

    private void expect(String ir, String fragment) {
        assertTrue(
                "Missing IR fragment: " + fragment + "\n\n" + ir,
                ir.contains(fragment)
        );
    }

    private int count(String text, String fragment) {
        int result = 0;
        int from = 0;

        while ((from = text.indexOf(fragment, from)) >= 0) {
            result++;
            from += fragment.length();
        }

        return result;
    }

    @Test
    public void testFunctionWithoutParameters() {
        String ir = generate("""
                int answer() {
                    return 42;
                }

                int main() {
                    return answer();
                }
                """);

        expect(ir, "define i32 @.sysy.answer()");
        expect(ir, "ret i32 42");
        expect(ir, "call i32 @.sysy.answer()");
    }

    @Test
    public void testTwoScalarParameters() {
        String ir = generate("""
                int add(int a, int b) {
                    return a + b;
                }

                int main() {
                    return add(3, 4);
                }
                """);

        expect(ir, "define i32 @.sysy.add(i32 %0, i32 %1)");
        expect(ir, "store i32 %0");
        expect(ir, "store i32 %1");
        expect(ir, "add i32");
        expect(ir, "call i32 @.sysy.add(i32 3, i32 4)");
    }

    @Test
    public void testCharParameterAndReturn() {
        String ir = generate("""
                char identity(char c) {
                    return c;
                }

                int main() {
                    return (int)identity('A');
                }
                """);

        expect(ir, "define i8 @.sysy.identity(i8 %0)");
        expect(ir, "ret i8");
        expect(ir, "call i8 @.sysy.identity(i8 65)");
        expect(ir, "zext i8");
    }

    @Test
    public void testVoidFunctionImplicitReturn() {
        String ir = generate("""
                void nothing() {
                    int x = 1;
                }

                int main() {
                    nothing();
                    return 0;
                }
                """);

        expect(ir, "define void @.sysy.nothing()");
        expect(ir, "call void @.sysy.nothing()");
        expect(ir, "ret void");
    }

    @Test
    public void testVoidFunctionExplicitReturn() {
        String ir = generate("""
                void output(int x) {
                    put_int(x);
                    return;
                }

                int main() {
                    output(7);
                    return 0;
                }
                """);

        expect(ir, "define void @.sysy.output(i32 %0)");
        expect(ir, "call void @put_int(i32");
        expect(ir, "call void @.sysy.output(i32 7)");

        // 显式 return 不应再重复追加 ret void
        assertEquals(1, count(ir, "ret void"));
    }

    @Test
    public void testRecursiveFunction() {
        // 只验证 IR，不运行这个无限递归的函数。
        String ir = generate("""
                int recurse(int n) {
                    return recurse(n);
                }

                int main() {
                    return 0;
                }
                """);

        expect(ir, "define i32 @.sysy.recurse(i32 %0)");
        expect(ir, "call i32 @.sysy.recurse(i32");

        assertFalse(ir.contains("declare i32 @.sysy.recurse("));
    }

    @Test
    public void testNestedFunctionCalls() {
        String ir = generate("""
                int add(int a, int b) {
                    return a + b;
                }

                int main() {
                    return add(add(1, 2), 3);
                }
                """);

        expect(ir, "define i32 @.sysy.add(");
        assertEquals(2, count(ir, "call i32 @.sysy.add("));
    }

    @Test
    public void testArrayParameter() {
        String ir = generate("""
                int second(int a[]) {
                    return a[1];
                }

                int main() {
                    int values[3] = {10, 20, 30};
                    return second(values);
                }
                """);

        expect(ir, "define i32 @.sysy.second(i32* %0)");
        expect(ir, "getelementptr i32, i32* %0, i32 1");
        expect(ir, "call i32 @.sysy.second(i32* ");
    }

    @Test
    public void testArrayParameterForwarding() {
        String ir = generate("""
                int head(int a[]) {
                    return a[0];
                }

                int forward(int b[]) {
                    return head(b);
                }

                int main() {
                    int values[2] = {3, 4};
                    return forward(values);
                }
                """);

        expect(ir, "define i32 @.sysy.head(i32* %0)");
        expect(ir, "define i32 @.sysy.forward(i32* %0)");
        expect(ir, "call i32 @.sysy.head(i32* %0)");
        expect(ir, "call i32 @.sysy.forward(i32* ");
    }

    @Test
    public void testArrayParameterModification() {
        String ir = generate("""
                void change(int a[]) {
                    a[0] = 7;
                }

                int main() {
                    int values[2] = {1, 2};
                    change(values);
                    return values[0];
                }
                """);

        expect(ir, "define void @.sysy.change(i32* %0)");
        expect(ir, "getelementptr i32, i32* %0, i32 0");
        expect(ir, "store i32 7");
        expect(ir, "call void @.sysy.change(i32* ");
    }

    @Test
    public void testCharArrayParameter() {
        String ir = generate("""
                char first(char s[]) {
                    return s[0];
                }

                int main() {
                    char text[3] = "abc";
                    return (int)first(text);
                }
                """);

        expect(ir, "define i8 @.sysy.first(i8* %0)");
        expect(ir, "getelementptr i8, i8* %0, i32 0");
        expect(ir, "call i8 @.sysy.first(i8* ");
    }

    @Test
    public void testRuntimeFunctions() {
        String ir = generate("""
                int main() {
                    int x = get_int();
                    put_int(x);
                    put_char('A');
                    return 0;
                }
                """);

        expect(ir, "call i32 @get_int()");
        expect(ir, "call void @put_int(i32");
        expect(ir, "call void @put_char(i8 65)");
    }

    @Test
    public void testFunctionUsingGlobalVariable() {
        String ir = generate("""
                int global = 10;

                int increase(int x) {
                    return x + global;
                }

                int main() {
                    return increase(5);
                }
                """);

        expect(ir, "@.sysy.global = global i32 10");
        expect(ir, "define i32 @.sysy.increase(i32 %0)");
        expect(ir, "load i32, i32* @.sysy.global");
        expect(ir, "call i32 @.sysy.increase(i32 5)");
    }

    @Test
    public void testNestedBlockAndShadowing() {
        String ir = generate("""
                int f(int x) {
                    {
                        int x = 2;
                        put_int(x);
                    }
                    return x;
                }

                int main() {
                    return f(3);
                }
                """);

        expect(ir, "define i32 @.sysy.f(i32 %0)");
        expect(ir, "store i32 %0");
        expect(ir, "store i32 2");
        expect(ir, "call void @put_int(i32");

        // 形参 x 和内层局部变量 x 应有不同存储空间
        assertEquals(2, count(ir, "alloca i32"));
    }

    @Test
    public void testStaticLocalInFunction() {
        String ir = generate("""
                int next() {
                    static int x = 3;
                    x = x + 1;
                    return x;
                }

                int main() {
                    return next();
                }
                """);

        expect(ir, "@.static.0.x = global i32 3");
        expect(ir, "define i32 @.sysy.next()");
        expect(ir, "load i32, i32* @.static.0.x");
        expect(ir, "store i32");
        expect(ir, "call i32 @.sysy.next()");
    }
}
