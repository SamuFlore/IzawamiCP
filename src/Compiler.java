import frontend.ast.CompUnit;
import frontend.error.ErrorHandler;
import frontend.lexer.Lexer;
import frontend.lexer.Token;
import frontend.parser.Parser;
import frontend.parser.ParserOutput;
import io.FileIO;

import java.io.IOException;
import java.util.List;

public class Compiler {
    public static void main(String[] args) throws IOException {
        String src = FileIO.readFile("testfile.txt");
        ErrorHandler errorHandler = new ErrorHandler();

        // 词法
        Lexer lexer = new Lexer(src, errorHandler);
        List<Token> tokens = lexer.tokenize();

        // 语法
        Parser parser = new Parser(tokens, errorHandler);
        CompUnit root = parser.parseCompUnit();

        if (errorHandler.hasError()) {
            FileIO.writeFileByLine(
                    "error.txt",
                    errorHandler.sortErrors()
            );
        }
        else {
            FileIO.writeFileByLine(
                    "parser.txt",
                    ParserOutput.generateOutput(root)
            );
        }
    }
}