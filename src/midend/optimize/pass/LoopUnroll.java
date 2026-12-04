package midend.optimize.pass;

import midend.ir.BasicBlock;
import midend.ir.Function;
import midend.ir.instruction.*;
import midend.ir.type.IRTypes;
import midend.ir.value.ConstInt;
import midend.ir.value.Value;
import midend.optimize.analysis.*;

import java.util.*;

/**
 * 循环展开
 */
public class LoopUnroll {

    private static final int MAX_TRIP_COUNT = 8;
    private static final int MAX_EXPANDED_INSTRS = 96;

    public boolean run(Function func) {
        CFG cfg = new CFG(func);
        DominatorTree tree = new DominatorTree(cfg);
        LoopAnalysis analysis = new LoopAnalysis(cfg, tree);
        NameAllocator names = new NameAllocator(func, "unroll");

        for (LoopAnalysis.Loop loop : analysis.getLoops()) {
            if (tryUnroll(func, cfg, loop, names)) {
                return true;
            }
        }

        return false;
    }

    private boolean tryUnroll(Function func, CFG cfg, LoopAnalysis.Loop loop, NameAllocator names) {
        if (loop.blocks().size() != 2) {
            return false;
        }

        BasicBlock header = loop.header();

        BasicBlock body = loop.blocks().stream()
                .filter(block -> block != header).findFirst().orElseThrow();

        if (cfg.getPredecessors(header).size() != 2
                || !cfg.getPredecessors(body).equals(Set.of(header))) {
            return false;
        }

        if (!(body.getTerminator() instanceof BranchInstr back)
                || back.isConditional() || back.getTarget() != header) {
            return false;
        }

        BasicBlock preheader = cfg.getPredecessors(header).stream()
                .filter(block -> block != body).findFirst().orElseThrow();

        if (!(header.getTerminator() instanceof BranchInstr branch)
                || !branch.isConditional()) {
            return false;
        }

        boolean continueOnTrue = branch.getTrueBlock() == body;

        if (!continueOnTrue && branch.getFalseBlock() != body) {
            return false;
        }

        BasicBlock exit = continueOnTrue ? branch.getFalseBlock() : branch.getTrueBlock();

        if (loop.blocks().contains(exit)) {
            return false;
        }

        if (!(branch.getCond() instanceof ICmpInstr cmp) || cmp.getParent() != header
                || cmp.getUses().size() != 1) {
            return false;
        }

        List<PhiInstr> phis = new ArrayList<>();

        // Header 只允许 Phi、比较指令和跳转
        for (Instruction instr : header.getInstructions()) {
            if (instr instanceof PhiInstr phi) {
                phis.add(phi);
            }
            else if (instr != cmp && instr != branch) {
                return false;
            }
        }

        int tripCount = computeTripCount(cmp, phis, preheader, body, continueOnTrue);

        if (tripCount < 0) {
            return false;
        }

        List<Instruction> bodyInstrs = new ArrayList<>(body.getInstructions());
        bodyInstrs.remove(bodyInstrs.size() - 1);

        if (bodyInstrs.size() * tripCount > MAX_EXPANDED_INSTRS) {
            return false;
        }

        for (Instruction instr : bodyInstrs) {
            if (instr instanceof AllocaInstr || instr instanceof PhiInstr) {
                return false;
            }

            // 循环体中的定义只允许在循环内部使用
            if (instr.getUses().stream().anyMatch(use ->
                    !loop.blocks().contains(use.user().getParent()))) {
                return false;
            }
        }

        expand(header, body, preheader, exit, cmp, branch, phis, bodyInstrs, tripCount, names);

        new RemoveUnreachableBlocks().run(func);

        return true;
    }

    private int computeTripCount(ICmpInstr cmp, List<PhiInstr> phis, BasicBlock preheader,
                                 BasicBlock body, boolean continueOnTrue) {
        for (PhiInstr phi : phis) {
            InductionVariable iv = InductionVariable.detect(phi, preheader, body);

            if (iv == null || !(iv.initial() instanceof ConstInt initial)) {
                continue;
            }

            boolean ivOnLeft = cmp.getOperand1() == phi;
            Value bound = ivOnLeft ? cmp.getOperand2() : cmp.getOperand1();

            if (!ivOnLeft && cmp.getOperand2() != phi) {
                continue;
            }

            if (!(bound instanceof ConstInt constant)) {
                continue;
            }

            int value = (int) initial.getValue();
            int limit = (int) constant.getValue();

            // 模拟归纳变量的演进，得到精确的循环次数
            for (int count = 0; count <= MAX_TRIP_COUNT; count++) {
                int lhs = ivOnLeft ? value : limit;
                int rhs = ivOnLeft ? limit : value;

                boolean condition = evaluate(cmp.getPredicate(), lhs, rhs);

                if (condition != continueOnTrue) {
                    return count;
                }

                value += iv.step();
            }
        }

        return -1;
    }

    private boolean evaluate(ICmpPredicate predicate, int lhs, int rhs) {
        return switch (predicate) {
            case EQ -> lhs == rhs;
            case NE -> lhs != rhs;
            case SLT -> lhs < rhs;
            case SLE -> lhs <= rhs;
            case SGT -> lhs > rhs;
            case SGE -> lhs >= rhs;
            case ULT -> Integer.compareUnsigned(lhs, rhs) < 0;
            case ULE -> Integer.compareUnsigned(lhs, rhs) <= 0;
            case UGT -> Integer.compareUnsigned(lhs, rhs) > 0;
            case UGE -> Integer.compareUnsigned(lhs, rhs) >= 0;
        };
    }

    private void expand(BasicBlock header, BasicBlock body, BasicBlock preheader,
                        BasicBlock exit, ICmpInstr cmp, BranchInstr branch, List<PhiInstr> phis,
                        List<Instruction> bodyInstrs, int tripCount, NameAllocator names) {
        Map<Value, Value> current = new IdentityHashMap<>();

        // 第一次迭代使用 Phi 的初始值
        for (PhiInstr phi : phis) {
            current.put(phi, phi.getIncomingValue(preheader));
        }

        int index = header.getInstructions().indexOf(cmp);

        for (int i = 0; i < tripCount; i++) {
            Map<Value, Value> mapping = new IdentityHashMap<>(current);

            // 按原始顺序复制本次迭代的指令
            for (Instruction instr : bodyInstrs) {
                String name = instr.getType().equals(IRTypes.VOID) ? null : names.next();
                Instruction copy = InstructionCloner.copy(instr, name);

                for (int j = 0; j < instr.getOperands().size(); j++) {
                    Value operand = instr.getOperands().get(j);
                    copy.setOperand(j, mapping.getOrDefault(operand, operand));
                }

                header.insertInstr(index++, copy);
                mapping.put(instr, copy);
            }

            // 所有 Phi 必须同时更新，不能边计算边覆盖
            Map<Value, Value> next = new IdentityHashMap<>();

            for (PhiInstr phi : phis) {
                Value incoming = phi.getIncomingValue(body);
                next.put(phi, mapping.getOrDefault(incoming, incoming));
            }

            current = next;
        }

        // 循环结束时，Phi 的值为最后一次迭代后的结果
        for (PhiInstr phi : phis) {
            phi.replaceAllUsesWith(current.get(phi));
        }

        for (PhiInstr phi : phis) {
            phi.eraseFromParent();
        }

        branch.eraseFromParent();
        cmp.eraseFromParent();

        header.addInstr(new BranchInstr(exit));
    }
}
