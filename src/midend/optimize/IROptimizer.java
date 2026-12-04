
package midend.optimize;

import midend.ir.Function;
import midend.ir.IRModule;
import midend.optimize.analysis.FunctionEffects;
import midend.optimize.pass.*;

public class IROptimizer {

    public void run(IRModule module) {
        for (Function func : module.getFuncs()) {
            if (func.isDeclare()) {
                continue;
            }

            new RemoveUnreachableBlocks().run(func);
            new Mem2Reg().run(func);
        }

        // 内联前优化，缩小函数体
        optimizeSSA(module);

        // 删除无用函数
        new DeadFunctionElimination().run(module);

        // 函数内联
        if (new FunctionInliner().run(module)) {
            optimizeSSA(module);
        }

        // 删除内联后不再使用的函数
        new DeadFunctionElimination().run(module);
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
