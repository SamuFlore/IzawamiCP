package midend.ir.printer;

import midend.ir.block.BasicBlock;
import midend.ir.function.Function;
import midend.ir.global.GlobalVar;
import midend.ir.instruct.*;
import midend.ir.module.IRModule;
import midend.ir.printer.IRPrinter;
import midend.ir.type.*;
import midend.ir.value.ConstInt;
import midend.ir.value.ConstZero;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static midend.ir.type.IRTypes.*;

public class IRPrinterTest {

    @Test
    public void testPrintModule() {
        IRModule module = new IRModule();

        // 1. 全局变量
        GlobalVar g = new GlobalVar(
                "g", I32, new ConstInt(I32, 10), false
        );
        module.addGlobalVar(g);

        // 2. 全局常量
        GlobalVar c = new GlobalVar(
                "c", I8, new ConstInt(I8, 65), true
        );
        module.addGlobalVar(c);

        // 3. 全局数组与零初始化
        ArrayType arrayType = new ArrayType(5, I32);

        GlobalVar arr = new GlobalVar(
                "arr", arrayType, new ConstZero(arrayType), false
        );
        module.addGlobalVar(arr);

        // 4. 外部函数声明：无参数
        Function getInt = new Function(
                "get_int",
                new FunctionType(I32, List.of())
        );
        module.addFunc(getInt);

        // 5. 外部函数声明：多个参数，包含指针类型
        Function getString = new Function(
                "get_string",
                new FunctionType(
                        VOID,
                        List.of(new PointerType(I8), I32)
                )
        );
        module.addFunc(getString);

        // 6. 有参数、有返回值的函数
        Function calc = new Function(
                "calc",
                new FunctionType(I32, List.of(I32, I32))
        );

        BasicBlock entry = new BasicBlock("entry");
        calc.addBasicBlock(entry);

        // alloca
        AllocaInstr ptr = new AllocaInstr(I32, "ptr");
        entry.addInstr(ptr);

        // store：将第一个形参存入局部变量
        entry.addInstr(
                new StoreInstr(calc.getArgs().get(0), ptr)
        );

        // load：读取局部变量
        LoadInstr a = new LoadInstr(ptr, "a");
        entry.addInstr(a);

        // load：读取全局变量
        LoadInstr b = new LoadInstr(g, "b");
        entry.addInstr(b);

        // 二元运算
        BinaryInstr sum = new BinaryInstr(
                BinaryOp.ADD, a, b, "sum"
        );
        entry.addInstr(sum);

        BinaryInstr result = new BinaryInstr(
                BinaryOp.MUL, sum,
                calc.getArgs().get(1), "result"
        );
        entry.addInstr(result);

        // 有返回值的 return
        entry.addInstr(new ReturnInstr(result));

        module.addFunc(calc);

        // 7. void 函数
        Function reset = new Function(
                "reset",
                new FunctionType(VOID, List.of())
        );

        BasicBlock resetEntry = new BasicBlock("entry");
        reset.addBasicBlock(resetEntry);

        resetEntry.addInstr(
                new StoreInstr(new ConstInt(I32, 0), g)
        );

        resetEntry.addInstr(new ReturnInstr());
        module.addFunc(reset);

        // 8. main 函数
        Function main = new Function(
                "main",
                new FunctionType(I32, List.of())
        );

        BasicBlock mainEntry = new BasicBlock("entry");
        main.addBasicBlock(mainEntry);

        mainEntry.addInstr(
                new ReturnInstr(new ConstInt(I32, 0))
        );

        module.addFunc(main);

        // 9. 输出并比较
        String actual = new IRPrinter().print(module);

        String expected = """
                @g = global i32 10
                @c = constant i8 65
                @arr = global [5 x i32] zeroinitializer

                declare i32 @get_int()

                declare void @get_string(i8* %0, i32 %1)

                define i32 @calc(i32 %0, i32 %1) {
                entry:
                \t%ptr = alloca i32
                \tstore i32 %0, i32* %ptr
                \t%a = load i32, i32* %ptr
                \t%b = load i32, i32* @g
                \t%sum = add i32 %a, %b
                \t%result = mul i32 %sum, %1
                \tret i32 %result
                }

                define void @reset() {
                entry:
                \tstore i32 0, i32* @g
                \tret void
                }

                define i32 @main() {
                entry:
                \tret i32 0
                }
                """;

        System.out.println(actual);

        assertEquals(expected, actual);
    }
}