import backend.mips.MipsModule;
import backend.mips.lower.MipsGenerator;
import backend.mips.printer.MipsPrinter;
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
            return;
        }

        // LLVM IR 生成
        IRGenerator irGenerator = new IRGenerator(semanticAnalyzer.getSemanticModel());
        IRModule irModule = irGenerator.generateIR(root);

        IRPrinter irPrinter = new IRPrinter();
        String ir = irPrinter.print(irModule);

        // MIPS 生成
        MipsGenerator mipsGenerator = new MipsGenerator();
        MipsModule mipsModule = mipsGenerator.generate(irModule);

        MipsPrinter mipsPrinter = new MipsPrinter();
        String mips = mipsPrinter.print(mipsModule);

        FileIO.writeFile("mips.txt", mips);

    }
}