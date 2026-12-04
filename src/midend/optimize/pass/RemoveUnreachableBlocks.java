
package midend.optimize.pass;

import midend.ir.BasicBlock;
import midend.ir.Function;
import midend.ir.instruction.Instruction;
import midend.ir.instruction.PhiInstr;
import midend.optimize.analysis.CFG;

import java.util.Set;

/**
 * 删除不可达基本块
 */
public class RemoveUnreachableBlocks {

    public boolean run(Function function) {
        CFG cfg = new CFG(function);
        Set<BasicBlock> reachable = cfg.getReachableBlocks();

        boolean changed = false;

        // 清理可达基本块中已经失效的 Phi incoming
        for (BasicBlock block : reachable) {
            for (Instruction instr : block.getInstructions()) {
                if (!(instr instanceof PhiInstr phi)) {
                    break;
                }

                for (int i = phi.getIncomingCount() - 1; i >= 0; i--) {
                    BasicBlock pred = phi.getIncomingBlock(i);

                    if (!reachable.contains(pred)
                            || !cfg.getPredecessors(block).contains(pred)) {
                        phi.removeIncoming(pred);
                        changed = true;
                    }
                }
            }
        }

        // 注销不可达基本块内部的 Use
        for (BasicBlock block : function.getBasicBlocks()) {
            if (!reachable.contains(block)) {
                block.clearInstructions();
                changed = true;
            }
        }

        function.getBasicBlocks().removeIf(
                block -> !reachable.contains(block)
        );

        return changed;
    }
}
