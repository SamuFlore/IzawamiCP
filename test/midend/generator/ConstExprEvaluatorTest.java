package midend.generator;

import frontend.ast.Node;
import frontend.ast.decl.ConstInitVal;
import frontend.ast.decl.InitVal;
import frontend.ast.exp.ConstExp;
import frontend.ast.exp.Exp;
import frontend.ast.exp.LVal;
import frontend.ast.token.TokenNode;
import frontend.error.ErrorHandler;
import frontend.lexer.Lexer;
import frontend.lexer.Token;
import frontend.lexer.TokenType;
import frontend.parser.Parser;
import frontend.semantic.SemanticModel;
import frontend.semantic.ValueType;
import frontend.semantic.symbol.Symbol;
import midend.ir.type.ArrayType;
import midend.ir.type.IRTypes;
import midend.ir.value.Const;
import midend.ir.value.ConstArray;
import midend.ir.value.ConstInt;
import midend.ir.value.ConstString;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;


public class ConstExprEvaluatorTest {

    /* ==================== Parser Helpers ==================== */

    private ConstExp parseConstExp(String source) {
        ErrorHandler errors = new ErrorHandler();
        List<Token> tokens = new Lexer(source, errors).tokenize();

        Parser parser = new Parser(tokens, errors);
        return parser.parseConstExp();
    }

    private Exp parseExp(String source) {
        ErrorHandler errors = new ErrorHandler();
        List<Token> tokens = new Lexer(source, errors).tokenize();

        Parser parser = new Parser(tokens, errors);
        return parser.parseExp();
    }

    private LVal parseLVal(String source) {
        ErrorHandler errors = new ErrorHandler();
        List<Token> tokens = new Lexer(source, errors).tokenize();

        Parser parser = new Parser(tokens, errors);
        return parser.parseLVal();
    }

    private ConstInitVal parseConstInitVal(String source) {
        ErrorHandler errors = new ErrorHandler();
        List<Token> tokens = new Lexer(source, errors).tokenize();

        Parser parser = new Parser(tokens, errors);
        return parser.parseConstInitVal();
    }

    private InitVal parseInitVal(String source) {
        ErrorHandler errors = new ErrorHandler();
        List<Token> tokens = new Lexer(source, errors).tokenize();

        Parser parser = new Parser(tokens, errors);
        return parser.parseInitVal();
    }

    private ConstExprEvaluator evaluator() {
        return new ConstExprEvaluator(new SemanticModel());
    }


    /* ==================== ConstExp ==================== */

    @Test
    public void testIntegerLiteral() {
        ConstInt value = evaluator()
                .evalConstExp(parseConstExp("123"));

        assertEquals(IRTypes.I32, value.getType());
        assertEquals(123, value.getValue());
    }

    @Test
    public void testCharLiteral() {
        ConstInt value = evaluator()
                .evalConstExp(parseConstExp("'A'"));

        assertEquals(IRTypes.I8, value.getType());
        assertEquals(65, value.getValue());
    }

    @Test
    public void testCharEscape() {
        ConstInt value = evaluator()
                .evalConstExp(parseConstExp("'\\n'"));

        assertEquals(IRTypes.I8, value.getType());
        assertEquals('\n', value.getValue());
    }

    @Test
    public void testArithmeticPrecedence() {
        ConstInt value = evaluator()
                .evalConstExp(parseConstExp("2 + 3 * 4 - 5 % 2"));

        assertEquals(IRTypes.I32, value.getType());
        assertEquals(13, value.getValue());
    }

    @Test
    public void testParentheses() {
        ConstInt value = evaluator()
                .evalConstExp(parseConstExp("(2 + 3) * 4"));

        assertEquals(IRTypes.I32, value.getType());
        assertEquals(20, value.getValue());
    }

    @Test
    public void testUnaryPlus() {
        ConstInt value = evaluator()
                .evalConstExp(parseConstExp("+42"));

        assertEquals(IRTypes.I32, value.getType());
        assertEquals(42, value.getValue());
    }

    @Test
    public void testUnaryMinus() {
        ConstInt value = evaluator()
                .evalConstExp(parseConstExp("-42"));

        assertEquals(IRTypes.I32, value.getType());
        assertEquals(-42, value.getValue());
    }

    @Test
    public void testLogicalNot() {
        ConstInt zero = evaluator()
                .evalConstExp(parseConstExp("!0"));

        ConstInt nonZero = evaluator()
                .evalConstExp(parseConstExp("!42"));

        assertEquals(IRTypes.I32, zero.getType());
        assertEquals(1, zero.getValue());

        assertEquals(IRTypes.I32, nonZero.getType());
        assertEquals(0, nonZero.getValue());
    }

    @Test
    public void testIntCast() {
        ConstInt value = evaluator()
                .evalConstExp(parseConstExp("(int)'A'"));

        assertEquals(IRTypes.I32, value.getType());
        assertEquals(65, value.getValue());
    }

    @Test
    public void testCharCast() {
        ConstInt value = evaluator()
                .evalConstExp(parseConstExp("(char)258"));

        assertEquals(IRTypes.I8, value.getType());
        assertEquals(2, value.getValue());
    }

    @Test
    public void testIntOverflowNormalization() {
        ConstInt value = evaluator()
                .evalConstExp(parseConstExp("2147483647 + 1"));

        assertEquals(IRTypes.I32, value.getType());
        assertEquals(-2147483648L, value.getValue());
    }

    @Test
    public void testCharNormalization() {
        ConstInt value = evaluator()
                .evalConstExp(parseConstExp("'A' - 'B'"));

        assertEquals(IRTypes.I8, value.getType());
        assertEquals(255, value.getValue());
    }

    @Test
    public void testDivisionAndModulo() {
        ConstInt div = evaluator()
                .evalConstExp(parseConstExp("17 / 5"));

        ConstInt mod = evaluator()
                .evalConstExp(parseConstExp("17 % 5"));

        assertEquals(3, div.getValue());
        assertEquals(2, mod.getValue());
    }


    /* ==================== Exp ==================== */

    @Test
    public void testOrdinaryExp() {
        ConstInt value = evaluator()
                .evalExp(parseExp("10 + 2 * 5"));

        assertEquals(IRTypes.I32, value.getType());
        assertEquals(20, value.getValue());
    }

    @Test
    public void testOrdinaryExpWithParentheses() {
        ConstInt value = evaluator()
                .evalExp(parseExp("(10 - 3) * (2 + 4)"));

        assertEquals(IRTypes.I32, value.getType());
        assertEquals(42, value.getValue());
    }


    /* ==================== ConstInitVal: scalar ==================== */

    @Test
    public void testConstIntInitVal() {
        Const value = evaluator().evalConstInitVal(
                parseConstInitVal("123"),
                IRTypes.I32
        );

        assertTrue(value instanceof ConstInt);

        ConstInt intValue = (ConstInt) value;
        assertEquals(IRTypes.I32, intValue.getType());
        assertEquals(123, intValue.getValue());
    }

    @Test
    public void testConstCharInitVal() {
        Const value = evaluator().evalConstInitVal(
                parseConstInitVal("'A'"),
                IRTypes.I8
        );

        assertTrue(value instanceof ConstInt);

        ConstInt charValue = (ConstInt) value;
        assertEquals(IRTypes.I8, charValue.getType());
        assertEquals(65, charValue.getValue());
    }

    @Test
    public void testConstInitValExpression() {
        Const value = evaluator().evalConstInitVal(
                parseConstInitVal("10 + 20 * 3"),
                IRTypes.I32
        );

        assertTrue(value instanceof ConstInt);
        assertEquals(70, ((ConstInt) value).getValue());
    }


    /* ==================== ConstInitVal: array ==================== */

    @Test
    public void testConstIntArrayInitVal() {
        Const value = evaluator().evalConstInitVal(
                parseConstInitVal("{1, 2, 3}"),
                new ArrayType(3, IRTypes.I32)
        );

        assertArrayEquals(
                new long[]{1, 2, 3},
                getIntElements(value)
        );
    }

    @Test
    public void testConstIntArrayZeroFill() {
        Const value = evaluator().evalConstInitVal(
                parseConstInitVal("{1, 2, 3}"),
                new ArrayType(5, IRTypes.I32)
        );

        assertArrayEquals(
                new long[]{1, 2, 3, 0, 0},
                getIntElements(value)
        );
    }

    @Test
    public void testConstIntArrayEmptyInitVal() {
        Const value = evaluator().evalConstInitVal(
                parseConstInitVal("{}"),
                new ArrayType(4, IRTypes.I32)
        );

        assertArrayEquals(
                new long[]{0, 0, 0, 0},
                getIntElements(value)
        );
    }

    @Test
    public void testConstIntArrayExpressionInitVal() {
        Const value = evaluator().evalConstInitVal(
                parseConstInitVal("{1 + 2, 3 * 4, 20 / 5}"),
                new ArrayType(3, IRTypes.I32)
        );

        assertArrayEquals(
                new long[]{3, 12, 4},
                getIntElements(value)
        );
    }

    @Test
    public void testConstCharArrayInitVal() {
        Const value = evaluator().evalConstInitVal(
                parseConstInitVal("{'a', 'b', 'c'}"),
                new ArrayType(3, IRTypes.I8)
        );

        assertArrayEquals(
                new long[]{'a', 'b', 'c'},
                getIntElements(value)
        );
    }

    @Test
    public void testConstCharArrayZeroFill() {
        Const value = evaluator().evalConstInitVal(
                parseConstInitVal("{'a', 'b'}"),
                new ArrayType(4, IRTypes.I8)
        );

        assertArrayEquals(
                new long[]{'a', 'b', 0, 0},
                getIntElements(value)
        );
    }


    /* ==================== String initialization ==================== */

    @Test
    public void testStringExactLength() {
        Const value = evaluator().evalConstInitVal(
                parseConstInitVal("\"abc\""),
                new ArrayType(3, IRTypes.I8)
        );

        assertTrue(value instanceof ConstString);
        assertEquals("c\"abc\"", value.toString());
    }

    @Test
    public void testStringEscape() {
        Const value = evaluator().evalConstInitVal(
                parseConstInitVal("\"a\\nb\""),
                new ArrayType(3, IRTypes.I8)
        );

        assertTrue(value instanceof ConstString);
        assertEquals("c\"a\\0Ab\"", value.toString());
    }

    @Test
    public void testStringShorterThanArray() {
        Const value = evaluator().evalConstInitVal(
                parseConstInitVal("\"abc\""),
                new ArrayType(5, IRTypes.I8)
        );

        assertArrayEquals(
                new long[]{'a', 'b', 'c', 0, 0},
                getIntElements(value)
        );
    }

    @Test
    public void testStringLongerThanArray() {
        Const value = evaluator().evalConstInitVal(
                parseConstInitVal("\"abc\""),
                new ArrayType(2, IRTypes.I8)
        );

        assertArrayEquals(
                new long[]{'a', 'b'},
                getIntElements(value)
        );
    }


    /* ==================== InitVal ==================== */

    @Test
    public void testOrdinaryScalarInitVal() {
        Const value = evaluator().evalInitVal(
                parseInitVal("10 + 2 * 3"),
                IRTypes.I32
        );

        assertTrue(value instanceof ConstInt);
        assertEquals(16, ((ConstInt) value).getValue());
    }

    @Test
    public void testOrdinaryArrayInitVal() {
        Const value = evaluator().evalInitVal(
                parseInitVal("{1 + 2, 3 * 4}"),
                new ArrayType(4, IRTypes.I32)
        );

        assertArrayEquals(
                new long[]{3, 12, 0, 0},
                getIntElements(value)
        );
    }

    @Test
    public void testOrdinaryEmptyArrayInitVal() {
        Const value = evaluator().evalInitVal(
                parseInitVal("{}"),
                new ArrayType(3, IRTypes.I32)
        );

        assertArrayEquals(
                new long[]{0, 0, 0},
                getIntElements(value)
        );
    }

    @Test
    public void testOrdinaryStringInitVal() {
        Const value = evaluator().evalInitVal(
                parseInitVal("\"abc\""),
                new ArrayType(5, IRTypes.I8)
        );

        assertArrayEquals(
                new long[]{'a', 'b', 'c', 0, 0},
                getIntElements(value)
        );
    }


    /* ==================== LVal ==================== */

    @Test
    public void testScalarConstLVal() {
        SemanticModel model = new SemanticModel();
        ConstExprEvaluator evaluator =
                new ConstExprEvaluator(model);

        LVal lval = parseLVal("x");

        Symbol symbol =
                Symbol.constSym("x", ValueType.INT, 1);

        model.bindSymbol(lval, symbol);
        evaluator.bind(
                symbol,
                new ConstInt(IRTypes.I32, 123)
        );

        ConstInt value = evaluator.evalLVal(lval);

        assertEquals(IRTypes.I32, value.getType());
        assertEquals(123, value.getValue());
    }

    @Test
    public void testConstArrayLVal() {
        SemanticModel model = new SemanticModel();
        ConstExprEvaluator evaluator =
                new ConstExprEvaluator(model);

        LVal lval = parseLVal("a[1]");

        Symbol symbol =
                Symbol.constSym("a", ValueType.INT_ARRAY, 1);

        model.bindSymbol(lval, symbol);

        evaluator.bind(
                symbol,
                new ConstArray(
                        new ArrayType(3, IRTypes.I32),
                        List.of(
                                new ConstInt(IRTypes.I32, 10),
                                new ConstInt(IRTypes.I32, 20),
                                new ConstInt(IRTypes.I32, 30)
                        )
                )
        );

        ConstInt value = evaluator.evalLVal(lval);

        assertEquals(IRTypes.I32, value.getType());
        assertEquals(20, value.getValue());
    }

    @Test
    public void testConstArrayLValWithConstantIndexExpression() {
        SemanticModel model = new SemanticModel();
        ConstExprEvaluator evaluator =
                new ConstExprEvaluator(model);

        LVal lval = parseLVal("a[1 + 1]");

        Symbol symbol =
                Symbol.constSym("a", ValueType.INT_ARRAY, 1);

        model.bindSymbol(lval, symbol);

        evaluator.bind(
                symbol,
                new ConstArray(
                        new ArrayType(4, IRTypes.I32),
                        List.of(
                                new ConstInt(IRTypes.I32, 10),
                                new ConstInt(IRTypes.I32, 20),
                                new ConstInt(IRTypes.I32, 30),
                                new ConstInt(IRTypes.I32, 40)
                        )
                )
        );

        ConstInt value = evaluator.evalLVal(lval);

        assertEquals(30, value.getValue());
    }

    @Test
    public void testConstArrayLValWithConstantVariableIndex() {
        SemanticModel model = new SemanticModel();
        ConstExprEvaluator evaluator =
                new ConstExprEvaluator(model);

        LVal lval = parseLVal("a[i + 1]");

        Symbol arraySymbol =
                Symbol.constSym("a", ValueType.INT_ARRAY, 1);

        Symbol indexSymbol =
                Symbol.constSym("i", ValueType.INT, 1);

        model.bindSymbol(lval, arraySymbol);

        LVal indexLVal = findLVal(lval, "i");
        assertNotNull(indexLVal);

        model.bindSymbol(indexLVal, indexSymbol);

        evaluator.bind(
                arraySymbol,
                new ConstArray(
                        new ArrayType(4, IRTypes.I32),
                        List.of(
                                new ConstInt(IRTypes.I32, 10),
                                new ConstInt(IRTypes.I32, 20),
                                new ConstInt(IRTypes.I32, 30),
                                new ConstInt(IRTypes.I32, 40)
                        )
                )
        );

        evaluator.bind(
                indexSymbol,
                new ConstInt(IRTypes.I32, 1)
        );

        ConstInt value = evaluator.evalLVal(lval);

        assertEquals(30, value.getValue());
    }

    @Test
    public void testConstStringLVal() {
        SemanticModel model = new SemanticModel();
        ConstExprEvaluator evaluator =
                new ConstExprEvaluator(model);

        LVal lval = parseLVal("s[1]");

        Symbol symbol =
                Symbol.constSym("s", ValueType.CHAR_ARRAY, 1);

        model.bindSymbol(lval, symbol);

        evaluator.bind(
                symbol,
                new ConstString(
                        new byte[]{'a', 'b', 'c'}
                )
        );

        ConstInt value = evaluator.evalLVal(lval);

        assertEquals(IRTypes.I8, value.getType());
        assertEquals('b', value.getValue());
    }


    /* ==================== Helpers ==================== */

    private long[] getIntElements(Const value) {
        assertTrue(
                "Expected ConstArray but got " + value.getClass(),
                value instanceof ConstArray
        );

        ConstArray array = (ConstArray) value;

        long[] result = new long[array.getElements().size()];

        for (int i = 0; i < result.length; i++) {
            Const element = array.getElements().get(i);

            assertTrue(
                    "Expected ConstInt element but got "
                            + element.getClass(),
                    element instanceof ConstInt
            );

            result[i] = ((ConstInt) element).getValue();
        }

        return result;
    }

    private LVal findLVal(Node node, String name) {
        if (node instanceof LVal lval) {
            Token token = findFirstToken(lval);

            if (token.getType() == TokenType.IDENFR
                    && token.getContent().equals(name)) {
                return lval;
            }
        }

        for (Node child : node.getChildren()) {
            LVal result = findLVal(child, name);

            if (result != null) {
                return result;
            }
        }

        return null;
    }

    private Token findFirstToken(Node node) {
        for (Node child : node.getChildren()) {
            if (child instanceof TokenNode tokenNode) {
                return tokenNode.getToken();
            }
        }

        throw new IllegalStateException(
                "Cannot find first token"
        );
    }
}