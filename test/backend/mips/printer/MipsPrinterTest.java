
package backend.mips.printer;

import backend.mips.MipsModule;
import backend.mips.data.*;
import backend.mips.instruction.*;
import backend.mips.operand.*;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class MipsPrinterTest {

    private final MipsPrinter printer = new MipsPrinter();

    @Test
    public void testEmptyModule() {
        MipsModule module = new MipsModule();

        assertEquals(
                ".data\n\n.text\n",
                printer.print(module)
        );
    }

    @Test
    public void testDataSection() {
        MipsModule module = new MipsModule();

        module.addData(new MipsAlign(2));
        module.addData(new MipsDataLabel("numbers"));
        module.addData(new MipsWord(
                Integer.MIN_VALUE,
                0,
                Integer.MAX_VALUE
        ));

        module.addData(new MipsDataLabel("bytes"));
        module.addData(new MipsByte(
                (byte) 0,
                (byte) 127,
                (byte) 128,
                (byte) 255
        ));

        module.addData(new MipsDataLabel("buffer"));
        module.addData(new MipsSpace(64));

        String expected = """
                .data
                \t.align 2
                numbers:
                \t.word -2147483648, 0, 2147483647
                bytes:
                \t.byte 0, 127, 128, 255
                buffer:
                \t.space 64

                .text
                """;

        assertEquals(expected, printer.print(module));
    }

    @Test
    public void testTextSection() {
        MipsModule module = new MipsModule();

        module.addText(new MipsGlobal("main"));
        module.addText(new MipsLabel("main"));
        module.addText(new MipsComment("load value"));

        module.addText(new MipsInstruction(
                MipsOpcode.LI,
                MipsReg.T0,
                new MipsImm(100)
        ));

        module.addText(new MipsInstruction(
                MipsOpcode.LW,
                MipsReg.T1,
                new MipsAddr(MipsReg.SP, -8)
        ));

        module.addText(new MipsInstruction(
                MipsOpcode.ADDU,
                MipsReg.T2,
                MipsReg.T0,
                MipsReg.T1
        ));

        module.addText(new MipsInstruction(
                MipsOpcode.SW,
                MipsReg.T2,
                new MipsAddr(MipsReg.FP, 12)
        ));

        module.addText(new MipsInstruction(
                MipsOpcode.BEQ,
                MipsReg.T2,
                MipsReg.ZERO,
                new MipsLabelOp("end")
        ));

        module.addText(new MipsInstruction(
                MipsOpcode.JAL,
                new MipsLabelOp("func")
        ));

        module.addText(new MipsInstruction(
                MipsOpcode.J,
                new MipsLabelOp("end")
        ));

        module.addText(new MipsLabel("end"));
        module.addText(new MipsInstruction(
                MipsOpcode.SYSCALL
        ));

        String expected = """
                .data

                .text
                .globl main
                main:
                # load value
                \tli $t0, 100
                \tlw $t1, -8($sp)
                \taddu $t2, $t0, $t1
                \tsw $t2, 12($fp)
                \tbeq $t2, $zero, end
                \tjal func
                \tj end
                end:
                \tsyscall
                """;

        assertEquals(expected, printer.print(module));
    }

    @Test
    public void testCompleteModule() {
        MipsModule module = new MipsModule();

        module.addData(new MipsAlign(2));
        module.addData(new MipsDataLabel("value"));
        module.addData(new MipsWord(42));

        module.addText(new MipsGlobal("main"));
        module.addText(new MipsLabel("main"));

        module.addText(new MipsInstruction(
                MipsOpcode.LA,
                MipsReg.T0,
                new MipsLabelOp("value")
        ));

        module.addText(new MipsInstruction(
                MipsOpcode.LW,
                MipsReg.A0,
                new MipsAddr(MipsReg.T0, 0)
        ));

        module.addText(new MipsInstruction(
                MipsOpcode.LI,
                MipsReg.V0,
                new MipsImm(1)
        ));

        module.addText(new MipsInstruction(
                MipsOpcode.SYSCALL
        ));

        module.addText(new MipsInstruction(
                MipsOpcode.LI,
                MipsReg.V0,
                new MipsImm(10)
        ));

        module.addText(new MipsInstruction(
                MipsOpcode.SYSCALL
        ));

        String expected = """
                .data
                \t.align 2
                value:
                \t.word 42

                .text
                .globl main
                main:
                \tla $t0, value
                \tlw $a0, 0($t0)
                \tli $v0, 1
                \tsyscall
                \tli $v0, 10
                \tsyscall
                """;

        assertEquals(expected, printer.print(module));
    }
}
