package midend.ir.generator;

import frontend.ast.Node;
import frontend.ast.exp.Exp;
import frontend.ast.stmt.Stmt;
import frontend.ast.token.TokenNode;
import frontend.lexer.Token;
import frontend.lexer.TokenType;
import midend.ir.builder.IRBuilder;
import midend.ir.function.Function;
import midend.ir.global.GlobalVar;
import midend.ir.module.IRModule;
import midend.ir.runtime.RuntimeLib;
import midend.ir.type.IRTypes;
import midend.ir.value.ConstInt;
import midend.ir.value.ConstString;
import midend.ir.value.Value;

import java.nio.charset.StandardCharsets;
import java.util.*;

public class PrintGenerator {
    private ExprGenerator expr;
    private IRBuilder builder;
    private IRModule module;
    private RuntimeLib runtime;

    /**
     * 已经生成的字符串常量
     */
    private Map<String, GlobalVar> literalPool = new HashMap<>();

    public PrintGenerator(IRGenContext context, ExprGenerator expr) {
        this.expr = expr;
        this.builder = context.getBuilder();
        this.module = context.getModule();
        this.runtime = context.getRuntime();
    }

    /**
     * 'printf' '(' StringConst { ',' Exp } ')' ';'
     */
    public void genPrintf(Stmt stmt) {
        Token formatToken = null;
        List<Exp> arguments = new ArrayList<>();

        // 提取格式字符串和实参表达式
        for (Node child : stmt.getChildren()) {
            if (child instanceof TokenNode tokenNode) {
                Token token = tokenNode.getToken();

                if (token.getType() == TokenType.STRCON) {
                    formatToken = token;
                }
            }
            else if (child instanceof Exp exp) {
                arguments.add(exp);
            }
        }

        if (formatToken == null) {
            throw new IllegalStateException("Missing printf format string");
        }

        List<Value> values = new ArrayList<>();

        for (Exp arg : arguments) {
            values.add(expr.genExp(arg));
        }

        String format = formatToken.getContent();

        StringBuilder sb = new StringBuilder();
        int argIndex = 0;

        // 跳过引号
        for (int i = 1; i < format.length() - 1; i++) {
            char ch = format.charAt(i);
            if (ch == '\\') {
                if (i + 1 >= format.length() - 1
                        || format.charAt(i + 1) != 'n') {
                    throw new IllegalStateException("Invalid format escape");
                }
                sb.append('\n');
                i++;
            }
            else if (ch == '%') {
                if (i + 1 >= format.length() - 1) {
                    throw new IllegalStateException("Incomplete format specifier");
                }
                char specifier = format.charAt(++i);
                printLiteral(sb.toString());
                sb.setLength(0);

                if (argIndex >= values.size()) {
                    throw new IllegalStateException("Not enough printf args");
                }
                printArg(specifier, values.get(argIndex++));
            }
            else {
                sb.append(ch);
            }
        }
        // 输出剩余文本
        printLiteral(sb.toString());
        if (argIndex != values.size()) {
            throw new IllegalStateException("Too many printf arguments");
        }

    }

    // HELPER //
    /**
     * 根据格式符选择运行时输出函数
     */
    private void printArg(char specifier, Value value) {
        Function callee = switch (specifier) {
            case 'd' -> runtime.getPutInt();
            case 'c' -> runtime.getPutChar();
            case 's' -> runtime.getPutStr();
            default -> throw new IllegalStateException(
                    "Unsupported printf specifier: " + specifier
            );
        };

        // 防止生成类型不匹配的 LLVM IR
        if (!value.getType().equals(callee.getFuncType().getParamTypes().get(0))) {
            throw new IllegalStateException(
                    "Printf argument type mismatch: %" + specifier
            );
        }
        builder.buildCall(callee, List.of(value));
    }

    /**
     * 将普通文本变成一个以 \0 结尾的全局常量字符串，再调用 put_string
     */
    private void printLiteral(String text) {
        if (text.isEmpty()) {
            return;
        }

        GlobalVar global = literalPool.get(text);

        if (global == null) {
            byte[] content = text.getBytes(StandardCharsets.US_ASCII);

            // put_string 需要以 NUL 结尾
            byte[] bytes = Arrays.copyOf(content, content.length + 1);

            ConstString initializer = new ConstString(bytes);

            String name = ".printf.str." + literalPool.size();

            global = new GlobalVar(name, initializer.getType(), initializer, true);

            module.addGlobalVar(global);
            literalPool.put(text, global);
        }

        ConstInt zero = new ConstInt(IRTypes.I32, 0);

        // [N x i8]* → i8*
        Value strPtr = builder.buildGEP(global, List.of(zero, zero));

        builder.buildCall(runtime.getPutStr(), List.of(strPtr));
    }
}

