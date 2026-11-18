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

public class IRGeneratorTest {

    /**
     * Lexer → Parser → SemanticAnalyzer → IRGenerator
     *
     * IRGenerator 需要 SemanticModel，
     * 因此测试统一走完整前端流程。
     */
    private String generate(String source) {
        ErrorHandler errors = new ErrorHandler();

        Lexer lexer = new Lexer(source, errors);
        List<Token> tokens = lexer.tokenize();

        Parser parser = new Parser(tokens, errors);
        CompUnit root = parser.parseCompUnit();

        assertFalse(
                "Parser/Lexer produced errors: "
                        + errors.sortErrors(),
                errors.hasError()
        );

        SemanticAnalyzer analyzer =
                new SemanticAnalyzer(errors);

        analyzer.analyze(root);

        assertFalse(
                "Semantic analysis produced errors: "
                        + errors.sortErrors(),
                errors.hasError()
        );

        IRGenerator generator =
                new IRGenerator(analyzer.getSemanticModel());

        IRModule module = generator.generateIR(root);

        return new IRPrinter().print(module);
    }


    /* =========================================================
       main / return
       ========================================================= */

    @Test
    public void testMainReturnZero() {
        String source = """
            int main() {
                return 0;
            }
            """;

        String ir = generate(source);

        assertTrue(ir.contains("define i32 @main()"));
        assertTrue(ir.contains("entry:"));
        assertTrue(ir.contains("ret i32 0"));
    }

    @Test
    public void testMainReturnConstant() {
        String source = """
                int main() {
                    return 42;
                }
                """;

        String ir = generate(source);

        assertTrue(ir.contains(
                "\tret i32 42"
        ));
    }


    /* =========================================================
       Arithmetic expressions
       ========================================================= */

    @Test
    public void testArithmeticExpression() {
        String source = """
                int main() {
                    1 + 2 * 3 - 4;
                    (8 - 2) / 3 % 2;
                    return 0;
                }
                """;

        String ir = generate(source);

        // 2 * 3
        assertTrue(ir.contains(
                "%t0 = mul i32 2, 3"
        ));

        // 1 + (2 * 3)
        assertTrue(ir.contains(
                "%t1 = add i32 1, %t0"
        ));

        // (1 + 2 * 3) - 4
        assertTrue(ir.contains(
                "%t2 = sub i32 %t1, 4"
        ));

        // 8 - 2
        assertTrue(ir.contains(
                "%t3 = sub i32 8, 2"
        ));

        // (8 - 2) / 3
        assertTrue(ir.contains(
                "%t4 = sdiv i32 %t3, 3"
        ));

        // ((8 - 2) / 3) % 2
        assertTrue(ir.contains(
                "%t5 = srem i32 %t4, 2"
        ));

        assertTrue(ir.contains(
                "\tret i32 0"
        ));
    }

    @Test
    public void testCharArithmetic() {
        String source = """
                int main() {
                    'A' + 'B';
                    'A' * 'B';
                    'A' / 'B';
                    'A' % 'B';
                    return 0;
                }
                """;

        String ir = generate(source);

        assertTrue(ir.contains(
                "%t0 = add i8 65, 66"
        ));

        assertTrue(ir.contains(
                "%t1 = mul i8 65, 66"
        ));

        // char 是无符号类型
        assertTrue(ir.contains(
                "%t2 = udiv i8 65, 66"
        ));

        assertTrue(ir.contains(
                "%t3 = urem i8 65, 66"
        ));
    }


    /* =========================================================
       Unary expressions
       ========================================================= */

    @Test
    public void testUnaryOperators() {
        String source = """
                int main() {
                    +10;
                    -10;
                    !0;
                    !1;
                    return 0;
                }
                """;

        String ir = generate(source);

        // +10 不产生指令

        assertTrue(ir.contains(
                "%t0 = sub i32 0, 10"
        ));

        assertTrue(ir.contains(
                "%t1 = icmp eq i32 0, 0"
        ));

        assertTrue(ir.contains(
                "%t2 = zext i1 %t1 to i32"
        ));

        assertTrue(ir.contains(
                "%t3 = icmp eq i32 1, 0"
        ));

        assertTrue(ir.contains(
                "%t4 = zext i1 %t3 to i32"
        ));
    }


    /* =========================================================
       Type casts
       ========================================================= */

    @Test
    public void testTypeCast() {
        String source = """
                int main() {
                    (char)300;
                    (int)'A';
                    return 0;
                }
                """;

        String ir = generate(source);

        assertTrue(ir.contains(
                "%t0 = trunc i32 300 to i8"
        ));

        assertTrue(ir.contains(
                "%t1 = zext i8 65 to i32"
        ));
    }

    @Test
    public void testCharEscape() {
        String source = """
                int main() {
                    '\\n' + '\\t';
                    return 0;
                }
                """;

        String ir = generate(source);

        assertTrue(ir.contains(
                "%t0 = add i8 10, 9"
        ));
    }


    /* =========================================================
       Local variable
       ========================================================= */

    @Test
    public void testLocalIntVariableInitialization() {
        String source = """
                int main() {
                    int x = 42;
                    return x;
                }
                """;

        String ir = generate(source);

        assertTrue(ir.contains(
                "%t0 = alloca i32"
        ));

        assertTrue(ir.contains(
                "store i32 42, i32* %t0"
        ));

        assertTrue(ir.contains(
                "%t1 = load i32, i32* %t0"
        ));

        assertTrue(ir.contains(
                "ret i32 %t1"
        ));
    }

    @Test
    public void testLocalCharVariableInitialization() {
        String source = """
                int main() {
                    char c = 'A';
                    return (int)c;
                }
                """;

        String ir = generate(source);

        assertTrue(ir.contains(
                "%t0 = alloca i8"
        ));

        assertTrue(ir.contains(
                "store i8 65, i8* %t0"
        ));

        assertTrue(ir.contains(
                "%t1 = load i8, i8* %t0"
        ));

        assertTrue(ir.contains(
                "%t2 = zext i8 %t1 to i32"
        ));

        assertTrue(ir.contains(
                "ret i32 %t2"
        ));
    }

    @Test
    public void testLocalVariableWithoutInitialization() {
        String source = """
                int main() {
                    int x;
                    return 0;
                }
                """;

        String ir = generate(source);

        // 即使没有初值，也必须分配空间
        assertTrue(ir.contains(
                "%t0 = alloca i32"
        ));

        // 不能凭空生成 store
        assertFalse(ir.contains(
                "store i32"
        ));

        assertTrue(ir.contains(
                "ret i32 0"
        ));
    }


    /* =========================================================
       Assignment
       ========================================================= */

    @Test
    public void testAssignment() {
        String source = """
                int main() {
                    int x = 1;
                    x = 2 + 3;
                    return x;
                }
                """;

        String ir = generate(source);

        assertTrue(ir.contains(
                "%t0 = alloca i32"
        ));

        assertTrue(ir.contains(
                "store i32 1, i32* %t0"
        ));

        assertTrue(ir.contains(
                "%t1 = add i32 2, 3"
        ));

        assertTrue(ir.contains(
                "store i32 %t1, i32* %t0"
        ));

        assertTrue(ir.contains(
                "%t2 = load i32, i32* %t0"
        ));

        assertTrue(ir.contains(
                "ret i32 %t2"
        ));
    }

    @Test
    public void testCharAssignment() {
        String source = """
                int main() {
                    char c = 'A';
                    c = 'B';
                    return (int)c;
                }
                """;

        String ir = generate(source);

        assertTrue(ir.contains(
                "%t0 = alloca i8"
        ));

        assertTrue(ir.contains(
                "store i8 65, i8* %t0"
        ));

        assertTrue(ir.contains(
                "store i8 66, i8* %t0"
        ));

        assertTrue(ir.contains(
                "ret i32"
        ));
    }


    /* =========================================================
       Multiple local variables
       ========================================================= */

    @Test
    public void testMultipleLocalVariables() {
        String source = """
                int main() {
                    int a = 10;
                    int b = 20;
                    return a + b;
                }
                """;

        String ir = generate(source);

        // 两个 alloca 都应该存在
        assertTrue(ir.contains(
                "%t0 = alloca i32"
        ));

        assertTrue(ir.contains(
                "%t1 = alloca i32"
        ));

        assertTrue(ir.contains(
                "store i32 10, i32* %t0"
        ));

        assertTrue(ir.contains(
                "store i32 20, i32* %t1"
        ));

        assertTrue(ir.contains(
                "load i32, i32* %t0"
        ));

        assertTrue(ir.contains(
                "load i32, i32* %t1"
        ));

        assertTrue(ir.contains(
                "add i32"
        ));

        assertTrue(ir.contains(
                "ret i32"
        ));
    }


    /* =========================================================
       Expression + variable combination
       ========================================================= */

    @Test
    public void testVariableInArithmeticExpression() {
        String source = """
                int main() {
                    int x = 10;
                    int y = 20;
                    return x * 2 + y;
                }
                """;

        String ir = generate(source);

        assertTrue(ir.contains(
                "store i32 10"
        ));

        assertTrue(ir.contains(
                "store i32 20"
        ));

        assertTrue(ir.contains(
                "mul i32"
        ));

        assertTrue(ir.contains(
                "add i32"
        ));

        assertTrue(ir.contains(
                "ret i32"
        ));
    }
}