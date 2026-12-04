
package midend.optimize.analysis;

import midend.ir.BasicBlock;
import midend.ir.Function;
import midend.ir.instruction.*;
import midend.ir.type.*;
import midend.ir.value.ConstInt;

import org.junit.Test;

import java.util.List;
import java.util.Set;

import static org.junit.Assert.*;

public class DominatorTreeTest {

    @Test
    public void testDominatorTree() {
        Function function = new Function(
                "test",
                new FunctionType(IRTypes.VOID, List.of())
        );

        BasicBlock entry = new BasicBlock("entry");
        BasicBlock cond = new BasicBlock("cond");
        BasicBlock left = new BasicBlock("left");
        BasicBlock right = new BasicBlock("right");
        BasicBlock join = new BasicBlock("join");
        BasicBlock exit = new BasicBlock("exit");

        for (BasicBlock block : List.of(
                entry, cond, left, right, join, exit
        )) {
            function.addBasicBlock(block);
        }

        ConstInt condition = new ConstInt(IRTypes.I1, 1);

        entry.addInstr(new BranchInstr(cond));
        cond.addInstr(new BranchInstr(condition, left, right));
        left.addInstr(new BranchInstr(join));
        right.addInstr(new BranchInstr(join));
        join.addInstr(new BranchInstr(condition, cond, exit));
        exit.addInstr(new ReturnInstr());

        CFG cfg = new CFG(function);
        DominatorTree tree = new DominatorTree(cfg);

        // Dom
        assertEquals(
                Set.of(entry, cond, join),
                tree.getDominators(join)
        );

        assertEquals(
                Set.of(entry, cond, join, exit),
                tree.getDominators(exit)
        );

        assertTrue(tree.dominates(cond, join));
        assertFalse(tree.dominates(left, join));

        // IDom
        assertNull(tree.getIDom(entry));
        assertSame(entry, tree.getIDom(cond));
        assertSame(cond, tree.getIDom(left));
        assertSame(cond, tree.getIDom(right));
        assertSame(cond, tree.getIDom(join));
        assertSame(join, tree.getIDom(exit));

        // 支配树
        assertEquals(
                Set.of(cond),
                tree.getChildren(entry)
        );

        assertEquals(
                Set.of(left, right, join),
                tree.getChildren(cond)
        );

        assertEquals(
                Set.of(exit),
                tree.getChildren(join)
        );

        // DF
        assertEquals(Set.of(), tree.getFrontier(entry));
        assertEquals(Set.of(cond), tree.getFrontier(cond));
        assertEquals(Set.of(join), tree.getFrontier(left));
        assertEquals(Set.of(join), tree.getFrontier(right));
        assertEquals(Set.of(cond), tree.getFrontier(join));
        assertEquals(Set.of(), tree.getFrontier(exit));
    }
}
