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

            // Mem2Reg 的支配树依赖入口可达图，开启 Mem2Reg 时同时保证先清不可达块
            if (CPConfig.ENABLE_REMOVE_UNREACHABLE || CPConfig.ENABLE_MEM2REG) {
                new RemoveUnreachableBlocks().run(func);
            }
            if (CPConfig.ENABLE_MEM2REG) {
                new Mem2Reg().run(func);
            }
        }

        optimizeSSA(module);

        DeadFunctionElimination deadFunctions = new DeadFunctionElimination();
        if (CPConfig.ENABLE_DEAD_FUNCTION_ELIM) {
            deadFunctions.run(module);
        }

        boolean inlined = CPConfig.ENABLE_FUNCTION_INLINER && new FunctionInliner().run(module);
        if (inlined && CPConfig.ENABLE_GLOBAL_TO_LOCAL && CPConfig.ENABLE_DEAD_FUNCTION_ELIM) {
            // 删除已被全部内联的旧函数，避免其残留 Use 阻止提升。
            deadFunctions.run(module);
        }
        boolean localized = CPConfig.ENABLE_GLOBAL_TO_LOCAL && globals.run(module);
        if (localized && CPConfig.ENABLE_MEM2REG) {
            Function main = module.getFuncs().stream().filter(func -> func.getName().equals("main"))
                    .findFirst().orElseThrow();
            new Mem2Reg().run(main);
        }
        if (inlined || localized) {
            optimizeSSA(module);
        }

        if (CPConfig.ENABLE_DEAD_FUNCTION_ELIM) {
            deadFunctions.run(module);
        }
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

        boolean needEffects = CPConfig.ENABLE_GVN
                || CPConfig.ENABLE_MEMORY_OPTIM
                || CPConfig.ENABLE_DCE
                || CPConfig.ENABLE_LICM;

        boolean changed;
        int iterations = 0;

        do {
            changed = CPConfig.ENABLE_MEMORY_OPTIM && memory.foldGlobals(module);

            FunctionEffects effects = needEffects ? new FunctionEffects(module) : null;

            for (Function func : module.getFuncs()) {
                if (func.isDeclare()) {
                    continue;
                }

                if (CPConfig.ENABLE_CONSTANT_FOLD) {
                    changed |= constantFold.run(func);
                }

                if (CPConfig.ENABLE_REASSOCIATION) {
                    changed |= reassociation.run(func);
                }

                if (CPConfig.ENABLE_SCCP) {
                    changed |= sccp.run(func);
                }

                if (CPConfig.ENABLE_SIMPLIFY_CFG) {
                    changed |= simplifyCFG.run(func);
                }

                if (CPConfig.ENABLE_GVN) {
                    changed |= gvn.run(func, effects);
                }

                if (CPConfig.ENABLE_MEMORY_OPTIM) {
                    changed |= memory.run(func, effects);
                }

                if (CPConfig.ENABLE_DCE) {
                    changed |= dce.run(func, effects);
                }

                if (CPConfig.ENABLE_LICM) {
                    changed |= licm.run(func, effects);
                }

                boolean loopTransformed =
                        (CPConfig.ENABLE_COUNTED_LOOPS && countedLoops.run(func))
                                || (CPConfig.ENABLE_LOOP_UNROLL && unroll.run(func));
                if (loopTransformed) {
                    changed = true;
                }
                else if (CPConfig.ENABLE_STRENGTH_REDUCTION) {
                    changed |= strength.run(func);
                }
            }
        } while (changed && ++iterations < MAX_SSA_ITERATIONS);
    }

}
