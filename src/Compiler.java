import backend.mips.MipsGenerator;
import backend.mips.MipsModule;
import backend.mips.operand.MipsOperand;
import backend.mips.printer.MipsPrinter;
import backend.optimize.MipsOptimizer;
import config.CPConfig;
import frontend.ast.CompUnit;
import frontend.error.ErrorHandler;
import frontend.lexer.Lexer;
import frontend.lexer.Token;
import frontend.parser.Parser;
import frontend.parser.ParserOutput;
import frontend.semantic.SemanticAnalyzer;
import frontend.semantic.symbol.SymbolOutput;
import io.FileIO;
import midend.generator.IRGenerator;
import midend.ir.IRModule;
import midend.optimize.IROptimizer;
import midend.printer.IRPrinter;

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

        // 优化前中间代码
        if (CPConfig.OUTPUT_IR) {
            FileIO.writeFile("llvm_ir_before.txt", irPrinter.print(irModule));
        }
        // 中间代码优化
        if (CPConfig.ENABLE_IR_OPTIM) {
            IROptimizer irOptimizer = new IROptimizer();
            irOptimizer.run(irModule);
        }
        // 优化后中间代码
        if (CPConfig.OUTPUT_IR) {
            FileIO.writeFile("llvm_ir_after.txt", irPrinter.print(irModule));
        }

        // MIPS 生成
        MipsGenerator mipsGenerator = new MipsGenerator();
        MipsModule mipsModule = mipsGenerator.generate(irModule);

        // MIPS 代码优化
        if (CPConfig.ENABLE_MIPS_OPTIM) {
            MipsOptimizer mipsOptimizer = new MipsOptimizer();
            mipsOptimizer.run(mipsModule);
        }
        // MIPS 输出
        MipsPrinter mipsPrinter = new MipsPrinter();
        String mips = mipsPrinter.print(mipsModule);

        FileIO.writeFile("mips.txt", mips);

    }
}