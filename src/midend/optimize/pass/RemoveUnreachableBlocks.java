
package midend.optimize.pass;

import midend.ir.BasicBlock;
import midend.ir.Function;
import midend.optimize.analysis.CFG;

import java.util.Set;

/**
 * 删除不可达基本块
 */
public class RemoveUnreachableBlocks {
    public void run(Function function) {
        CFG cfg = new CFG(function);

        Set<BasicBlock> reachable = cfg.getReachableBlocks();

        // 注销不可达基本块内部指令的 Use
        for (BasicBlock block : function.getBasicBlocks()) {
            if (!reachable.contains(block)) {
                block.clearInstructions();
            }
        }

        // 删除不可达基本块
        function.getBasicBlocks().removeIf(
                block -> !reachable.contains(block)
        );
    }
}
