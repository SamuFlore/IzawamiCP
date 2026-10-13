package frontend.parser;

import frontend.ast.Node;
import frontend.ast.block.Block;
import frontend.ast.decl.ConstDecl;
import frontend.ast.decl.Decl;
import frontend.ast.decl.VarDecl;
import frontend.ast.exp.AddExp;
import frontend.ast.exp.Cond;
import frontend.ast.exp.ConstExp;
import frontend.ast.exp.Exp;
import frontend.ast.exp.MulExp;
import frontend.ast.exp.Number;
import frontend.ast.exp.PrimaryExp;
import frontend.ast.func.FuncFParam;
import frontend.ast.func.FuncFParams;
import frontend.ast.func.FuncType;
import frontend.ast.stmt.Stmt;
import frontend.ast.token.TokenNode;
import frontend.error.ErrorHandler;
import frontend.lexer.Lexer;
import frontend.lexer.Token;
import frontend.lexer.TokenType;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.*;

public class ParserTest {

    private static class ParseResult {
        final Exp root;
        final List<Token> tokens;
        final ErrorHandler handler;
        final List<String> output;

        ParseResult(Exp root, List<Token> tokens, ErrorHandler handler) {
            this.root = root;
            this.tokens = tokens;
            this.handler = handler;
            this.output = ParserOutput.generateOutput(root);
        }
    }

    private ParseResult parseExp(String source) {
        ErrorHandler handler = new ErrorHandler();
        List<Token> tokens = new Lexer(source, handler).tokenize();
        Parser parser = new Parser(tokens, handler);
        return new ParseResult(parser.parseExp(), tokens, handler);
    }

    // 验证无错误，并且解析结果包含输入中的全部真实 Token。
    // 这样可以发现 Parser 只解析了表达式前缀、遗漏后续 Token 的问题。
    private void assertSuccess(ParseResult result) {
        assertFalse("不应产生编译错误", result.handler.hasError());

        List<String> expectedTokens = new ArrayList<>();
        for (Token token : result.tokens) {
            if (token.getType() != TokenType.EOF && token.getType() != TokenType.ERROR) {
                expectedTokens.add(token.toString());
            }
        }

        List<String> actualTokens = new ArrayList<>();
        for (String line : result.output) {
            if (!line.startsWith("<")) {
                actualTokens.add(line);
            }
        }

        assertEquals("Token 输出有遗漏或顺序错误", expectedTokens, actualTokens);
        assertEquals("<Exp>", result.output.get(result.output.size() - 1));
    }

    // JUnit 4 没有 assertInstanceOf，用这个方法同时断言和转换节点类型。
    private <T extends Node> T assertNodeType(Node node, Class<T> expectedType) {
        assertTrue("预期节点类型为 " + expectedType.getSimpleName()
                        + "，实际为 " + node.getClass().getSimpleName(),
                expectedType.isInstance(node));
        return expectedType.cast(node);
    }

    private void assertOperator(Node node, TokenType expectedType) {
        TokenNode tokenNode = assertNodeType(node, TokenNode.class);
        assertEquals(expectedType, tokenNode.getToken().getType());
    }

    // ===== 保留并加强原有测试 =====

    @Test
    public void testParseNumber() {
        ErrorHandler handler = new ErrorHandler();

        Number intRoot = new Parser(new Lexer("1234", handler).tokenize(), handler)
                .parseNumber();
        Number charRoot = new Parser(new Lexer("'a'", handler).tokenize(), handler)
                .parseNumber();

        assertEquals(List.of("INTCON 1234", "<Number>"),
                ParserOutput.generateOutput(intRoot));
        assertEquals(List.of("CHARCON 'a'", "<Number>"),
                ParserOutput.generateOutput(charRoot));
        assertFalse(handler.hasError());
    }

    @Test
    public void testPrimaryExpNumber() {
        ErrorHandler handler = new ErrorHandler();
        List<Token> tokens = new Lexer("123", handler).tokenize();
        PrimaryExp root = new Parser(tokens, handler).parsePrimaryExp();

        assertEquals(List.of("INTCON 123", "<Number>", "<PrimaryExp>"),
                ParserOutput.generateOutput(root));
        assertFalse(handler.hasError());
    }

    @Test
    public void testPrimaryExpLVal() {
        ErrorHandler handler = new ErrorHandler();
        List<Token> tokens = new Lexer("abc", handler).tokenize();
        PrimaryExp root = new Parser(tokens, handler).parsePrimaryExp();

        assertEquals(List.of("IDENFR abc", "<LVal>", "<PrimaryExp>"),
                ParserOutput.generateOutput(root));
        assertFalse(handler.hasError());
    }

    @Test
    public void testExp() {
        // 原版本调用 parsePrimaryExp() 只能解析开头的 1。
        // 这里改为 parseExp()，并检查输入的所有 Token 均出现在输出中。
        ParseResult result = parseExp("1+2*3");
        assertSuccess(result);
    }

    // ===== 运算符优先级、结合性 =====

    @Test
    public void testOperatorPrecedence() {
        ParseResult result = parseExp("1 + 2 * 3");
        assertSuccess(result);

        AddExp add = assertNodeType(result.root.getChildren().get(0), AddExp.class);
        assertEquals(3, add.getChildren().size());
        assertOperator(add.getChildren().get(1), TokenType.PLUS);

        MulExp right = assertNodeType(add.getChildren().get(2), MulExp.class);
        assertEquals(3, right.getChildren().size());
        assertOperator(right.getChildren().get(1), TokenType.MULT);
    }

    @Test
    public void testSubtractionLeftAssociativity() {
        ParseResult result = parseExp("1 - 2 - 3");
        assertSuccess(result);

        AddExp outer = assertNodeType(result.root.getChildren().get(0), AddExp.class);
        AddExp inner = assertNodeType(outer.getChildren().get(0), AddExp.class);

        assertEquals(3, outer.getChildren().size());
        assertEquals(3, inner.getChildren().size());
        assertOperator(outer.getChildren().get(1), TokenType.MINU);
        assertOperator(inner.getChildren().get(1), TokenType.MINU);
        assertEquals(3, Collections.frequency(result.output, "<AddExp>"));
    }

    @Test
    public void testDivisionLeftAssociativity() {
        ParseResult result = parseExp("8 / 4 / 2");
        assertSuccess(result);

        AddExp add = assertNodeType(result.root.getChildren().get(0), AddExp.class);
        MulExp outer = assertNodeType(add.getChildren().get(0), MulExp.class);
        MulExp inner = assertNodeType(outer.getChildren().get(0), MulExp.class);

        assertEquals(3, outer.getChildren().size());
        assertEquals(3, inner.getChildren().size());
        assertOperator(outer.getChildren().get(1), TokenType.DIV);
        assertOperator(inner.getChildren().get(1), TokenType.DIV);
        assertEquals(3, Collections.frequency(result.output, "<MulExp>"));
    }

    // ===== 单目运算、括号、数组 =====

    @Test
    public void testUnaryExpression() {
        ParseResult result = parseExp("-a + b");
        assertSuccess(result);

        assertTrue(result.output.contains("MINU -"));
        assertEquals(1, Collections.frequency(result.output, "<UnaryOp>"));
        assertEquals(2, Collections.frequency(result.output, "<LVal>"));
    }

    @Test
    public void testParenthesizedExpression() {
        ParseResult result = parseExp("(1 + 2) * 3");
        assertSuccess(result);

        assertTrue(result.output.contains("LPARENT ("));
        assertTrue(result.output.contains("RPARENT )"));

        AddExp add = assertNodeType(result.root.getChildren().get(0), AddExp.class);
        MulExp mul = assertNodeType(add.getChildren().get(0), MulExp.class);
        assertEquals(3, mul.getChildren().size());
        assertOperator(mul.getChildren().get(1), TokenType.MULT);
    }

    @Test
    public void testArrayIndex() {
        ParseResult result = parseExp("arr[1 + 2]");
        assertSuccess(result);

        assertTrue(result.output.contains("IDENFR arr"));
        assertTrue(result.output.contains("LBRACK ["));
        assertTrue(result.output.contains("RBRACK ]"));
        assertTrue(result.output.contains("<LVal>"));
        assertEquals(2, Collections.frequency(result.output, "<Exp>"));
    }

    @Test
    public void testNestedUnaryExpression() {
        ParseResult result = parseExp("-(-a)");
        assertSuccess(result);

        assertEquals(2, Collections.frequency(result.output, "<UnaryOp>"));
        assertEquals(2, Collections.frequency(result.output, "MINU -"));
    }

    // ===== 函数调用、类型转换 =====

    @Test
    public void testFunctionCallWithArgs() {
        ParseResult result = parseExp("f(1, 2 + 3)");
        assertSuccess(result);

        assertTrue(result.output.contains("IDENFR f"));
        assertTrue(result.output.contains("COMMA ,"));
        assertEquals(1, Collections.frequency(result.output, "<FuncRParams>"));
        assertEquals(3, Collections.frequency(result.output, "<Exp>"));
    }

    @Test
    public void testFunctionCallWithoutArgs() {
        ParseResult result = parseExp("get_int()");
        assertSuccess(result);

        assertTrue(result.output.contains("IDENFR get_int"));
        assertTrue(result.output.contains("LPARENT ("));
        assertTrue(result.output.contains("RPARENT )"));
        assertFalse(result.output.contains("<FuncRParams>"));
    }

    @Test
    public void testTypeCast() {
        ParseResult result = parseExp("(int)'a'");
        assertSuccess(result);

        assertTrue(result.output.contains("INTTK int"));
        assertTrue(result.output.contains("CHARCON 'a'"));
        assertFalse(result.output.contains("<BType>"));
    }

    // ===== 语法错误 i/j/k 中当前表达式阶段可测试的 j、k =====

    @Test
    public void testMissingRightBracket() {
        ParseResult result = parseExp("arr[1 + 2");

        assertTrue(result.handler.hasError());
        assertEquals(1, result.handler.sortErrors().size());
        assertEquals("1 k", result.handler.sortErrors().get(0).toString());
    }

    @Test
    public void testMissingRightParenthesis() {
        ParseResult result = parseExp("f(1, 2");

        assertTrue(result.handler.hasError());
        assertEquals(1, result.handler.sortErrors().size());
        assertEquals("1 j", result.handler.sortErrors().get(0).toString());
    }

    @Test
    public void testConstExp() {
        ErrorHandler handler = new ErrorHandler();
        List<Token> tokens = new Lexer("1 + 2 * 3", handler).tokenize();

        Parser parser = new Parser(tokens, handler);
        ConstExp root = parser.parseConstExp();

        List<String> output = ParserOutput.generateOutput(root);

        assertFalse(handler.hasError());
        assertEquals("<ConstExp>", output.get(output.size() - 1));
        assertFalse(output.contains("<Exp>"));
    }

    @Test
    public void testCondPrecedence() {
        ErrorHandler handler = new ErrorHandler();
        String src = "a < b && c != d || !e";

        List<Token> tokens = new Lexer(src, handler).tokenize();
        Parser parser = new Parser(tokens, handler);

        Cond root = parser.parseCond();
        List<String> output = ParserOutput.generateOutput(root);

        assertFalse(handler.hasError());
        assertEquals("<Cond>", output.get(output.size() - 1));

        // 只有一个 ||，所以有两个 LOrExp
        assertEquals(2, Collections.frequency(output, "<LOrExp>"));

        // 一个 &&，加上另一个 || 操作数中的 LAndExp
        assertEquals(3, Collections.frequency(output, "<LAndExp>"));

        assertTrue(output.contains("AND &&"));
        assertTrue(output.contains("OR ||"));
        assertTrue(output.contains("NOT !"));

        // 确保所有 Token 都进入语法树
        List<String> expectedTokens = new java.util.ArrayList<>();
        for (Token token : tokens) {
            if (token.getType() != frontend.lexer.TokenType.EOF) {
                expectedTokens.add(token.toString());
            }
        }

        List<String> actualTokens = new java.util.ArrayList<>();
        for (String line : output) {
            if (!line.startsWith("<")) {
                actualTokens.add(line);
            }
        }

        assertEquals(expectedTokens, actualTokens);
    }

    @Test
    public void testRelExpLeftAssociativity() {
        ErrorHandler handler = new ErrorHandler();
        Parser parser = new Parser(
                new Lexer("a < b <= c", handler).tokenize(),
                handler
        );

        Cond root = parser.parseCond();
        List<String> output = ParserOutput.generateOutput(root);

        assertFalse(handler.hasError());
        assertEquals(3, Collections.frequency(output, "<RelExp>"));
    }

    @Test
    public void testEqExpLeftAssociativity() {
        ErrorHandler handler = new ErrorHandler();
        Parser parser = new Parser(
                new Lexer("a == b != c", handler).tokenize(),
                handler
        );

        Cond root = parser.parseCond();
        List<String> output = ParserOutput.generateOutput(root);

        assertFalse(handler.hasError());
        assertEquals(3, Collections.frequency(output, "<EqExp>"));
    }

    @Test
    public void testLogicAssociativity() {
        ErrorHandler handler = new ErrorHandler();
        Parser parser = new Parser(
                new Lexer("a && b && c || d || e", handler).tokenize(),
                handler
        );

        Cond root = parser.parseCond();
        List<String> output = ParserOutput.generateOutput(root);

        assertFalse(handler.hasError());
        assertEquals(3, Collections.frequency(output, "<LOrExp>"));
        assertEquals(5, Collections.frequency(output, "<LAndExp>"));
    }


    @Test
    public void testConstDecl() {
        String src = "const int N = 10, A[3] = {1, 2, 3};";
        ErrorHandler handler = new ErrorHandler();
        Parser parser = new Parser(
                new Lexer(src, handler).tokenize(), handler);

        ConstDecl root = parser.parseConstDecl();
        List<String> output = ParserOutput.generateOutput(root);

        assertFalse(handler.hasError());
        assertEquals("<ConstDecl>", output.get(output.size() - 1));
        assertEquals(2, Collections.frequency(output, "<ConstDef>"));
        assertEquals(2, Collections.frequency(output, "<ConstInitVal>"));
        assertEquals(5, Collections.frequency(output, "<ConstExp>"));
        assertFalse(output.contains("<BType>"));
    }

    @Test
    public void testStaticVarDecl() {
        String src = "static char str[20] = \"hello\";";
        ErrorHandler handler = new ErrorHandler();
        Parser parser = new Parser(
                new Lexer(src, handler).tokenize(), handler);

        VarDecl root = parser.parseVarDecl();
        List<String> output = ParserOutput.generateOutput(root);

        assertFalse(handler.hasError());
        assertEquals("<VarDecl>", output.get(output.size() - 1));
        assertTrue(output.contains("STATICTK static"));
        assertTrue(output.contains("STRCON \"hello\""));
        assertEquals(1, Collections.frequency(output, "<VarDef>"));
        assertEquals(1, Collections.frequency(output, "<InitVal>"));
    }

    @Test
    public void testMultipleVarDef() {
        String src = "int a, b = 2, arr[3] = {1, 2, 3};";
        ErrorHandler handler = new ErrorHandler();
        Parser parser = new Parser(
                new Lexer(src, handler).tokenize(), handler);

        VarDecl root = parser.parseVarDecl();
        List<String> output = ParserOutput.generateOutput(root);

        assertFalse(handler.hasError());
        assertEquals(3, Collections.frequency(output, "<VarDef>"));
        assertEquals(2, Collections.frequency(output, "<InitVal>"));
        assertEquals(4, Collections.frequency(output, "<Exp>"));
        assertEquals(1, Collections.frequency(output, "<ConstExp>"));
    }

    @Test
    public void testDeclWrapper() {
        ErrorHandler handler = new ErrorHandler();
        Parser parser = new Parser(
                new Lexer("const int a = 1;", handler).tokenize(),
                handler);

        Decl root = parser.parseDecl();
        List<String> output = ParserOutput.generateOutput(root);

        assertFalse(handler.hasError());
        assertEquals("<ConstDecl>", output.get(output.size() - 1));
        assertFalse(output.contains("<Decl>"));
        assertFalse(output.contains("<BType>"));
    }

    @Test
    public void testMissingSemicolonInVarDecl() {
        String src = "int a = 1\nint b = 2;";
        ErrorHandler handler = new ErrorHandler();
        Parser parser = new Parser(
                new Lexer(src, handler).tokenize(), handler);

        parser.parseVarDecl();
        parser.parseVarDecl();

        assertEquals(1, handler.sortErrors().size());
        assertEquals("1 i", handler.sortErrors().get(0).toString());
    }

    @Test
    public void testMissingRightBracketInVarDef() {
        String src = "int a[3 = 1;";
        ErrorHandler handler = new ErrorHandler();
        Parser parser = new Parser(
                new Lexer(src, handler).tokenize(), handler);

        parser.parseVarDecl();

        assertEquals(1, handler.sortErrors().size());
        assertEquals("1 k", handler.sortErrors().get(0).toString());
    }


    @Test
    public void testFuncType() {
        String[] sources = {"void", "int", "char"};
        String[] expected = {
                "VOIDTK void",
                "INTTK int",
                "CHARTK char"
        };

        for (int i = 0; i < sources.length; i++) {
            ErrorHandler handler = new ErrorHandler();
            Parser parser = new Parser(
                    new Lexer(sources[i], handler).tokenize(),
                    handler
            );

            FuncType root = parser.parseFuncType();

            assertFalse(handler.hasError());
            assertEquals(
                    List.of(expected[i], "<FuncType>"),
                    ParserOutput.generateOutput(root)
            );
        }
    }

    @Test
    public void testFuncFParam() {
        ErrorHandler handler = new ErrorHandler();
        Parser parser = new Parser(
                new Lexer("int arr[]", handler).tokenize(),
                handler
        );

        FuncFParam root = parser.parseFuncFParam();

        assertFalse(handler.hasError());
        assertEquals(
                List.of(
                        "INTTK int",
                        "IDENFR arr",
                        "LBRACK [",
                        "RBRACK ]",
                        "<FuncFParam>"
                ),
                ParserOutput.generateOutput(root)
        );
    }

    @Test
    public void testFuncFParams() {
        ErrorHandler handler = new ErrorHandler();
        Parser parser = new Parser(
                new Lexer("int a, char b[], int c", handler).tokenize(),
                handler
        );

        FuncFParams root = parser.parseFuncFParams();

        assertFalse(handler.hasError());

        assertEquals(
                List.of(
                        "INTTK int",
                        "IDENFR a",
                        "<FuncFParam>",
                        "COMMA ,",
                        "CHARTK char",
                        "IDENFR b",
                        "LBRACK [",
                        "RBRACK ]",
                        "<FuncFParam>",
                        "COMMA ,",
                        "INTTK int",
                        "IDENFR c",
                        "<FuncFParam>",
                        "<FuncFParams>"
                ),
                ParserOutput.generateOutput(root)
        );
    }

    @Test
    public void testMissingRBrackInFuncFParam() {
        ErrorHandler handler = new ErrorHandler();
        Parser parser = new Parser(
                new Lexer("char arr[, int x", handler).tokenize(),
                handler
        );

        FuncFParams root = parser.parseFuncFParams();

        assertEquals(1, handler.sortErrors().size());
        assertEquals(
                "1 k",
                handler.sortErrors().get(0).toString()
        );

        // 出错后仍能继续解析第二个参数
        List<String> output = ParserOutput.generateOutput(root);
        assertEquals(
                2,
                java.util.Collections.frequency(
                        output, "<FuncFParam>"
                )
        );
    }


    @Test
    public void testBlockWithDeclarations() {
        String src = """
            {
                int a = 1;
                a = a + 1;
                return a;
            }
            """;

        ErrorHandler handler = new ErrorHandler();
        Parser parser = new Parser(
                new Lexer(src, handler).tokenize(), handler);

        Block root = parser.parseBlock();
        List<String> output = ParserOutput.generateOutput(root);

        assertFalse(handler.hasError());
        assertEquals("<Block>", output.get(output.size() - 1));
        assertTrue(output.contains("<VarDecl>"));
        assertEquals(2, Collections.frequency(output, "<Stmt>"));
        assertFalse(output.contains("<BlockItem>"));
        assertFalse(output.contains("<Decl>"));
    }

    @Test
    public void testAssignmentAndExpressionStmt() {
        String[] sources = {
                "arr[1 + 2] = 3;",
                "arr[1 + 2] + 3;",
                "f(1);",
                ";"
        };

        Stmt.StmtType[] kinds = {
                Stmt.StmtType.ASSIGN,
                Stmt.StmtType.EXP,
                Stmt.StmtType.EXP,
                Stmt.StmtType.EXP
        };

        for (int i = 0; i < sources.length; i++) {
            ErrorHandler handler = new ErrorHandler();
            Parser parser = new Parser(
                    new Lexer(sources[i], handler).tokenize(),
                    handler
            );

            Stmt root = parser.parseStmt();

            assertFalse(sources[i], handler.hasError());
            assertEquals(kinds[i], root.getStmtType());
            assertEquals(
                    "<Stmt>",
                    ParserOutput.generateOutput(root)
                            .get(ParserOutput.generateOutput(root).size() - 1)
            );
        }
    }

    @Test
    public void testNestedIfElse() {
        String src = "if (a) if (b) x = 1; else x = 2;";

        ErrorHandler handler = new ErrorHandler();
        Parser parser = new Parser(
                new Lexer(src, handler).tokenize(), handler);

        Stmt root = parser.parseStmt();
        List<String> output = ParserOutput.generateOutput(root);

        assertFalse(handler.hasError());
        assertEquals(Stmt.StmtType.IF, root.getStmtType());

        // 外层 if 没有 else；内层 if 有 else
        assertEquals(5, root.getChildren().size());
        Stmt inner = (Stmt) root.getChildren().get(4);
        assertEquals(Stmt.StmtType.IF, inner.getStmtType());
        assertEquals(7, inner.getChildren().size());

        assertEquals(4, Collections.frequency(output, "<Stmt>"));
        assertEquals(1, Collections.frequency(output, "ELSETK else"));
    }

    @Test
    public void testWhileAndSwitch() {
        String src = """
            {
                while (x > 0) x = x - 1;
                switch (x) {
                    case 1:
                        break;
                    case 'a':
                        continue;
                    default:
                        return 0;
                }
            }
            """;

        ErrorHandler handler = new ErrorHandler();
        Parser parser = new Parser(
                new Lexer(src, handler).tokenize(), handler);

        Block root = parser.parseBlock();
        List<String> output = ParserOutput.generateOutput(root);

        assertFalse(handler.hasError());
        assertEquals(3, Collections.frequency(output, "<CaseStmt>"));
        assertTrue(output.contains("WHILETK while"));
        assertTrue(output.contains("SWITCHTK switch"));
        assertTrue(output.contains("CHARCON 'a'"));
        assertEquals("<Block>", output.get(output.size() - 1));
    }

    @Test
    public void testMissingSemicolonInStmt() {
        String src = """
            {
                a = 1
                a = 2;
            }
            """;

        ErrorHandler handler = new ErrorHandler();
        Parser parser = new Parser(
                new Lexer(src, handler).tokenize(), handler);

        Block root = parser.parseBlock();

        assertEquals(1, handler.sortErrors().size());
        assertEquals("2 i", handler.sortErrors().get(0).toString());

        List<String> output = ParserOutput.generateOutput(root);
        assertEquals(2, Collections.frequency(output, "<Stmt>"));
    }

    @Test
    public void testMissingRParentInIf() {
        String src = "if (a > 0 { return a; }";

        ErrorHandler handler = new ErrorHandler();
        Parser parser = new Parser(
                new Lexer(src, handler).tokenize(), handler);

        parser.parseStmt();

        assertEquals(1, handler.sortErrors().size());
        assertEquals("1 j", handler.sortErrors().get(0).toString());
    }

    @Test
    public void testMissingRBrackInAssignment() {
        String src = "arr[1 + 2 = 3;";

        ErrorHandler handler = new ErrorHandler();
        Parser parser = new Parser(
                new Lexer(src, handler).tokenize(), handler);

        Stmt root = parser.parseStmt();

        assertEquals(Stmt.StmtType.ASSIGN, root.getStmtType());
        assertEquals(1, handler.sortErrors().size());
        assertEquals("1 k", handler.sortErrors().get(0).toString());
    }



}
