import frontend.ast.CompUnit;
import frontend.error.ErrorHandler;
import frontend.lexer.Lexer;
import frontend.lexer.Token;
import frontend.parser.Parser;
import frontend.parser.ParserOutput;
import frontend.semantic.SemanticAnalyzer;
import frontend.semantic.SymbolOutput;
import io.FileIO;
import midend.ir.generator.IRGenerator;
import midend.ir.module.IRModule;
import midend.ir.printer.IRPrinter;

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

        // 语义
        SemanticAnalyzer semanticAnalyzer = new SemanticAnalyzer(errorHandler);
        semanticAnalyzer.analyze(root);

        // 错误处理
        if (errorHandler.hasError()) {
            FileIO.writeFileByLine(
                    "error.txt",
                    errorHandler.sortErrors()
            );
        }

        // LLVM IR 生成
        IRGenerator generator = new IRGenerator(semanticAnalyzer.getSemanticModel());
        IRModule module = generator.generateIR(root);

        IRPrinter printer = new IRPrinter();
        String ir = printer.print(module);

        FileIO.writeFile("llvm_ir.txt", ir);

    }
}