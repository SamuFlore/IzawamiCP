
package midend.optimize;

import midend.ir.Function;
import midend.ir.IRModule;
import midend.optimize.pass.*;

/**
 * MidEnd 优化，针对 LLVM IR
 */
public class IROptimizer {

    public void run(IRModule module) {
        for (Function func : module.getFuncs()) {
            if (func.isDeclare()) {
                continue;
            }

            // SSA 转换只需要执行一次
            new RemoveUnreachableBlocks().run(func);
            new Mem2Reg().run(func);

            optimizeSSA(func);
        }
    }

    private void optimizeSSA(Function func) {
        ConstantFold constantFold = new ConstantFold();
        SimplifyCFG simplifyCFG = new SimplifyCFG();
        GVN gvn = new GVN();
        DCE dce = new DCE();

        boolean changed;

        do {
            changed = constantFold.run(func);
            changed |= simplifyCFG.run(func);
            changed |= gvn.run(func);
            changed |= dce.run(func);

        } while (changed);
    }
}
