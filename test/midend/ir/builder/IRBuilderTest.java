package midend.ir.builder;

import midend.ir.block.BasicBlock;
import midend.ir.function.Function;
import midend.ir.instruct.BinaryOp;
import midend.ir.module.IRModule;
import midend.ir.printer.IRPrinter;
import midend.ir.type.ArrayType;
import midend.ir.type.FunctionType;
import midend.ir.type.IRTypes;
import midend.ir.type.PointerType;
import midend.ir.value.ConstInt;
import midend.ir.value.Value;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.*;
import static midend.ir.type.IRTypes.*;

public class IRBuilderTest {

    @Test
    public void testBuildFunction() {

        // 1. 创建 Module
        IRModule module = new IRModule();

        // 2. 创建函数：int add(int, int)
        Function function = new Function(
                "add",
                new FunctionType(
                        I32,
                        List.of(I32, I32)
                )
        );

        module.addFunc(function);

        // 3. 创建 Builder
        IRBuilder builder = new IRBuilder();
        builder.setCurFunc(function);

        // 4. 创建基本块
        BasicBlock entry = builder.createBlock("entry");
        builder.setInsertPoint(entry);

        // 5. 创建 alloca
        Value ptr = builder.buildAlloca(I32);

        // 6. 创建 store
        builder.buildStore(
                function.getArgs().get(0),
                ptr
        );

        // 7. 创建 load
        Value value = builder.buildLoad(ptr);

        // 8. 创建二元运算
        Value sum = builder.buildBinary(
                BinaryOp.ADD,
                value,
                function.getArgs().get(1)
        );

        // 9. 创建 return
        builder.buildRet(sum);

        // 10. 检查临时变量名称
        assertEquals("t0", ptr.getName());
        assertEquals("t1", value.getName());
        assertEquals("t2", sum.getName());

        // 11. 检查指令数量
        assertEquals(5, entry.getInstructions().size());

        // 12. 检查基本块已经终结
        assertTrue(entry.isTerminated());

        // 13. 使用 IRPrinter 输出
        String actual = new IRPrinter().print(module);

        String expected = """
                define i32 @add(i32 %0, i32 %1) {
                entry:
                \t%t0 = alloca i32
                \tstore i32 %0, i32* %t0
                \t%t1 = load i32, i32* %t0
                \t%t2 = add i32 %t1, %1
                \tret i32 %t2
                }
                """;

        assertEquals(expected, actual);
    }

    @Test
    public void testCannotInsertAfterReturn() {

        Function function = new Function(
                "main",
                new FunctionType(I32, List.of())
        );

        IRBuilder builder = new IRBuilder();
        builder.setCurFunc(function);

        BasicBlock entry = builder.createBlock("entry");
        builder.setInsertPoint(entry);

        builder.buildRet(new ConstInt(I32, 0));

        // ret 之后不能再添加指令
        try {
            builder.buildRet(new ConstInt(I32, 1));
            fail("Should not add instruction after ret");
        }
        catch (IllegalArgumentException expected) {
            assertTrue(entry.isTerminated());
        }
    }

    @Test
    public void testsetCurFuncClearsInsertPoint() {

        Function function1 = new Function(
                "func1",
                new FunctionType(VOID, List.of())
        );

        Function function2 = new Function(
                "func2",
                new FunctionType(VOID, List.of())
        );

        IRBuilder builder = new IRBuilder();

        builder.setCurFunc(function1);

        BasicBlock entry = builder.createBlock("entry");
        builder.setInsertPoint(entry);

        // 切换函数
        builder.setCurFunc(function2);

        // 此时尚未设置新的插入位置
        try {
            builder.buildRet();
            fail("Should not insert without insertion point");
        }
        catch (IllegalArgumentException expected) {
            // 预期行为
        }
    }

    @Test
    public void testGEP() {
        IRModule module = new IRModule();
        IRBuilder builder = new IRBuilder();

        // int read(int a[], int i) { return a[i]; }
        Function read = new Function(
                "read",
                new FunctionType(
                        IRTypes.I32,
                        List.of(
                                new PointerType(IRTypes.I32),
                                IRTypes.I32
                        )
                )
        );

        module.addFunc(read);
        builder.setCurFunc(read);
        builder.setInsertPoint(builder.createBlock("entry"));

        Value ptr = builder.buildGEP(
                read.getArgs().get(0),
                List.of(read.getArgs().get(1))
        );

        assertEquals(new PointerType(IRTypes.I32), ptr.getType());

        Value result = builder.buildLoad(ptr);
        builder.buildRet(result);

        // int main()
        Function main = new Function(
                "main",
                new FunctionType(IRTypes.I32, List.of())
        );

        module.addFunc(main);
        builder.setCurFunc(main);
        builder.setInsertPoint(builder.createBlock("entry"));

        Value array = builder.buildAlloca(
                new ArrayType(4, IRTypes.I32)
        );

        ConstInt zero = new ConstInt(IRTypes.I32, 0);
        ConstInt two = new ConstInt(IRTypes.I32, 2);

        // a[2] = 42;
        Value element = builder.buildGEP(
                array, List.of(zero, two)
        );

        assertEquals(new PointerType(IRTypes.I32), element.getType());

        builder.buildStore(
                new ConstInt(IRTypes.I32, 42), element
        );

        // 数组退化为首元素指针
        Value first = builder.buildGEP(
                array, List.of(zero, zero)
        );

        // read(a, 2);
        builder.buildCall(read, List.of(first, two));
        builder.buildRet(zero);

        String ir = new IRPrinter().print(module);

        String expected = """
            define i32 @read(i32* %0, i32 %1) {
            entry:
            \t%t0 = getelementptr i32, i32* %0, i32 %1
            \t%t1 = load i32, i32* %t0
            \tret i32 %t1
            }

            define i32 @main() {
            entry:
            \t%t2 = alloca [4 x i32]
            \t%t3 = getelementptr [4 x i32], [4 x i32]* %t2, i32 0, i32 2
            \tstore i32 42, i32* %t3
            \t%t4 = getelementptr [4 x i32], [4 x i32]* %t2, i32 0, i32 0
            \t%t5 = call i32 @read(i32* %t4, i32 2)
            \tret i32 0
            }
            """;

        assertEquals(expected.strip(), ir.strip());
    }
}
