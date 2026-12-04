
package midend.optimize;

import config.CPConfig;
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

        optimizeSSA(module);

        new DeadFunctionElimination().run(module);

        if (new FunctionInliner().run(module)) {
            optimizeSSA(module);
        }

        new DeadFunctionElimination().run(module);
    }


    private void optimizeSSA(IRModule module) {
        ConstantFold constantFold = new ConstantFold();
        Reassociation reassociation = new Reassociation();
        SCCP sccp = new SCCP();
        SimplifyCFG simplifyCFG = new SimplifyCFG();
        GVN gvn = new GVN();
        DCE dce = new DCE();
        LICM licm = new LICM();
        MemoryOptimization memory = new MemoryOptimization();
        StrengthReduction strength = new StrengthReduction();
        LoopUnroll unroll = new LoopUnroll();
        SimplifyCountedLoops countedLoops = new SimplifyCountedLoops();

        boolean changed;

        do {
            changed = memory.foldGlobals(module);

            FunctionEffects effects = new FunctionEffects(module);

            for (Function func : module.getFuncs()) {
                if (func.isDeclare()) {
                    continue;
                }

                changed |= constantFold.run(func);

                if (CPConfig.ENABLE_REASSOCIATION) {
                    changed |= reassociation.run(func);
                }

                if (CPConfig.ENABLE_SCCP) {
                    changed |= sccp.run(func);
                }

                changed |= simplifyCFG.run(func);
                changed |= gvn.run(func, effects);
                changed |= memory.run(func, effects);
                changed |= dce.run(func, effects);
                changed |= licm.run(func, effects);

                if ((CPConfig.ENABLE_COUNTED_LOOPS && countedLoops.run(func)) || unroll.run(func)) {
                    changed = true;
                }
                else {
                    changed |= strength.run(func);
                }
            }
        } while (changed);
    }

}
