package midend.optimize.analysis;

import midend.ir.BasicBlock;
import midend.ir.Function;
import midend.ir.IRModule;
import midend.ir.instruction.*;
import midend.ir.type.IntegerType;
import midend.ir.value.ConstInt;

import java.util.*;

/**
 * 函数副作用分析
 */
public class FunctionEffects {

    private final Set<Function> pure = new LinkedHashSet<>();
    private final Set<Function> speculatable = new LinkedHashSet<>();

    public FunctionEffects(IRModule module) {
        computePure(module);
        computeSpeculatable();
    }

    public boolean isPure(Function function) {
        return pure.contains(function);
    }

    public boolean isSpeculatable(Function function) {
        return speculatable.contains(function);
    }

    private void computePure(IRModule module) {
        // 首先假设所有不直接访问内存的用户函数都是纯函数
        for (Function func : module.getFuncs()) {
            if (!func.isDeclare() && hasPureBody(func)) {
                pure.add(func);
            }
        }

        // 如果调用了非纯函数，自身也不是纯函数
        boolean changed;
        do {
            changed = pure.removeIf(func -> !callsOnlyPureFunctions(func));
        } while (changed);
    }

    private boolean hasPureBody(Function func) {
        for (BasicBlock block : func.getBasicBlocks()) {
            for (Instruction instr : block.getInstructions()) {
                if (instr instanceof LoadInstr || instr instanceof StoreInstr
                        || instr instanceof UnreachableInstr) {
                    return false;
                }
            }
        }
        return true;
    }

    private boolean callsOnlyPureFunctions(Function func) {
        for (BasicBlock block : func.getBasicBlocks()) {
            for (Instruction instr : block.getInstructions()) {
                if (instr instanceof CallInstr call && !pure.contains(call.getCallee())) {
                    return false;
                }
            }
        }
        return true;
    }

    private void computeSpeculatable() {
        Set<Function> candidates = new LinkedHashSet<>();

        for (Function func : pure) {
            if (hasAcyclicCFG(func)) {
                candidates.add(func);
            }
        }

        boolean changed;
        do {
            changed = false;

            for (Function func : candidates) {
                if (!speculatable.contains(func) && hasSpeculatableBody(func)) {
                    speculatable.add(func);
                    changed = true;
                }
            }
        } while (changed);
    }

    private boolean hasSpeculatableBody(Function func) {
        for (BasicBlock block : func.getBasicBlocks()) {
            for (Instruction instr : block.getInstructions()) {
                if (instr instanceof CallInstr call && !isSpeculatable(call.getCallee())) {
                    return false;
                }

                if (instr instanceof BinaryInstr binary && !isSafeBinary(binary)) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * 使用拓扑排序判断 CFG 中是否存在循环
     */
    private boolean hasAcyclicCFG(Function func) {
        CFG cfg = new CFG(func);
        Map<BasicBlock, Integer> indegrees = new HashMap<>();
        Deque<BasicBlock> queue = new ArrayDeque<>();

        for (BasicBlock block : func.getBasicBlocks()) {
            int degree = cfg.getPredecessors(block).size();
            indegrees.put(block, degree);

            if (degree == 0) {
                queue.addLast(block);
            }
        }

        int count = 0;

        while (!queue.isEmpty()) {
            BasicBlock block = queue.removeFirst();
            count++;

            for (BasicBlock succ : cfg.getSuccessors(block)) {
                int degree = indegrees.merge(succ, -1, Integer::sum);

                if (degree == 0) {
                    queue.addLast(succ);
                }
            }
        }

        return count == func.getBasicBlocks().size();
    }

    /**
     * 判断二元运算能否安全地提前执行
     */
    public static boolean isSafeBinary(BinaryInstr instr) {
        return switch (instr.getOp()) {
            case ADD, SUB, MUL -> true;
            case SDIV, SREM, UDIV, UREM -> hasSafeDivisor(instr);
            default -> false;
        };
    }

    private static boolean hasSafeDivisor(BinaryInstr instr) {
        if (!(instr.getOperand2() instanceof ConstInt constant)) {
            return false;
        }

        IntegerType type = (IntegerType) constant.getType();
        long mask = (1L << type.getWidth()) - 1;
        long divisor = constant.getValue() & mask;

        if (divisor == 0) {
            return false;
        }

        boolean signed = instr.getOp() == BinaryOp.SDIV || instr.getOp() == BinaryOp.SREM;

        // 有符号最小值除以 -1 可能溢出
        return !signed || divisor != mask;
    }
}
