
package midend.optimize.pass;

import midend.ir.BasicBlock;
import midend.ir.Function;
import midend.ir.instruction.*;
import midend.ir.type.IRType;
import midend.ir.type.IRTypes;
import midend.ir.type.IntegerType;
import midend.ir.value.ConstInt;
import midend.ir.value.Value;
import midend.optimize.analysis.CFG;
import midend.optimize.analysis.DominatorTree;
import midend.optimize.analysis.FunctionEffects;

import java.util.*;

/**
 * 全局公共子表达式消除
 */
public class GVN {

    /**
     * 键：操作数、操作符、类型
     */
    private record ExprKey(Object op, IRType type, List<Value> operands) {}
    private record Visit(Iterator<BasicBlock> children, List<ExprKey> inserted) {}
    private DominatorTree tree;
    private final Map<ExprKey, Instruction> available = new HashMap<>();
    private boolean modified;
    private FunctionEffects effects;

    public boolean run(Function function, FunctionEffects effects) {
        this.effects = effects;
        tree = new DominatorTree(new CFG(function));

        available.clear();
        modified = false;

        visit(tree.getEntry());

        return modified;
    }


    private void visit(BasicBlock block) {
        Deque<Visit> stack = new ArrayDeque<>();
        stack.push(enter(block));
        while (!stack.isEmpty()) {
            Visit current = stack.peek();
            if (current.children().hasNext()) {
                stack.push(enter(current.children().next()));
            }
            else {
                // 离开当前支配树节点，恢复原来的表达式表。
                for (ExprKey key : stack.pop().inserted()) {
                    available.remove(key);
                }
            }
        }
    }

    private Visit enter(BasicBlock block) {
        List<ExprKey> inserted = new ArrayList<>();

        for (Instruction instr : new ArrayList<>(block.getInstructions())) {

            ExprKey key = getKey(instr);

            if (key == null) {
                continue;
            }

            Instruction existing = available.get(key);

            // 对于交换律成立的表达式，
            // 也尝试查找交换操作数后的表达式
            if (existing == null && isCommutative(instr)) {
                List<Value> operands = key.operands();

                ExprKey reversed = new ExprKey(key.op(), key.type(), List.of(operands.get(1), operands.get(0)));

                existing = available.get(reversed);
            }

            if (existing != null) {
                instr.replaceAllUsesWith(existing);
                instr.eraseFromParent();

                modified = true;
            }
            else {
                available.put(key, instr);
                inserted.add(key);
            }
        }

        return new Visit(tree.getChildren(block).iterator(), inserted);
    }

    private ExprKey getKey(Instruction instr) {
        Object op;

        if (instr instanceof BinaryInstr binary) {
            op = binary.getOp();
        }
        else if (instr instanceof ICmpInstr icmp) {
            op = icmp.getPredicate();
        }
        else if (instr instanceof CastInstr cast) {
            op = cast.getOp();
        }
        else if (instr instanceof GEPInstr) {
            op = GEPInstr.class;
        }
        else if (instr instanceof CallInstr call) {
            if (!effects.isPure(call.getCallee()) || call.getType().equals(IRTypes.VOID)) {
                return null;
            }
            op = CallInstr.class;
        }
        else {
            return null;
        }

        List<Value> operands = new ArrayList<>();

        for (Value value : instr.getOperands()) {
            operands.add(normalize(value));
        }

        return new ExprKey(op, instr.getType(), List.copyOf(operands));
    }

    /**
     * 统一常量的位模式，使相同整数能够匹配
     */
    private Value normalize(Value value) {
        if (value instanceof ConstInt constant) {
            IntegerType type = (IntegerType) constant.getType();

            long mask = (1L << type.getWidth()) - 1;

            return new ConstInt(type, constant.getValue() & mask);
        }

        return value;
    }

    private boolean isCommutative(Instruction instr) {
        if (instr instanceof BinaryInstr binary) {
            return binary.getOp() == BinaryOp.ADD
                    || binary.getOp() == BinaryOp.MUL;
        }

        if (instr instanceof ICmpInstr icmp) {
            return icmp.getPredicate() == ICmpPredicate.EQ
                    || icmp.getPredicate() == ICmpPredicate.NE;
        }

        return false;
    }
}
