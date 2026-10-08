import frontend.error.ErrorHandler;
import frontend.lexer.Lexer;
import frontend.lexer.Token;
import io.FileIO;

import java.io.IOException;
import java.util.List;

public class Compiler {
    public static void main(String[] args) throws IOException {
        String src = FileIO.readFile("testfile.txt");
        ErrorHandler errorHandler = new ErrorHandler();

        Lexer lexer = new Lexer(src, errorHandler);
        List<Token> tokens = lexer.tokenize();

        if (errorHandler.hasError()) {
            FileIO.writeFileByLine(
                    "error.txt",
                    errorHandler.sortErrors()
            );
        }
        else {
            FileIO.writeFileByLine(
                    "lexer.txt",
                    tokens
            );
        }
    }
}