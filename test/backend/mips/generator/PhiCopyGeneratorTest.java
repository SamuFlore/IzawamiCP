
package backend.mips.generator;

import backend.mips.MipsModule;
import backend.mips.layout.FrameLayout;
import backend.mips.printer.MipsPrinter;
import backend.mips.value.StackValueAccess;
import midend.ir.BasicBlock;
import midend.ir.instruction.PhiInstr;
import midend.ir.type.IRTypes;
import midend.ir.value.Arg;

import org.junit.Test;

import java.util.Map;

import static backend.mips.operand.MipsReg.*;
import static org.junit.Assert.*;

public class PhiCopyGeneratorTest {

    @Test
    public void testPhysicalRegisterCycle() {
        BasicBlock from = new BasicBlock("from");
        BasicBlock to = new BasicBlock("to");

        Arg x = new Arg(IRTypes.I32, "0", 0);
        Arg y = new Arg(IRTypes.I32, "1", 1);

        PhiInstr a = new PhiInstr(IRTypes.I32, "a");
        PhiInstr b = new PhiInstr(IRTypes.I32, "b");

        to.addInstr(a);
        to.addInstr(b);

        a.addIncoming(x, from);
        b.addIncoming(y, from);

        // IR Value 不同，但物理寄存器形成交换环
        FrameLayout frame = new FrameLayout(
                Map.of(),
                Map.of(),
                0, 0, 4, 8,
                Map.of(
                        a, T4,
                        b, T5,
                        x, T5,
                        y, T4
                ),
                Map.of()
        );

        MipsModule module = new MipsModule();

        StackValueAccess access =
                new StackValueAccess(
                        frame,
                        new MipsEmitter(module)
                );

        PhiCopyGenerator generator =
                new PhiCopyGenerator(access);

        assertTrue(generator.hasCopies(from, to));

        generator.generate(from, to);

        String asm = new MipsPrinter().print(module);

        int save = asm.indexOf("move $t3, $t4");
        int first = asm.indexOf("move $t4, $t5");
        int second = asm.indexOf("move $t5, $t3");

        assertTrue(save >= 0);
        assertTrue(first > save);
        assertTrue(second > first);
    }
}
