package frontend.semantic;

import frontend.ast.CompUnit;
import frontend.error.ErrorHandler;
import frontend.lexer.Lexer;
import frontend.lexer.Token;
import frontend.parser.Parser;
import frontend.semantic.symbol.SymbolOutput;
import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

public class SemanticAnalysisEndToEndTest {

    private Analysis analyze(String source) {
        ErrorHandler errors = new ErrorHandler();
        Lexer lexer = new Lexer(source, errors);
        List<Token> tokens = lexer.tokenize();
        Parser parser = new Parser(tokens, errors);
        CompUnit root = parser.parseCompUnit();

        SemanticAnalyzer analyzer = new SemanticAnalyzer(errors);
        analyzer.analyze(root);
        return new Analysis(analyzer, errors);
    }

    private List<String> errorLines(ErrorHandler errors) {
        return errors.sortErrors().stream().map(Object::toString).toList();
    }

    @Test
    public void validProgramEmitsExactSymbolsAcrossTypesAndScopes() {
        String source = """
                const int const_int = 1;
                const char const_char = 'a';
                const int const_ints[2] = {1, 2};
                const char const_chars[2] = {'a', 'b'};
                int global_int;
                char global_char;
                int global_ints[2];
                char global_chars[2];

                int collect(int p_int, char p_char, int p_ints[], char p_chars[]) {
                    static int static_int;
                    static char static_char;
                    static int static_ints[2];
                    static char static_chars[2];
                    const int local_const_int = 2;
                    const char local_const_char = 'z';
                    const int local_const_ints[2] = {3, 4};
                    const char local_const_chars[2] = {'x', 'y'};
                    int local_from_param = p_int;
                    {
                        int global_int;
                        global_int = p_int;
                    }
                    if (p_int > 0 && p_char != 'x') {
                        local_from_param = p_int;
                    }
                    switch (p_char) {
                        case 'a':
                            break;
                        default:
                            break;
                    }
                    put_int(p_int);
                    put_char(p_char);
                    put_string(p_chars);
                    get_string(p_chars, 2);
                    return local_from_param;
                }

                char char_func(char input) {
                    return input;
                }

                void void_func() {
                    return;
                }

                int main() {
                    int result;
                    result = collect(global_int, global_char, global_ints, global_chars);
                    result = get_int();
                    char_func('x');
                    get_char();
                    void_func();
                    return 0;
                }
                """;

        Analysis analysis = analyze(source);
        assertFalse("valid source should have no semantic errors", analysis.errors.hasError());
        assertEquals(List.of(
                "1 const_int ConstInt",
                "1 const_char ConstChar",
                "1 const_ints ConstIntArray",
                "1 const_chars ConstCharArray",
                "1 global_int Int",
                "1 global_char Char",
                "1 global_ints IntArray",
                "1 global_chars CharArray",
                "1 collect IntFunc",
                "1 char_func CharFunc",
                "1 void_func VoidFunc",
                "2 p_int Int",
                "2 p_char Char",
                "2 p_ints IntArray",
                "2 p_chars CharArray",
                "2 static_int StaticInt",
                "2 static_char StaticChar",
                "2 static_ints StaticIntArray",
                "2 static_chars StaticCharArray",
                "2 local_const_int ConstInt",
                "2 local_const_char ConstChar",
                "2 local_const_ints ConstIntArray",
                "2 local_const_chars ConstCharArray",
                "2 local_from_param Int",
                "3 global_int Int",
                "5 input Char",
                "7 result Int"
        ), SymbolOutput.generateOutput(analysis.analyzer.getSymbolManager()));
    }

    @Test
    public void oneCompilationReportsEverySemanticErrorFamilyInLineOrder() {
        String source = """
                int duplicate;
                int duplicate() { return 0; }
                int one(int n) { return n; }
                void forbidden_value() {
                    return 1;
                }
                int missing_return() {
                    int n;
                }
                int main() {
                    const int fixed = 1;
                    int x;
                    char c;
                    int numbers[2];
                    char chars[2];
                    missing = 1;
                    one();
                    x = c;
                    x = numbers;
                    if (numbers) { x = 1; }
                    fixed = 2;
                    printf("%d", c);
                    printf("%d", x, x);
                    break;
                    switch (x) {
                        case 'a':
                            break;
                        case 1:
                            break;
                        case 1:
                            break;
                        default:
                            break;
                        default:
                            break;
                    }
                    return 0;
                }
                """;

        Analysis analysis = analyze(source);
        assertEquals(List.of(
                "2 b",
                "5 f",
                "9 g",
                "16 c",
                "17 d",
                "18 e",
                "19 e",
                "20 e",
                "21 h",
                "22 e",
                "23 l",
                "24 m",
                "26 e",
                "30 n",
                "34 n"
        ), errorLines(analysis.errors));
    }

    @Test
    public void sameArityArrayArgumentsMustMatchExactly() {
        String source = """
                int take_int_array(int values[]) { return values[0]; }
                void take_char_array(char values[]) { return; }
                int take_int(int value) { return value; }
                int main() {
                    int scalar;
                    int int_array[2];
                    char char_array[2];
                    take_int_array(scalar);
                    take_char_array(int_array);
                    take_int_array(char_array);
                    take_int(int_array);
                    return 0;
                }
                """;

        Analysis analysis = analyze(source);
        assertEquals(List.of("8 e", "9 e", "10 e", "11 e"), errorLines(analysis.errors));
    }

    @Test
    public void nonVoidFunctionMustReturnAValue() {
        String source = """
                int missing_value() {
                    return;
                }
                int main() {
                    return 0;
                }
                """;

        Analysis analysis = analyze(source);
        assertEquals(List.of("2 e"), errorLines(analysis.errors));
    }

    private static class Analysis {
        private final SemanticAnalyzer analyzer;
        private final ErrorHandler errors;

        private Analysis(SemanticAnalyzer analyzer, ErrorHandler errors) {
            this.analyzer = analyzer;
            this.errors = errors;
        }
    }
}
