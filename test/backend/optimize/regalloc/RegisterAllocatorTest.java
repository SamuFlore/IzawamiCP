
package backend.optimize.regalloc;

import backend.mips.layout.FrameLayout;
import backend.mips.layout.FramePlanner;
import backend.mips.layout.TypeLayout;
import backend.mips.operand.MipsReg;
import midend.ir.BasicBlock;
import midend.ir.Function;
import midend.ir.instruction.*;
import midend.ir.type.*;
import midend.ir.value.Value;

import org.junit.Test;

import java.util.*;

import static org.junit.Assert.*;

public class RegisterAllocatorTest {

    @Test
    public void testLiveAcrossCall() {
        Function func = new Function(
                "test",
                new FunctionType(
                        IRTypes.I32,
                        List.of(IRTypes.I32, IRTypes.I32)
                )
        );

        Function callee = new Function(
                "callee",
                new FunctionType(
                        IRTypes.I32,
                        List.of(IRTypes.I32)
                )
        );

        BasicBlock entry = new BasicBlock("entry");
        func.addBasicBlock(entry);

        Value a = func.getArgs().get(0);
        Value b = func.getArgs().get(1);

        CallInstr call = new CallInstr(
                callee, List.of(b), "r"
        );

        BinaryInstr sum = new BinaryInstr(
                BinaryOp.ADD, a, call, "sum"
        );

        entry.addInstr(call);
        entry.addInstr(sum);
        entry.addInstr(new ReturnInstr(sum));

        Map<Value, MipsReg> registers =
                new RegisterAllocator().allocate(func);

        // a 跨越 Call 存活，必须使用 S 寄存器
        assertTrue(
                RegisterAllocator.CALLEE_SAVED.contains(
                        registers.get(a)
                )
        );

        assertNotNull(registers.get(b));
        assertNotNull(registers.get(call));

        // 形参在入口同时存活
        assertNotEquals(
                registers.get(a),
                registers.get(b)
        );

        // a 和 Call 结果在加法之前同时存活
        assertNotEquals(
                registers.get(a),
                registers.get(call)
        );

        FrameLayout frame =
                new FramePlanner(new TypeLayout())
                        .plan(func, registers);

        // 已分配寄存器的 Value 不应再分配栈槽
        assertNull(frame.getSlot(a));
        assertNull(frame.getSlot(b));
        assertNull(frame.getSlot(call));

        // 使用到的 S 寄存器必须保存
        assertTrue(
                frame.getSavedRegisterOffsets()
                        .containsKey(registers.get(a))
        );
    }

    @Test
    public void testRegisterPressure() {
        Function func = new Function(
                "pressure",
                new FunctionType(
                        IRTypes.I32,
                        Collections.nCopies(14, IRTypes.I32)
                )
        );

        BasicBlock entry = new BasicBlock("entry");
        func.addBasicBlock(entry);

        Value current = func.getArgs().get(0);

        for (int i = 1; i < 14; i++) {
            BinaryInstr add = new BinaryInstr(
                    BinaryOp.ADD,
                    current,
                    func.getArgs().get(i),
                    "sum" + i
            );

            entry.addInstr(add);
            current = add;
        }

        entry.addInstr(new ReturnInstr(current));

        Map<Value, MipsReg> registers =
                new RegisterAllocator().allocate(func);

        Set<MipsReg> argRegisters =
                EnumSet.noneOf(MipsReg.class);

        int spilled = 0;

        for (Value arg : func.getArgs()) {
            MipsReg reg = registers.get(arg);

            if (reg == null) {
                spilled++;
            }
            else {
                // 同时存活的形参不能共享寄存器
                assertTrue(argRegisters.add(reg));
            }
        }

        assertTrue(spilled >= 2);

        FrameLayout frame =
                new FramePlanner(new TypeLayout())
                        .plan(func, registers);

        for (Value arg : func.getArgs()) {
            if (registers.containsKey(arg)) {
                assertNull(frame.getSlot(arg));
            }
            else {
                assertNotNull(frame.getSlot(arg));
            }
        }
    }
}
