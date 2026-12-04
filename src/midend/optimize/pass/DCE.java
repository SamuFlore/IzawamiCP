
package midend.optimize.pass;

import midend.ir.BasicBlock;
import midend.ir.Function;
import midend.ir.instruction.*;
import midend.ir.value.Value;

import java.util.*;

/**
 * Dead Code Elimination
 */
public class DCE {

    public boolean run(Function function) {
        Set<Instruction> live = new HashSet<>();
        Deque<Instruction> queue = new ArrayDeque<>();

        // 1. 标记必须保留的指令
        for (BasicBlock block : function.getBasicBlocks()) {
            for (Instruction instr : block.getInstructions()) {
                if (isEssential(instr)) {
                    live.add(instr);
                    queue.addLast(instr);
                }
            }
        }

        // 2. 沿操作数递归标记依赖指令
        while (!queue.isEmpty()) {
            Instruction instr = queue.removeFirst();

            for (Value operand : instr.getOperands()) {
                if (operand instanceof Instruction def && live.add(def)) {
                    queue.addLast(def);
                }
            }
        }

        // 3. 收集所有死指令
        List<Instruction> dead = new ArrayList<>();

        for (BasicBlock block : function.getBasicBlocks()) {
            for (Instruction instr : block.getInstructions()) {
                if (!live.contains(instr)) {
                    dead.add(instr);
                }
            }
        }

        // 4. 清除死指令之间的引用关系
        for (Instruction instr : dead) {
            instr.dropAllReferences();
        }

        // 5. 删除死指令
        for (Instruction instr : dead) {
            instr.eraseFromParent();
        }

        return !dead.isEmpty();
    }

    private boolean isEssential(Instruction instr) {
        return instr.isTerminator()
                || instr instanceof StoreInstr
                || instr instanceof CallInstr;
    }
}
