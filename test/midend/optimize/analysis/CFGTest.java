
package midend.optimize.analysis;

import midend.ir.BasicBlock;
import midend.ir.Function;
import midend.ir.instruction.*;
import midend.ir.type.*;
import midend.ir.value.ConstInt;
import midend.optimize.analysis.CFG;
import midend.optimize.pass.RemoveUnreachableBlocks;

import org.junit.Test;

import java.util.List;
import java.util.Set;

import static org.junit.Assert.*;

public class CFGTest {

    @Test
    public void testCFGAndRemoveUnreachable() {
        Function function = new Function(
                "test",
                new FunctionType(IRTypes.VOID, List.of())
        );

        BasicBlock entry = new BasicBlock("entry");
        BasicBlock cond = new BasicBlock("cond");
        BasicBlock body = new BasicBlock("body");
        BasicBlock exit = new BasicBlock("exit");
        BasicBlock dead1 = new BasicBlock("dead1");
        BasicBlock dead2 = new BasicBlock("dead2");

        for (BasicBlock block : List.of(
                entry, cond, body, exit, dead1, dead2
        )) {
            function.addBasicBlock(block);
        }

        ConstInt condition = new ConstInt(IRTypes.I1, 1);

        entry.addInstr(new BranchInstr(cond));

        cond.addInstr(new BranchInstr(
                condition, body, exit
        ));

        body.addInstr(new BranchInstr(cond));

        exit.addInstr(new ReturnInstr());

        dead1.addInstr(new BranchInstr(dead2));

        dead2.addInstr(new BranchInstr(
                condition, dead1, exit
        ));

        CFG cfg = new CFG(function);

        // 检验前驱与后继
        assertEquals(
                Set.of(entry, body),
                cfg.getPredecessors(cond)
        );

        assertEquals(
                Set.of(body, exit),
                cfg.getSuccessors(cond)
        );

        assertEquals(
                Set.of(cond, dead2),
                cfg.getPredecessors(exit)
        );

        // 检验可达性
        assertEquals(
                Set.of(entry, cond, body, exit),
                cfg.getReachableBlocks()
        );

        // 删除不可达基本块
        new RemoveUnreachableBlocks().run(function);

        assertEquals(
                List.of(entry, cond, body, exit),
                function.getBasicBlocks()
        );

        // 检查 Use-Def 是否正确清理
        assertFalse(dead1.hasUses());
        assertFalse(dead2.hasUses());

        assertEquals(1, exit.getUses().size());
        assertEquals(1, condition.getUses().size());

        // 重新构建 CFG
        CFG newCFG = new CFG(function);

        assertEquals(
                Set.of(cond),
                newCFG.getPredecessors(exit)
        );
    }
}
