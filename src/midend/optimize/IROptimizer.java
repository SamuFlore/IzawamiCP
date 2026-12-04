package midend.optimize;

import midend.ir.Function;
import midend.ir.IRModule;
import midend.optimize.pass.ConstantFold;
import midend.optimize.pass.DCE;
import midend.optimize.pass.Mem2Reg;
import midend.optimize.pass.RemoveUnreachableBlocks;

/**
 * midend 优化器，针对 LLVM IR
 */
public class IROptimizer {
    public void run(IRModule module) {
        for (Function func : module.getFuncs()) {
            if (func.isDeclare()) {
                continue;
            }

            new RemoveUnreachableBlocks().run(func);
            new Mem2Reg().run(func);
            new ConstantFold().run(func);
            new DCE().run(func);
        }
    }
}
