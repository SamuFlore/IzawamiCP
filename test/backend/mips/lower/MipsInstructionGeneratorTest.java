
package backend.mips.lower;

import backend.mips.MipsModule;
import backend.mips.instr.MipsOpcode;
import backend.mips.layout.TypeLayout;
import backend.mips.operand.MipsReg;
import backend.mips.printer.MipsPrinter;
import backend.mips.stackframe.*;
import backend.mips.value.StackValueAccess;
import backend.mips.value.ValueAccess;

import midend.ir.block.BasicBlock;
import midend.ir.function.Function;
import midend.ir.global.GlobalVar;
import midend.ir.instruct.*;
import midend.ir.type.*;
import midend.ir.value.*;

import org.junit.Test;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.*;

public class MipsInstructionGeneratorTest {

    private final TypeLayout typeLayout = new TypeLayout();

    @Test
    public void testAllocaDoesNotGenerateInstructions() {
        AllocaInstr obj = new AllocaInstr(IRTypes.I32, "p");

        String asm = lower(obj);

        assertEquals(".data\n\n.text\n", asm);
    }

    @Test
    public void testAllBinaryOperations() {
        for (BinaryOp op : BinaryOp.values()) {
            BinaryInstr instr = new BinaryInstr(
                    op,
                    intConst(9),
                    intConst(2),
                    "result"
            );

            String asm = lower(instr);

            assertContains(asm, "li $t0, 9");
            assertContains(asm, "li $t1, 2");

            switch (op) {
                case ADD -> assertContains(
                        asm, "addu $t2, $t0, $t1"
                );
                case SUB -> assertContains(
                        asm, "subu $t2, $t0, $t1"
                );
                case MUL -> assertContains(
                        asm, "mul $t2, $t0, $t1"
                );
                case SDIV -> {
                    assertContains(asm, "div $t0, $t1");
                    assertContains(asm, "mflo $t2");
                }
                case UDIV -> {
                    assertContains(asm, "divu $t0, $t1");
                    assertContains(asm, "mflo $t2");
                }
                case SREM -> {
                    assertContains(asm, "div $t0, $t1");
                    assertContains(asm, "mfhi $t2");
                }
                case UREM -> {
                    assertContains(asm, "divu $t0, $t1");
                    assertContains(asm, "mfhi $t2");
                }
            }

            // 计算结果写回当前 IR Value 的栈槽
            assertContains(asm, "sw $t2, 0($fp)");
        }
    }

    @Test
    public void testAllComparisonPredicates() {
        for (ICmpPredicate predicate : ICmpPredicate.values()) {
            ICmpInstr instr = new ICmpInstr(
                    predicate,
                    intConst(7),
                    intConst(3),
                    "cmp"
            );

            String asm = lower(instr);

            switch (predicate) {
                case EQ -> {
                    assertContains(asm, "xor $t2, $t0, $t1");
                    assertContains(asm, "sltiu $t2, $t2, 1");
                }
                case NE -> {
                    assertContains(asm, "xor $t2, $t0, $t1");
                    assertContains(asm, "sltu $t2, $zero, $t2");
                }
                case SLT -> assertContains(
                        asm, "slt $t2, $t0, $t1"
                );
                case SGT -> assertContains(
                        asm, "slt $t2, $t1, $t0"
                );
                case SLE -> {
                    assertContains(asm, "slt $t2, $t1, $t0");
                    assertContains(asm, "xori $t2, $t2, 1");
                }
                case SGE -> {
                    assertContains(asm, "slt $t2, $t0, $t1");
                    assertContains(asm, "xori $t2, $t2, 1");
                }
                case ULT -> assertContains(
                        asm, "sltu $t2, $t0, $t1"
                );
                case UGT -> assertContains(
                        asm, "sltu $t2, $t1, $t0"
                );
                case ULE -> {
                    assertContains(asm, "sltu $t2, $t1, $t0");
                    assertContains(asm, "xori $t2, $t2, 1");
                }
                case UGE -> {
                    assertContains(asm, "sltu $t2, $t0, $t1");
                    assertContains(asm, "xori $t2, $t2, 1");
                }
            }

            assertContains(asm, "sw $t2, 0($fp)");
        }
    }

    @Test
    public void testTruncAndZext() {
        CastInstr trunc = new CastInstr(
                CastOp.TRUNC,
                intConst(300),
                IRTypes.I8,
                "trunc"
        );

        CastInstr zext = new CastInstr(
                CastOp.ZEXT,
                trunc,
                IRTypes.I32,
                "zext"
        );

        String asm = lower(trunc, zext);

        // trunc i32 300 to i8
        // 300 & 255 = 44
        assertContains(asm, "li $t0, 300");
        assertContains(asm, "andi $t0, $t0, 255");

        // zext 直接加载规范化的 i8 值并保存为 i32
        assertContains(asm, "lw $t0, 0($fp)");
        assertContains(asm, "sw $t0, 4($fp)");

        assertEquals(
                1,
                countOccurrences(asm, "andi $t0, $t0, 255")
        );
    }

    @Test
    public void testCharLoadAndStore() {
        AllocaInstr ptr = new AllocaInstr(IRTypes.I8, "c");
        StoreInstr store = new StoreInstr(
                new ConstInt(IRTypes.I8, 255),
                ptr
        );
        LoadInstr load = new LoadInstr(ptr, "loaded");

        String asm = lower(ptr, store, load);

        assertContains(asm, "li $t0, 255");
        assertContains(asm, "sb $t0, 0($t1)");
        assertContains(asm, "lbu $t1, 0($t0)");

        // char 的 SSA 结果仍保存到 4 字节 StackSlot
        assertContains(asm, "sw $t1, 4($fp)");

        assertFalse(asm.contains("\tlb "));
    }

    @Test
    public void testIntegerLoadAndStore() {
        AllocaInstr ptr = new AllocaInstr(IRTypes.I32, "n");
        StoreInstr store = new StoreInstr(intConst(42), ptr);
        LoadInstr load = new LoadInstr(ptr, "loaded");

        String asm = lower(ptr, store, load);

        assertContains(asm, "li $t0, 42");
        assertContains(asm, "sw $t0, 0($t1)");
        assertContains(asm, "lw $t1, 0($t0)");
        assertContains(asm, "sw $t1, 4($fp)");
    }

    @Test
    public void testPointerLoadAndStore() {
        PointerType ptrType = new PointerType(IRTypes.I8);

        Function function = function(IRTypes.VOID, ptrType);
        BasicBlock entry = block(function);

        AllocaInstr ptrSlot = new AllocaInstr(
                ptrType, "ptrSlot"
        );

        StoreInstr store = new StoreInstr(
                function.getArgs().get(0), ptrSlot
        );

        LoadInstr load = new LoadInstr(ptrSlot, "loaded");

        entry.addInstr(ptrSlot);
        entry.addInstr(store);
        entry.addInstr(load);

        String asm = lower(function);

        // 指针本身也是 32 位数据
        assertContains(asm, "lw $t0, 4($fp)");
        assertContains(asm, "sw $t0, 0($t1)");
        assertContains(asm, "lw $t1, 0($t0)");
        assertContains(asm, "sw $t1, 8($fp)");
    }

    @Test
    public void testBooleanMemoryAccess() {
        AllocaInstr ptr = new AllocaInstr(IRTypes.I1, "flag");

        StoreInstr store = new StoreInstr(
                new ConstInt(IRTypes.I1, 1), ptr
        );

        LoadInstr load = new LoadInstr(ptr, "loaded");

        String asm = lower(ptr, store, load);

        assertContains(asm, "sb $t0, 0($t1)");
        assertContains(asm, "lbu $t1, 0($t0)");
    }

    @Test
    public void testMultiDimensionalGEP() {
        // int a[2][3]
        ArrayType arrayType = new ArrayType(
                2, new ArrayType(3, IRTypes.I32)
        );

        AllocaInstr array = new AllocaInstr(
                arrayType, "array"
        );

        // a[1][2] 对应 GEP 索引 0, 1, 2
        GEPInstr gep = new GEPInstr(
                array,
                List.of(
                        intConst(0),
                        intConst(1),
                        intConst(2)
                ),
                "element"
        );

        String asm = lower(array, gep);

        // 第一层：整个数组 24 字节
        // 第二层：一行 12 字节
        // 第三层：一个 int 4 字节
        assertContains(asm, "li $t2, 24");
        assertContains(asm, "li $t2, 12");
        assertContains(asm, "li $t2, 4");

        assertEquals(
                3,
                countOccurrences(asm, "mul $t1, $t1, $t2")
        );

        assertEquals(
                3,
                countOccurrences(asm, "addu $t0, $t0, $t1")
        );

        // GEP 的结果是地址，保存到对应 StackSlot
        assertContains(asm, "sw $t0, 24($fp)");
    }

    @Test
    public void testDynamicGEPIndex() {
        Function function = function(
                IRTypes.VOID, IRTypes.I32
        );
        BasicBlock entry = block(function);

        AllocaInstr array = new AllocaInstr(
                new ArrayType(5, IRTypes.I32),
                "array"
        );

        // 运行时下标来自形参，而不是 ConstInt
        GEPInstr gep = new GEPInstr(
                array,
                List.of(
                        intConst(0),
                        function.getArgs().get(0)
                ),
                "element"
        );

        entry.addInstr(array);
        entry.addInstr(gep);

        String asm = lower(function);

        // 数组占 20 字节，形参槽从 20 开始
        assertContains(asm, "lw $t1, 20($fp)");

        // 下标按 sizeof(i32) = 4 缩放
        assertContains(asm, "li $t2, 4");
        assertContains(asm, "mul $t1, $t1, $t2");

        // 结果保存在 GEP 的 StackSlot
        assertContains(asm, "sw $t0, 24($fp)");
    }

    @Test
    public void testBytePointerGEP() {
        Function function = function(
                IRTypes.VOID,
                new PointerType(IRTypes.I8)
        );
        BasicBlock entry = block(function);

        GEPInstr gep = new GEPInstr(
                function.getArgs().get(0),
                List.of(intConst(5)),
                "bytePtr"
        );

        entry.addInstr(gep);

        String asm = lower(function);

        // i8 的步长为 1，不需要乘法
        assertContains(asm, "li $t1, 5");
        assertContains(asm, "addu $t0, $t0, $t1");
        assertFalse(asm.contains("\tmul "));
    }

    @Test
    public void testLargeFrameOffsets() {
        AllocaInstr object = new AllocaInstr(
                IRTypes.I32, "largeObject"
        );

        BinaryInstr result = new BinaryInstr(
                BinaryOp.ADD,
                intConst(1),
                intConst(2),
                "result"
        );

        Map<AllocaInstr, StackObject> objects =
                new IdentityHashMap<>();
        Map<Value, StackSlot> slots =
                new IdentityHashMap<>();

        objects.put(
                object, new StackObject(40_000, 4, 4)
        );
        slots.put(result, new StackSlot(50_000));

        FrameLayout frame = new FrameLayout(
                objects, slots,
                0, 60_000, 60_004, 60_008
        );

        MipsModule module = new MipsModule();
        MipsEmitter emitter = new MipsEmitter(module);

        StackValueAccess access = new StackValueAccess(
                frame, emitter
        );

        access.loadValue(object, MipsReg.T0);
        access.loadValue(result, MipsReg.T1);
        access.storeValue(result, MipsReg.T2);

        String asm = new MipsPrinter().print(module);

        assertContains(asm, "li $t9, 40000");
        assertContains(asm, "addu $t0, $fp, $t9");

        assertContains(asm, "li $t9, 50000");
        assertContains(asm, "addu $t9, $fp, $t9");

        assertContains(asm, "lw $t1, 0($t9)");
        assertContains(asm, "sw $t2, 0($t9)");
    }

    @Test
    public void testGlobalVariableAddress() {
        GlobalVar global = new GlobalVar(
                "globalNumber",
                IRTypes.I32,
                new ConstZero(IRTypes.I32),
                false
        );

        MipsModule module = new MipsModule();
        MipsEmitter emitter = new MipsEmitter(module);

        FrameLayout frame = new FrameLayout(
                new IdentityHashMap<>(),
                new IdentityHashMap<>(),
                0, 0, 4, 8
        );

        StackValueAccess access =
                new StackValueAccess(frame, emitter);

        access.loadValue(global, MipsReg.T0);

        String asm = new MipsPrinter().print(module);

        assertContains(asm, "la $t0, globalNumber");
    }

    // ========== Helpers ==========

    private static ConstInt intConst(long value) {
        return new ConstInt(IRTypes.I32, value);
    }

    private static Function function(
            IRType returnType, IRType... paramTypes
    ) {
        return new Function(
                "test",
                new FunctionType(
                        returnType,
                        List.of(paramTypes)
                )
        );
    }

    private static BasicBlock block(Function function) {
        BasicBlock block = new BasicBlock("entry");
        function.addBasicBlock(block);
        return block;
    }

    private String lower(Instruction... instructions) {
        Function function = function(IRTypes.VOID);
        BasicBlock entry = block(function);

        for (Instruction instr : instructions) {
            entry.addInstr(instr);
        }

        return lower(function);
    }

    private String lower(Function function) {
        FrameLayout frame = new FramePlanner(
                typeLayout
        ).plan(function);

        MipsModule module = new MipsModule();
        MipsEmitter emitter = new MipsEmitter(module);

        ValueAccess values = new StackValueAccess(
                frame, emitter
        );

        MipsInstructionGenerator generator =
                new MipsInstructionGenerator(
                        emitter, values
                );

        for (BasicBlock block : function.getBasicBlocks()) {
            for (Instruction instr : block.getInstructions()) {
                generator.generate(instr);
            }
        }

        return new MipsPrinter().print(module);
    }

    private static void assertContains(
            String actual, String expected
    ) {
        assertTrue(
                "Expected instruction:\n" + expected
                        + "\nActual assembly:\n" + actual,
                actual.contains(expected)
        );
    }

    private static int countOccurrences(
            String text, String fragment
    ) {
        int count = 0;
        int index = 0;

        while ((index = text.indexOf(fragment, index)) >= 0) {
            count++;
            index += fragment.length();
        }

        return count;
    }
}
