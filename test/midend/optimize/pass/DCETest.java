
package midend.optimize.pass;

import midend.ir.BasicBlock;
import midend.ir.Function;
import midend.ir.instruction.*;
import midend.ir.type.*;
import midend.ir.value.ConstInt;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.*;

public class DCETest {

    @Test
    public void testDeadPhiCycle() {
        Function function = new Function(
                "test",
                new FunctionType(IRTypes.VOID, List.of())
        );

        BasicBlock entry = new BasicBlock("entry");
        BasicBlock loop = new BasicBlock("loop");
        BasicBlock exit = new BasicBlock("exit");

        function.addBasicBlock(entry);
        function.addBasicBlock(loop);
        function.addBasicBlock(exit);

        ConstInt zero = new ConstInt(IRTypes.I32, 0);
        ConstInt one = new ConstInt(IRTypes.I32, 1);

        PhiInstr phi = new PhiInstr(IRTypes.I32, "a");

        BinaryInstr add = new BinaryInstr(
                BinaryOp.ADD, phi, one, "b"
        );

        entry.addInstr(new BranchInstr(loop));

        loop.addInstr(phi);
        loop.addInstr(add);

        phi.addIncoming(zero, entry);
        phi.addIncoming(add, loop);

        BranchInstr branch = new BranchInstr(
                new ConstInt(IRTypes.I1, 0),
                loop,
                exit
        );

        loop.addInstr(branch);
        exit.addInstr(new ReturnInstr());

        // Phi 与 Add 相互引用
        assertTrue(phi.hasUses());
        assertTrue(add.hasUses());

        assertTrue(new DCE().run(function, ));

        // 两条死指令均被删除
        assertEquals(
                List.of(branch),
                loop.getInstructions()
        );

        assertFalse(phi.hasUses());
        assertFalse(add.hasUses());

        assertNull(phi.getParent());
        assertNull(add.getParent());

        assertFalse(zero.hasUses());
        assertFalse(one.hasUses());

        // 再次执行不应产生变化
        assertFalse(new DCE().run(function, ));
    }
}
