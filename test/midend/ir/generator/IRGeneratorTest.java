
package midend.ir.generator;

import frontend.ast.CompUnit;
import frontend.error.ErrorHandler;
import frontend.lexer.Lexer;
import frontend.parser.Parser;

import midend.ir.module.IRModule;
import midend.ir.printer.IRPrinter;

import org.junit.Test;

import static org.junit.Assert.*;

public class IRGeneratorTest {

    @Test
    public void testMainReturnZero() {
        String source = """
                int main() {
                    return 0;
                }
                """;

        ErrorHandler handler = new ErrorHandler();

        Lexer lexer = new Lexer(source, handler);
        Parser parser = new Parser(
                lexer.tokenize(), handler
        );

        CompUnit root = parser.parseCompUnit();
        assertFalse(handler.hasError());

        IRGenerator generator = new IRGenerator();
        IRModule module = generator.generateIR(root);

        String ir = new IRPrinter().print(module);

        assertTrue(ir.contains(
                "define i32 @main() {"
        ));
        assertTrue(ir.contains(
                "entry:\n\tret i32 0"
        ));
    }

    @Test
    public void testArithmeticExpression() {
        String source = """
            int main() {
                1 + 2 * 3 - 4;
                (8 - 2) / 3 % 2;
                (char)300;
                (int)'A';
                (char)255 / (char)2;
                -'A';
                '\\n' + '\\t';
                'A' % 'B';
                return 0;
            }
            """;

        ErrorHandler handler = new ErrorHandler();

        Lexer lexer = new Lexer(source, handler);
        Parser parser = new Parser(
                lexer.tokenize(), handler
        );

        CompUnit root = parser.parseCompUnit();
        assertFalse(handler.hasError());

        IRModule module = new IRGenerator().generateIR(root);
        String ir = new IRPrinter().print(module);

        System.out.println(ir);

        // 运算优先级
        assertTrue(ir.contains("%t0 = mul i32 2, 3"));
        assertTrue(ir.contains("%t1 = add i32 1, %t0"));
        assertTrue(ir.contains("%t2 = sub i32 %t1, 4"));

        // 括号与左结合
        assertTrue(ir.contains("%t3 = sub i32 8, 2"));
        assertTrue(ir.contains("%t4 = sdiv i32 %t3, 3"));
        assertTrue(ir.contains("%t5 = srem i32 %t4, 2"));

        // 类型转换
        assertTrue(ir.contains("%t6 = trunc i32 300 to i8"));
        assertTrue(ir.contains("%t7 = zext i8 65 to i32"));

        // 无符号除法
        assertTrue(ir.contains("%t8 = trunc i32 255 to i8"));
        assertTrue(ir.contains("%t9 = trunc i32 2 to i8"));
        assertTrue(ir.contains("%t10 = udiv i8 %t8, %t9"));

        // 一元负号
        assertTrue(ir.contains("%t11 = sub i8 0, 65"));

        // 转义字符
        assertTrue(ir.contains("%t12 = add i8 10, 9"));

        // 无符号取模
        assertTrue(ir.contains("%t13 = urem i8 65, 66"));

        assertTrue(ir.contains("ret i32 0"));
    }
}
