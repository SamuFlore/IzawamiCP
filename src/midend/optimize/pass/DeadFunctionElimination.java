
package midend.optimize.pass;

import midend.ir.BasicBlock;
import midend.ir.Function;
import midend.ir.IRModule;
import midend.ir.instruction.CallInstr;
import midend.ir.instruction.Instruction;

import java.util.*;

/**
 * 无用函数清除
 */
public class DeadFunctionElimination {

    public boolean run(IRModule module) {
        Set<Function> reachable = new HashSet<>();
        Deque<Function> queue = new ArrayDeque<>();

        Function main = module.getFuncs().stream()
                .filter(func -> func.getName().equals("main"))
                .findFirst().orElseThrow();

        reachable.add(main);
        queue.addLast(main);

        while (!queue.isEmpty()) {
            Function func = queue.removeFirst();

            for (BasicBlock block : func.getBasicBlocks()) {
                for (Instruction instr : block.getInstructions()) {
                    if (instr instanceof CallInstr call && reachable.add(call.getCallee())) {
                        queue.addLast(call.getCallee());
                    }
                }
            }
        }

        List<Function> dead = new ArrayList<>();

        for (Function func : module.getFuncs()) {
            if (!func.isDeclare() && !reachable.contains(func)) {
                dead.add(func);
            }
        }

        // 注销无用函数内部指令的 Use
        for (Function func : dead) {
            for (BasicBlock block : func.getBasicBlocks()) {
                block.clearInstructions();
            }
        }

        module.getFuncs().removeAll(dead);

        return !dead.isEmpty();
    }
}
