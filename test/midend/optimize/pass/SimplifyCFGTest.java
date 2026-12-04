
package midend.optimize.pass;

import midend.ir.BasicBlock;
import midend.ir.Function;
import midend.ir.instruction.*;
import midend.ir.type.*;
import midend.ir.value.ConstInt;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.*;

public class SimplifyCFGTest {

    @Test
    public void testPhiPredecessorConflict() {
        Function func = new Function(
                "test",
                new FunctionType(IRTypes.I32, List.of(IRTypes.I1))
        );

        BasicBlock entry = new BasicBlock("entry");
        BasicBlock empty = new BasicBlock("empty");
        BasicBlock join = new BasicBlock("join");

        func.addBasicBlock(entry);
        func.addBasicBlock(empty);
        func.addBasicBlock(join);

        entry.addInstr(new BranchInstr(
                func.getArgs().get(0), join, empty
        ));

        empty.addInstr(new BranchInstr(join));

        PhiInstr phi = new PhiInstr(IRTypes.I32, "p");

        join.addInstr(phi);

        phi.addIncoming(new ConstInt(IRTypes.I32, 10), entry);
        phi.addIncoming(new ConstInt(IRTypes.I32, 20), empty);

        join.addInstr(new ReturnInstr(phi));

        assertFalse(new SimplifyCFG().run(func));

        assertEquals(3, func.getBasicBlocks().size());
        assertEquals(2, phi.getIncomingCount());
    }

    @Test
    public void testRemovedEdgeWithReachablePredecessor() {
        Function func = new Function(
                "test",
                new FunctionType(IRTypes.I32, List.of(IRTypes.I1))
        );

        BasicBlock entry = new BasicBlock("entry");
        BasicBlock left = new BasicBlock("left");
        BasicBlock right = new BasicBlock("right");
        BasicBlock join = new BasicBlock("join");

        for (BasicBlock block : List.of(entry, left, right, join)) {
            func.addBasicBlock(block);
        }

        entry.addInstr(new BranchInstr(
                func.getArgs().get(0), left, right
        ));

        left.addInstr(new BranchInstr(
                new ConstInt(IRTypes.I1, 0), join, right
        ));

        right.addInstr(new BranchInstr(join));

        PhiInstr phi = new PhiInstr(IRTypes.I32, "p");

        ConstInt removed = new ConstInt(IRTypes.I32, 10);
        ConstInt kept = new ConstInt(IRTypes.I32, 20);

        join.addInstr(phi);

        phi.addIncoming(removed, left);
        phi.addIncoming(kept, right);

        ReturnInstr ret = new ReturnInstr(phi);

        join.addInstr(ret);

        assertTrue(new SimplifyCFG().run(func));

        assertEquals(1, phi.getIncomingCount());
        assertFalse(removed.hasUses());

        new ConstantFold().run(func);

        assertSame(kept, ret.getRetValue());

        new SimplifyCFG().run(func);

        assertEquals(1, func.getBasicBlocks().size());
        assertEquals(
                List.of(ret),
                entry.getInstructions()
        );
    }
}
