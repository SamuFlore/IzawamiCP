
package backend.mips.stackframe;

import backend.mips.layout.TypeLayout;
import midend.ir.block.BasicBlock;
import midend.ir.function.Function;
import midend.ir.instruct.*;
import midend.ir.type.*;
import midend.ir.value.ConstInt;
import midend.ir.value.Value;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.*;
import static midend.ir.type.IRTypes.*;

public class FramePlannerTest {

    private final TypeLayout typeLayout = new TypeLayout();
    private final FramePlanner planner = new FramePlanner(typeLayout);

    // ========== TypeLayout ==========

    @Test
    public void testTypeSizeAndAlignment() {
        assertEquals(1L, typeLayout.sizeof(I1));
        assertEquals(1L, typeLayout.sizeof(I8));
        assertEquals(4L, typeLayout.sizeof(I32));

        assertEquals(1, typeLayout.alignof(I1));
        assertEquals(1, typeLayout.alignof(I8));
        assertEquals(4, typeLayout.alignof(I32));

        PointerType pointer = new PointerType(I8);
        assertEquals(4L, typeLayout.sizeof(pointer));
        assertEquals(4, typeLayout.alignof(pointer));

        ArrayType chars = new ArrayType(13, I8);
        ArrayType ints = new ArrayType(13, I32);
        ArrayType nested = new ArrayType(
                2, new ArrayType(3, I32)
        );

        assertEquals(13L, typeLayout.sizeof(chars));
        assertEquals(52L, typeLayout.sizeof(ints));
        assertEquals(24L, typeLayout.sizeof(nested));

        assertEquals(1, typeLayout.alignof(chars));
        assertEquals(4, typeLayout.alignof(ints));
        assertEquals(4, typeLayout.alignof(nested));

        assertEquals(0L, typeLayout.sizeof(
                new ArrayType(0, I32)
        ));

        // 验证 sizeof 使用 long，不会在 int 边界截断
        assertEquals(
                4_000_000_000L,
                typeLayout.sizeof(
                        new ArrayType(1_000_000_000L, I32)
                )
        );
    }

    @Test
    public void testAlignUp() {
        assertEquals(0L, typeLayout.alignup(0, 4));
        assertEquals(4L, typeLayout.alignup(1, 4));
        assertEquals(4L, typeLayout.alignup(4, 4));
        assertEquals(8L, typeLayout.alignup(5, 4));

        assertEquals(8L, typeLayout.alignup(7, 8));
        assertEquals(8L, typeLayout.alignup(8, 8));
        assertEquals(16L, typeLayout.alignup(13, 8));

        assertEquals(13L, typeLayout.alignup(13, 1));
        assertEquals(
                2_147_483_656L,
                typeLayout.alignup(2_147_483_649L, 8)
        );
    }

    // ========== Calling Convention ==========

    @Test
    public void testCallingConvention() {
        assertEquals(4, MipsCallingConvention.WORD_SIZE);
        assertEquals(4, MipsCallingConvention.ARG_REGISTER_COUNT);
        assertEquals(8, MipsCallingConvention.STACK_ALIGNMENT);

        assertEquals(0L, MipsCallingConvention.outgoingArgSize(0));
        assertEquals(0L, MipsCallingConvention.outgoingArgSize(2));
        assertEquals(0L, MipsCallingConvention.outgoingArgSize(4));
        assertEquals(4L, MipsCallingConvention.outgoingArgSize(5));
        assertEquals(8L, MipsCallingConvention.outgoingArgSize(6));
        assertEquals(12L, MipsCallingConvention.outgoingArgSize(7));
        assertEquals(24L, MipsCallingConvention.outgoingArgSize(10));

        assertEquals(0L, MipsCallingConvention.stackArgOffset(4));
        assertEquals(4L, MipsCallingConvention.stackArgOffset(5));
        assertEquals(8L, MipsCallingConvention.stackArgOffset(6));
        assertEquals(12L, MipsCallingConvention.stackArgOffset(7));
    }

    // ========== FramePlanner ==========

    @Test
    public void testMinimalFrame() {
        Function function = function("main", I32);
        BasicBlock entry = block(function, "entry");

        entry.addInstr(new ReturnInstr(new ConstInt(I32, 0)));

        FrameLayout frame = planner.plan(function);

        // 没有局部对象、临时值或额外参数
        // 只需要保存 $fp 和 $ra
        assertEquals(0L, frame.getOutgoingArgSize());
        assertEquals(8L, frame.getFrameSize());
        assertEquals(0L, frame.getFpOffset());
        assertEquals(4L, frame.getRaOffset());
    }

    @Test
    public void testLocalObjectsAndPadding() {
        Function function = function("locals", VOID);
        BasicBlock entry = block(function, "entry");

        AllocaInstr charObj = new AllocaInstr(I8, "c");
        AllocaInstr chars = new AllocaInstr(
                new ArrayType(3, I8), "chars"
        );
        AllocaInstr intObj = new AllocaInstr(I32, "n");
        AllocaInstr ints = new AllocaInstr(
                new ArrayType(2, I32), "ints"
        );
        AllocaInstr pointer = new AllocaInstr(
                new PointerType(I8), "ptr"
        );

        entry.addInstr(charObj);
        entry.addInstr(chars);
        entry.addInstr(intObj);
        entry.addInstr(ints);
        entry.addInstr(pointer);
        entry.addInstr(new ReturnInstr());

        FrameLayout frame = planner.plan(function);

        assertObject(frame, charObj, 0, 1, 1);
        assertObject(frame, chars, 1, 3, 1);
        assertObject(frame, intObj, 4, 4, 4);
        assertObject(frame, ints, 8, 8, 4);
        assertObject(frame, pointer, 16, 4, 4);

        // alloca 本身不需要临时结果栈槽
        assertNull(frame.getSlot(charObj));
        assertNull(frame.getSlot(intObj));

        // 对象区结束于 20
        // 加上 8 字节保存寄存器，再对齐到 32
        assertEquals(32L, frame.getFrameSize());
        assertEquals(24L, frame.getFpOffset());
        assertEquals(28L, frame.getRaOffset());
    }

    @Test
    public void testArgumentsAndIncomingOffsets() {
        Function function = function(
                "sixArgs", I32,
                I32, I8, I32,
                new PointerType(I8), I8, I32
        );

        BasicBlock entry = block(function, "entry");
        entry.addInstr(
                new ReturnInstr(function.getArgs().get(5))
        );

        FrameLayout frame = planner.plan(function);

        // 无论参数类型是 i8、i32 或指针，
        // 第一版都使用 4 字节保存槽
        for (int i = 0; i < 6; i++) {
            assertSlot(
                    frame,
                    function.getArgs().get(i),
                    i * 4L
            );
        }

        assertEquals(0L, frame.getOutgoingArgSize());
        assertEquals(32L, frame.getFrameSize());
        assertEquals(24L, frame.getFpOffset());
        assertEquals(28L, frame.getRaOffset());

        // 第 5、6 个参数由调用者放在栈上传入
        assertEquals(32L, frame.getInputStackArgOffset(4));
        assertEquals(36L, frame.getInputStackArgOffset(5));
    }

    @Test
    public void testInstructionResultSlots() {
        Function function = function("compute", I32);
        BasicBlock entry = block(function, "entry");

        ConstInt zero = new ConstInt(I32, 0);
        ConstInt ten = new ConstInt(I32, 10);

        AllocaInstr ptr = new AllocaInstr(I32, "ptr");
        LoadInstr load = new LoadInstr(ptr, "load");
        BinaryInstr add = new BinaryInstr(
                BinaryOp.ADD, load, ten, "add"
        );
        ICmpInstr cmp = new ICmpInstr(
                ICmpPredicate.EQ, add, ten, "cmp"
        );
        CastInstr cast = new CastInstr(
                CastOp.ZEXT, cmp, I32, "cast"
        );
        GEPInstr gep = new GEPInstr(
                ptr, List.of(zero), "gep"
        );

        CallInstr valueCall = call(0, I8, "charResult");
        CallInstr voidCall = call(0, VOID, null);

        StoreInstr store = new StoreInstr(add, ptr);
        ReturnInstr ret = new ReturnInstr(cast);

        entry.addInstr(ptr);
        entry.addInstr(load);
        entry.addInstr(add);
        entry.addInstr(cmp);
        entry.addInstr(cast);
        entry.addInstr(gep);
        entry.addInstr(valueCall);
        entry.addInstr(voidCall);
        entry.addInstr(store);
        entry.addInstr(ret);

        // 在另一基本块检查 unreachable 不产生值槽
        BasicBlock dead = block(function, "dead");
        UnreachableInstr unreachable = new UnreachableInstr();
        dead.addInstr(unreachable);

        FrameLayout frame = planner.plan(function);

        assertObject(frame, ptr, 0, 4, 4);

        assertSlot(frame, load, 4);
        assertSlot(frame, add, 8);
        assertSlot(frame, cmp, 12);
        assertSlot(frame, cast, 16);
        assertSlot(frame, gep, 20);
        assertSlot(frame, valueCall, 24);

        assertNull(frame.getSlot(ptr));
        assertNull(frame.getSlot(voidCall));
        assertNull(frame.getSlot(store));
        assertNull(frame.getSlot(ret));
        assertNull(frame.getSlot(unreachable));
        assertNull(frame.getSlot(ten));

        assertEquals(40L, frame.getFrameSize());
        assertEquals(32L, frame.getFpOffset());
        assertEquals(36L, frame.getRaOffset());
    }

    @Test
    public void testMaximumOutgoingArguments() {
        Function function = function("caller", VOID);

        BasicBlock entry = block(function, "entry");
        BasicBlock tail = block(function, "tail");

        // 分别调用 2、5、7 参数的函数
        CallInstr call2 = call(2, VOID, null);
        CallInstr call5 = call(5, VOID, null);
        CallInstr call7 = call(7, VOID, null);
        BranchInstr branch = new BranchInstr(tail);

        entry.addInstr(call2);
        entry.addInstr(call5);
        entry.addInstr(branch);

        tail.addInstr(call7);
        tail.addInstr(new ReturnInstr());

        FrameLayout frame = planner.plan(function);

        // max(0, 4, 12) = 12，而不是 16
        assertEquals(12L, frame.getOutgoingArgSize());

        // outgoing = 12, 保存寄存器 = 8
        // alignup(20, 8) = 24
        assertEquals(24L, frame.getFrameSize());
        assertEquals(16L, frame.getFpOffset());
        assertEquals(20L, frame.getRaOffset());

        assertNull(frame.getSlot(call2));
        assertNull(frame.getSlot(call5));
        assertNull(frame.getSlot(call7));
        assertNull(frame.getSlot(branch));
    }

    @Test
    public void testCompleteMixedFrame() {
        Function function = function(
                "complex", I32,
                I8, I32, new PointerType(I8), I32, I8
        );

        BasicBlock entry = block(function, "entry");
        BasicBlock tail = block(function, "tail");

        // 传出参数区：7 个参数需要 12 字节
        CallInstr call7 = call(7, VOID, null);

        // 不同大小和对齐的局部对象
        AllocaInstr chars = new AllocaInstr(
                new ArrayType(3, I8), "chars"
        );
        AllocaInstr number = new AllocaInstr(I32, "number");
        AllocaInstr matrix = new AllocaInstr(
                new ArrayType(2, new ArrayType(3, I32)),
                "matrix"
        );

        entry.addInstr(call7);
        entry.addInstr(chars);
        entry.addInstr(number);
        entry.addInstr(matrix);
        entry.addInstr(new BranchInstr(tail));

        LoadInstr load = new LoadInstr(number, "loaded");
        BinaryInstr sum = new BinaryInstr(
                BinaryOp.ADD,
                load,
                function.getArgs().get(1),
                "sum"
        );

        tail.addInstr(load);
        tail.addInstr(sum);
        tail.addInstr(new ReturnInstr(sum));

        FrameLayout frame = planner.plan(function);

        // 传出参数区：[0, 12)
        assertEquals(12L, frame.getOutgoingArgSize());

        // 局部对象区：[12, 44)
        // chars: [12, 15)，15 到 16 是对齐填充
        assertObject(frame, chars, 12, 3, 1);
        assertObject(frame, number, 16, 4, 4);
        assertObject(frame, matrix, 20, 24, 4);

        // 5 个形参槽：[44, 64)
        for (int i = 0; i < 5; i++) {
            assertSlot(
                    frame,
                    function.getArgs().get(i),
                    44 + i * 4L
            );
        }

        // 临时值槽：[64, 72)
        assertSlot(frame, load, 64);
        assertSlot(frame, sum, 68);
        assertNull(frame.getSlot(call7));

        // 保存寄存器：[72, 80)
        assertEquals(72L, frame.getFpOffset());
        assertEquals(76L, frame.getRaOffset());
        assertEquals(80L, frame.getFrameSize());

        // 第五个传入参数在当前帧高地址之外
        assertEquals(80L, frame.getInputStackArgOffset(4));

        // 栈帧总大小满足调用约定
        assertEquals(
                0L,
                frame.getFrameSize()
                        % MipsCallingConvention.STACK_ALIGNMENT
        );
    }

    @Test
    public void testSameNameDifferentValues() {
        Function function = function("identity", I32);
        BasicBlock entry = block(function, "entry");

        AllocaInstr first = new AllocaInstr(I32, "same");
        AllocaInstr second = new AllocaInstr(I32, "same");

        ConstInt one = new ConstInt(I32, 1);
        ConstInt two = new ConstInt(I32, 2);

        BinaryInstr a = new BinaryInstr(
                BinaryOp.ADD, one, two, "temp"
        );
        BinaryInstr b = new BinaryInstr(
                BinaryOp.MUL, one, two, "temp"
        );

        entry.addInstr(first);
        entry.addInstr(second);
        entry.addInstr(a);
        entry.addInstr(b);
        entry.addInstr(new ReturnInstr(b));

        FrameLayout frame = planner.plan(function);

        // 不根据字符串名称分配，而是根据 Value 身份
        assertObject(frame, first, 0, 4, 4);
        assertObject(frame, second, 4, 4, 4);
        assertSlot(frame, a, 8);
        assertSlot(frame, b, 12);

        assertNull(frame.getObject(
                new AllocaInstr(I32, "same")
        ));

        assertEquals(24L, frame.getFrameSize());
    }

    @Test
    public void testFrameLayoutIdentityMap() {
        // ConstInt 按值相等，但不是同一个对象
        ConstInt first = new ConstInt(I32, 42);
        ConstInt second = new ConstInt(I32, 42);

        assertEquals(first, second);
        assertNotSame(first, second);

        Map<Value, StackSlot> slots = new IdentityHashMap<>();
        slots.put(first, new StackSlot(0));
        slots.put(second, new StackSlot(4));

        FrameLayout frame = new FrameLayout(
                new IdentityHashMap<>(),
                slots,
                0, 8, 12, 16
        );

        // 验证 FrameLayout 内部复制映射时仍按身份区分
        assertSlot(frame, first, 0);
        assertSlot(frame, second, 4);

        assertNull(frame.getSlot(new ConstInt(I32, 42)));
    }

    @Test
    public void testIndependentFunctionFrames() {
        Function first = function("first", VOID);
        BasicBlock entry1 = block(first, "entry");
        AllocaInstr local = new AllocaInstr(I32, "local");
        entry1.addInstr(local);
        entry1.addInstr(new ReturnInstr());

        Function second = function("second", VOID);
        BasicBlock entry2 = block(second, "entry");
        entry2.addInstr(new ReturnInstr());

        FrameLayout frame1 = planner.plan(first);
        FrameLayout frame2 = planner.plan(second);

        assertEquals(16L, frame1.getFrameSize());
        assertEquals(8L, frame2.getFrameSize());

        assertObject(frame1, local, 0, 4, 4);
        assertNull(frame2.getObject(local));

        // 多次规划同一个函数应得到相同布局
        FrameLayout again = planner.plan(first);
        assertEquals(frame1.getFrameSize(), again.getFrameSize());
        assertEquals(
                frame1.getObject(local).getOffset(),
                again.getObject(local).getOffset()
        );
    }

    // ========== Test Helpers ==========

    private static Function function(
            String name, IRType returnType, IRType... params
    ) {
        return new Function(
                name,
                new FunctionType(returnType, Arrays.asList(params))
        );
    }

    private static BasicBlock block(
            Function function, String name
    ) {
        BasicBlock block = new BasicBlock(name);
        function.addBasicBlock(block);
        return block;
    }

    private static CallInstr call(
            int argCount, IRType returnType, String resultName
    ) {
        IRType[] paramTypes = new IRType[argCount];
        Arrays.fill(paramTypes, I32);

        Function callee = function(
                "callee" + argCount,
                returnType,
                paramTypes
        );

        List<Value> args = new ArrayList<>();
        for (int i = 0; i < argCount; i++) {
            args.add(new ConstInt(I32, i + 1));
        }

        return new CallInstr(callee, args, resultName);
    }

    private static void assertObject(
            FrameLayout frame,
            AllocaInstr instr,
            long offset,
            long size,
            int alignment
    ) {
        StackObject object = frame.getObject(instr);

        assertNotNull(
                "Missing StackObject: " + instr.getName(),
                object
        );
        assertEquals(offset, object.getOffset());
        assertEquals(size, object.getSize());
        assertEquals(alignment, object.getAlign());
    }

    private static void assertSlot(
            FrameLayout frame,
            Value value,
            long expectedOffset
    ) {
        StackSlot slot = frame.getSlot(value);

        assertNotNull(
                "Missing StackSlot: " + value.getName(),
                slot
        );
        assertEquals(expectedOffset, slot.getOffset());
    }
}
