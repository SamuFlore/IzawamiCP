
package midend.ir.generator;

import frontend.ast.CompUnit;
import frontend.error.ErrorHandler;
import frontend.lexer.Lexer;
import frontend.lexer.Token;
import frontend.parser.Parser;
import frontend.semantic.SemanticAnalyzer;
import midend.ir.block.BasicBlock;
import midend.ir.function.Function;
import midend.ir.instruct.BranchInstr;
import midend.ir.instruct.CallInstr;
import midend.ir.instruct.Instruction;
import midend.ir.instruct.UnreachableInstr;
import midend.ir.module.IRModule;
import midend.ir.printer.IRPrinter;
import org.junit.Test;

import java.util.List;
import java.util.stream.Collectors;

import static org.junit.Assert.*;

public class IRGeneratorControlFlowTest {

    private IRModule generate(String source) {
        ErrorHandler errors = new ErrorHandler();

        List<Token> tokens =
                new Lexer(source, errors).tokenize();

        CompUnit root =
                new Parser(tokens, errors).parseCompUnit();

        assertFalse(
                "Lexical or syntax errors: " + errors.sortErrors(),
                errors.hasError()
        );

        SemanticAnalyzer analyzer =
                new SemanticAnalyzer(errors);
        analyzer.analyze(root);

        assertFalse(
                "Semantic errors: " + errors.sortErrors(),
                errors.hasError()
        );

        return new IRGenerator(
                analyzer.getSemanticModel()
        ).generateIR(root);
    }

    private String print(IRModule module) {
        return new IRPrinter().print(module);
    }

    private Function findFunction(IRModule module, String name) {
        return module.getFuncs().stream()
                .filter(f -> name.equals(f.getName()))
                .findFirst()
                .orElseThrow();
    }

    private List<BasicBlock> blocks(
            Function function,
            String prefix
    ) {
        return function.getBasicBlocks().stream()
                .filter(b -> b.getName().startsWith(prefix))
                .collect(Collectors.toList());
    }

    private boolean calls(BasicBlock block, String functionName) {
        for (Instruction instruction : block.getInstructions()) {
            if (instruction instanceof CallInstr call
                    && functionName.equals(call.getCallee().getName())) {
                return true;
            }
        }
        return false;
    }

    private void assertAllTerminated(IRModule module) {
        for (Function function : module.getFuncs()) {
            if (function.isDeclare()) {
                continue;
            }

            for (BasicBlock block : function.getBasicBlocks()) {
                assertTrue(
                        "Unterminated block: "
                                + function.getName() + "/"
                                + block.getName()
                                + "\n" + print(module),
                        block.isTerminated()
                );
            }
        }
    }

    @Test
    public void testIfWithoutElse() {
        IRModule module = generate("""
                int main() {
                    int x = 1;
                    if (x) {
                        put_int(10);
                    }
                    return 0;
                }
                """);

        String ir = print(module);

        assertTrue(ir.contains("if.then."));
        assertTrue(ir.contains("if.end."));
        assertTrue(ir.contains("icmp ne i32"));
        assertTrue(ir.contains("call void @put_int(i32 10)"));

        assertAllTerminated(module);
    }

    @Test
    public void testIfElse() {
        IRModule module = generate("""
                int main() {
                    int x = 1;
                    if (x) {
                        put_int(1);
                    } else {
                        put_int(2);
                    }
                    return 0;
                }
                """);

        String ir = print(module);

        assertTrue(ir.contains("if.then."));
        assertTrue(ir.contains("if.else."));
        assertTrue(ir.contains("if.end."));

        assertAllTerminated(module);
    }

    @Test
    public void testBothIfBranchesReturn() {
        IRModule module = generate("""
                int f(int x) {
                    if (x) {
                        return 1;
                    } else {
                        return 2;
                    }
                    return 0;
                }

                int main() {
                    return 0;
                }
                """);

        Function f = findFunction(module, "f");

        // 两侧都 return，不应再生成空的汇合块
        assertTrue(blocks(f, "if.end.").isEmpty());

        assertAllTerminated(module);
    }

    @Test
    public void testSignedAndUnsignedComparison() {
        IRModule module = generate("""
                int main() {
                    int x = -1;
                    char c = 'a';

                    if (x < 1) {
                        put_int(1);
                    }

                    if (c < 'z') {
                        put_int(2);
                    }

                    return 0;
                }
                """);

        String ir = print(module);

        assertTrue(ir.contains("icmp slt i32"));
        assertTrue(ir.contains("icmp ult i8"));

        assertAllTerminated(module);
    }

    @Test
    public void testEqualityAndLogicalNot() {
        IRModule module = generate("""
                int main() {
                    int x = 0;

                    if (x == 0) {
                        put_int(1);
                    }

                    if (x != 1) {
                        put_int(2);
                    }

                    if (!x) {
                        put_int(3);
                    }

                    return 0;
                }
                """);

        String ir = print(module);

        assertTrue(ir.contains("icmp eq i32"));
        assertTrue(ir.contains("icmp ne i32"));

        assertAllTerminated(module);
    }

    @Test
    public void testShortCircuitAnd() {
        IRModule module = generate("""
                int side() {
                    put_int(9);
                    return 1;
                }

                int main() {
                    if (0 && side()) {
                        put_int(1);
                    }
                    return 0;
                }
                """);

        Function main = findFunction(module, "main");

        List<BasicBlock> rhsBlocks =
                blocks(main, "land.rhs.");

        assertEquals(1, rhsBlocks.size());

        // side() 必须位于短路判断的右操作数块中
        assertTrue(calls(rhsBlocks.get(0), "side"));

        // 不能在入口块无条件执行 side()
        assertFalse(calls(main.getBasicBlocks().get(0), "side"));

        assertAllTerminated(module);
    }

    @Test
    public void testShortCircuitOr() {
        IRModule module = generate("""
                int side() {
                    put_int(9);
                    return 1;
                }

                int main() {
                    if (1 || side()) {
                        put_int(1);
                    }
                    return 0;
                }
                """);

        Function main = findFunction(module, "main");

        List<BasicBlock> rhsBlocks =
                blocks(main, "lor.rhs.");

        assertEquals(1, rhsBlocks.size());
        assertTrue(calls(rhsBlocks.get(0), "side"));
        assertFalse(calls(main.getBasicBlocks().get(0), "side"));

        assertAllTerminated(module);
    }

    @Test
    public void testWhileLoop() {
        IRModule module = generate("""
                int main() {
                    int x = 0;

                    while (x < 3) {
                        x = x + 1;
                    }

                    return 0;
                }
                """);

        String ir = print(module);

        assertTrue(ir.contains("while.cond."));
        assertTrue(ir.contains("while.body."));
        assertTrue(ir.contains("while.end."));
        assertTrue(ir.contains("br label %while.cond."));

        assertAllTerminated(module);
    }

    @Test
    public void testWhileBreakContinue() {
        IRModule module = generate("""
                int main() {
                    int i = 0;

                    while (i < 10) {
                        i = i + 1;

                        if (i == 3) {
                            continue;
                        }

                        if (i == 7) {
                            break;
                        }
                    }

                    return 0;
                }
                """);

        String ir = print(module);

        assertTrue(ir.contains("while.cond."));
        assertTrue(ir.contains("while.end."));
        assertTrue(ir.contains("br label %while.end."));
        assertTrue(ir.contains("br label %while.cond."));

        assertAllTerminated(module);
    }

    @Test
    public void testSwitchFallthrough() {
        IRModule module = generate("""
                int main() {
                    int x = 1;

                    switch (x) {
                        case 1:
                            put_int(1);
                        case 2:
                            put_int(2);
                            break;
                        default:
                            put_int(3);
                    }

                    return 0;
                }
                """);

        Function main = findFunction(module, "main");

        List<BasicBlock> cases =
                blocks(main, "switch.case.");

        assertEquals(3, cases.size());

        // case 1 无 break，应顺序进入 case 2
        assertTrue(
                cases.get(0).getTerminator()
                        instanceof BranchInstr
        );

        BranchInstr branch =
                (BranchInstr) cases.get(0).getTerminator();

        assertFalse(branch.isConditional());
        assertSame(cases.get(1), branch.getTarget());

        // case 2 有 break，应跳到 switch.end
        BranchInstr secondBranch =
                (BranchInstr) cases.get(1).getTerminator();

        assertTrue(
                secondBranch.getTarget().getName()
                        .startsWith("switch.end.")
        );

        assertAllTerminated(module);
    }

    @Test
    public void testDefaultInMiddle() {
        IRModule module = generate("""
                int main() {
                    int x = 3;

                    switch (x) {
                        case 1:
                            put_int(1);
                            break;
                        default:
                            put_int(9);
                        case 2:
                            put_int(2);
                            break;
                    }

                    return 0;
                }
                """);

        Function main = findFunction(module, "main");

        List<BasicBlock> cases =
                blocks(main, "switch.case.");

        assertEquals(3, cases.size());

        // default 没有 break，应贯穿到后面的 case 2
        BranchInstr branch =
                (BranchInstr) cases.get(1).getTerminator();

        assertSame(cases.get(2), branch.getTarget());

        assertAllTerminated(module);
    }

    @Test
    public void testSwitchWithoutDefault() {
        IRModule module = generate("""
                int main() {
                    int x = 5;

                    switch (x) {
                        case 1:
                            put_int(1);
                            break;
                    }

                    return 0;
                }
                """);

        String ir = print(module);

        assertTrue(ir.contains("switch.test.")
                || ir.contains("switch.case."));
        assertTrue(ir.contains("switch.end."));

        assertAllTerminated(module);
    }

    @Test
    public void testCharSwitch() {
        IRModule module = generate("""
                int main() {
                    char c = 'a';

                    switch (c) {
                        case 'a':
                            put_int(1);
                            break;
                        default:
                            put_int(0);
                    }

                    return 0;
                }
                """);

        assertTrue(print(module).contains("icmp eq i8"));

        assertAllTerminated(module);
    }

    @Test
    public void testSwitchAllBranchesReturn() {
        IRModule module = generate("""
                int choose(int x) {
                    switch (x) {
                        case 1:
                            return 10;
                        default:
                            return 20;
                    }

                    return 0;
                }

                int main() {
                    return 0;
                }
                """);

        Function choose = findFunction(module, "choose");

        boolean hasUnreachable = choose.getBasicBlocks()
                .stream()
                .flatMap(b -> b.getInstructions().stream())
                .anyMatch(i -> i instanceof UnreachableInstr);

        assertTrue(hasUnreachable);
        assertAllTerminated(module);
    }

    @Test
    public void testContinueInsideSwitchInWhile() {
        IRModule module = generate("""
                int main() {
                    int x = 0;

                    while (x < 3) {
                        switch (x) {
                            case 0:
                                x = x + 1;
                                continue;
                            default:
                                break;
                        }

                        x = x + 1;
                    }

                    return 0;
                }
                """);

        Function main = findFunction(module, "main");

        List<BasicBlock> cases =
                blocks(main, "switch.case.");

        assertEquals(2, cases.size());

        // continue 应跳到外围 while 的条件块
        BranchInstr continueBranch =
                (BranchInstr) cases.get(0).getTerminator();

        assertTrue(
                continueBranch.getTarget().getName()
                        .startsWith("while.cond.")
        );

        // default 中的 break 应跳出 switch
        BranchInstr breakBranch =
                (BranchInstr) cases.get(1).getTerminator();

        assertTrue(
                breakBranch.getTarget().getName()
                        .startsWith("switch.end.")
        );

        assertAllTerminated(module);
    }
}
