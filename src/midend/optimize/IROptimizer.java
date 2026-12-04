
package midend.optimize;

import config.CPConfig;
import midend.ir.Function;
import midend.ir.IRModule;
import midend.optimize.analysis.FunctionEffects;
import midend.optimize.pass.*;

public class IROptimizer {

    private static final int MAX_SSA_ITERATIONS = 64;

    public void run(IRModule module) {
        Global2Local globals = new Global2Local();
        if (CPConfig.ENABLE_GLOBAL_TO_LOCAL) {
            globals.run(module);
        }

        for (Function func : module.getFuncs()) {
            if (func.isDeclare()) {
                continue;
            }

            new RemoveUnreachableBlocks().run(func);
            new Mem2Reg().run(func);
        }

        optimizeSSA(module);

        DeadFunctionElimination deadFunctions = new DeadFunctionElimination();
        deadFunctions.run(module);

        boolean inlined = new FunctionInliner().run(module);
        if (inlined && CPConfig.ENABLE_GLOBAL_TO_LOCAL) {
            // 删除已被全部内联的旧函数，避免其残留 Use 阻止提升。
            deadFunctions.run(module);
        }
        boolean localized = CPConfig.ENABLE_GLOBAL_TO_LOCAL && globals.run(module);
        if (localized) {
            Function main = module.getFuncs().stream().filter(func -> func.getName().equals("main"))
                    .findFirst().orElseThrow();
            new Mem2Reg().run(main);
        }
        if (inlined || localized) {
            optimizeSSA(module);
        }

        deadFunctions.run(module);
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
        int iterations = 0;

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
        } while (changed && ++iterations < MAX_SSA_ITERATIONS);
    }

}
