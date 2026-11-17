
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
}
