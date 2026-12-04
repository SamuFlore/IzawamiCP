
package midend.optimize;

import midend.ir.Function;
import midend.ir.IRModule;
import midend.optimize.analysis.FunctionEffects;
import midend.optimize.pass.*;

public class IROptimizer {

    public void run(IRModule module) {
        // 第一阶段：所有函数统一转换为 SSA
        for (Function func : module.getFuncs()) {
            if (func.isDeclare()) {
                continue;
            }

            new RemoveUnreachableBlocks().run(func);
            new Mem2Reg().run(func);
        }

        optimizeSSA(module);
    }

    private void optimizeSSA(IRModule module) {
        ConstantFold constantFold = new ConstantFold();
        SimplifyCFG simplifyCFG = new SimplifyCFG();
        GVN gvn = new GVN();
        DCE dce = new DCE();
        LICM licm = new LICM();

        boolean changed;
        do {
            changed = false;

            FunctionEffects effects = new FunctionEffects(module);

            for (Function func : module.getFuncs()) {
                if (func.isDeclare()) {
                    continue;
                }

                changed |= constantFold.run(func);
                changed |= simplifyCFG.run(func);
                changed |= gvn.run(func, effects);
                changed |= dce.run(func, effects);
                changed |= licm.run(func, effects);
            }
        } while (changed);
    }
}
