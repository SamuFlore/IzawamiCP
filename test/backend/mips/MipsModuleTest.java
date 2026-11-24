
package backend.mips;

import backend.mips.data.*;
import backend.mips.instruction.*;
import backend.mips.operand.*;
import org.junit.Test;

import java.util.List;

import static org.junit.Assert.*;

public class MipsModuleTest {

    @Test
    public void testModuleItems() {
        MipsModule module = new MipsModule();

        MipsDataLabel dataLabel = new MipsDataLabel("arr");
        MipsWord data = new MipsWord(1, 2, 3);

        MipsLabel main = new MipsLabel("main");
        MipsInstruction ret = new MipsInstruction(
                MipsOpcode.JR, MipsReg.RA
        );

        module.addData(dataLabel);
        module.addData(data);
        module.addText(main);
        module.addText(ret);

        assertEquals(
                List.of(dataLabel, data),
                module.getDataItems()
        );

        assertEquals(
                List.of(main, ret),
                module.getTextItems()
        );
    }

    @Test
    public void testInstructionOperands() {
        MipsImm imm = new MipsImm(100);
        MipsInstruction instr = new MipsInstruction(
                MipsOpcode.ADDIU,
                MipsReg.T0,
                MipsReg.T1,
                imm
        );

        assertEquals(MipsOpcode.ADDIU, instr.getOpcode());
        assertEquals(
                List.of(MipsReg.T0, MipsReg.T1, imm),
                instr.getOperands()
        );

        assertEquals(100, imm.getValue());
    }
}
