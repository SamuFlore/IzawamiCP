package midend.optimize.pass;

import midend.ir.BasicBlock;
import midend.ir.Function;
import midend.ir.instruction.*;
import midend.ir.type.IntegerType;
import midend.ir.value.ConstInt;
import midend.ir.value.Value;

import java.util.*;

public class SCCP {

    private enum Kind {
        UNKNOWN, CONSTANT, OVERDEFINED
    }

    private record Lattice(Kind kind, ConstInt constant) {}

    private record Edge(BasicBlock from, BasicBlock to) {}

    private static final Lattice UNKNOWN = new Lattice(Kind.UNKNOWN, null);
    private static final Lattice OVERDEFINED = new Lattice(Kind.OVERDEFINED, null);

    private final Map<Value, Lattice> states = new IdentityHashMap<>();
    private final Set<BasicBlock> executableBlocks = new HashSet<>();
    private final Set<Edge> executableEdges = new HashSet<>();

    private final Deque<Instruction> worklist = new ArrayDeque<>();
    private final Set<Instruction> pending = new HashSet<>();

    public boolean run(Function func) {
        states.clear();
        executableBlocks.clear();
        executableEdges.clear();
        worklist.clear();
        pending.clear();

        markBlock(func.getBasicBlocks().get(0));

        boolean changed;

        do {
            drainWorklist();
            changed = resolveUnknownBranches(func);
        } while (changed);

        return rewrite(func);
    }

    private void enqueue(Instruction instr) {
        if (pending.add(instr)) {
            worklist.addLast(instr);
        }
    }

    private void markBlock(BasicBlock block) {
        if (executableBlocks.add(block)) {
            for (Instruction instr : block.getInstructions()) {
                enqueue(instr);
            }
        }
    }

    private boolean markEdge(BasicBlock from, BasicBlock to) {
        if (!executableEdges.add(new Edge(from, to))) {
            return false;
        }

        if (!executableBlocks.contains(to)) {
            markBlock(to);
        }
        else {
            // 新入边可能改变已经访问过的 Phi 的值
            for (Instruction instr : to.getInstructions()) {
                if (!(instr instanceof PhiInstr)) {
                    break;
                }

                enqueue(instr);
            }
        }

        return true;
    }

    private void drainWorklist() {
        while (!worklist.isEmpty()) {
            Instruction instr = worklist.removeFirst();
            pending.remove(instr);

            if (instr instanceof BranchInstr branch) {
                visitBranch(branch);
            }
            else if (instr.getType() instanceof IntegerType) {
                update(instr, evaluate(instr));
            }
        }
    }

    private Lattice constant(ConstInt value) {
        IntegerType type = (IntegerType) value.getType();
        ConstInt normalized = ConstantFold.constant(type, value.getValue());

        return new Lattice(Kind.CONSTANT, normalized);
    }

    private Lattice stateOf(Value value) {
        if (value instanceof ConstInt c) {
            return constant(c);
        }

        if (value instanceof Instruction && value.getType() instanceof IntegerType) {
            return states.getOrDefault(value, UNKNOWN);
        }

        // 形参、内存对象等外部输入不是已知常量
        return OVERDEFINED;
    }

    private Lattice join(Lattice a, Lattice b) {
        if (a.kind() == Kind.UNKNOWN) {
            return b;
        }

        if (b.kind() == Kind.UNKNOWN) {
            return a;
        }

        if (a.kind() == Kind.OVERDEFINED || b.kind() == Kind.OVERDEFINED) {
            return OVERDEFINED;
        }

        return a.constant().equals(b.constant()) ? a : OVERDEFINED;
    }

    private void update(Instruction instr, Lattice value) {
        Lattice old = stateOf(instr);
        Lattice next = join(old, value);

        if (old.equals(next)) {
            return;
        }

        states.put(instr, next);

        // 只重新分析真正依赖该值且所在块可执行的指令
        for (var use : instr.getUses()) {
            Instruction user = use.user();

            if (executableBlocks.contains(user.getParent())) {
                enqueue(user);
            }
        }
    }

    private void visitBranch(BranchInstr branch) {
        BasicBlock from = branch.getParent();

        if (!branch.isConditional()) {
            markEdge(from, branch.getTarget());
            return;
        }

        Lattice cond = stateOf(branch.getCond());

        switch (cond.kind()) {
            case UNKNOWN -> {
                // 等待条件的值进一步确定
            }

            case CONSTANT -> {
                boolean taken = (cond.constant().getValue() & 1) != 0;
                markEdge(from, taken ? branch.getTrueBlock() : branch.getFalseBlock());
            }

            case OVERDEFINED -> {
                markEdge(from, branch.getTrueBlock());
                markEdge(from, branch.getFalseBlock());
            }
        }
    }

    private Lattice evaluate(Instruction instr) {
        if (instr instanceof PhiInstr phi) {
            return evaluatePhi(phi);
        }

        if (instr instanceof BinaryInstr binary) {
            return evaluateBinary(binary);
        }

        if (instr instanceof ICmpInstr cmp) {
            return evaluateICmp(cmp);
        }

        if (instr instanceof CastInstr cast) {
            return evaluateCast(cast);
        }

        // Load、Call 等暂不在 SCCP 中进一步求值
        return OVERDEFINED;
    }

    private Lattice evaluatePhi(PhiInstr phi) {
        Lattice result = UNKNOWN;
        BasicBlock block = phi.getParent();

        for (int i = 0; i < phi.getIncomingCount(); i++) {
            BasicBlock pred = phi.getIncomingBlock(i);

            if (executableEdges.contains(new Edge(pred, block))) {
                result = join(result, stateOf(phi.getIncomingValue(i)));
            }
        }

        return result;
    }

    private Lattice evaluateBinary(BinaryInstr instr) {
        Lattice lhs = stateOf(instr.getOperand1());
        Lattice rhs = stateOf(instr.getOperand2());

        if (lhs.kind() == Kind.OVERDEFINED || rhs.kind() == Kind.OVERDEFINED) {
            return OVERDEFINED;
        }

        if (lhs.kind() == Kind.UNKNOWN || rhs.kind() == Kind.UNKNOWN) {
            return UNKNOWN;
        }

        IntegerType type = (IntegerType) instr.getType();

        ConstInt result = ConstantFold.foldBinary(
                instr.getOp(), type, lhs.constant(), rhs.constant());

        // 无法合法求值的除法或取余，不折叠
        return result == null ? OVERDEFINED : constant(result);
    }

    private Lattice evaluateICmp(ICmpInstr instr) {
        Lattice lhs = stateOf(instr.getOperand1());
        Lattice rhs = stateOf(instr.getOperand2());

        if (lhs.kind() == Kind.OVERDEFINED || rhs.kind() == Kind.OVERDEFINED) {
            return OVERDEFINED;
        }

        if (lhs.kind() == Kind.UNKNOWN || rhs.kind() == Kind.UNKNOWN) {
            return UNKNOWN;
        }

        return constant(ConstantFold.foldICmp(
                instr.getPredicate(), lhs.constant(), rhs.constant()));
    }

    private Lattice evaluateCast(CastInstr instr) {
        Lattice operand = stateOf(instr.getOperand());

        if (operand.kind() != Kind.CONSTANT) {
            return operand;
        }

        IntegerType source = (IntegerType) operand.constant().getType();
        IntegerType target = (IntegerType) instr.getType();

        long mask = (1L << source.getWidth()) - 1;
        long value = operand.constant().getValue() & mask;

        return constant(ConstantFold.constant(target, value));
    }

    private boolean resolveUnknownBranches(Function func) {
        boolean changed = false;

        for (BasicBlock block : func.getBasicBlocks()) {
            if (!executableBlocks.contains(block)) {
                continue;
            }

            if (block.getTerminator() instanceof BranchInstr branch && branch.isConditional()
                    && stateOf(branch.getCond()).kind() == Kind.UNKNOWN) {
                changed |= markEdge(block, branch.getTrueBlock());
                changed |= markEdge(block, branch.getFalseBlock());
            }
        }

        return changed;
    }

    private boolean rewrite(Function func) {
        boolean changed = false;

        for (BasicBlock block : func.getBasicBlocks()) {
            if (!executableBlocks.contains(block)) {
                continue;
            }

            for (Instruction instr : new ArrayList<>(block.getInstructions())) {
                Lattice state = states.getOrDefault(instr, UNKNOWN);

                if (state.kind() == Kind.CONSTANT) {
                    instr.replaceAllUsesWith(state.constant());
                    instr.eraseFromParent();

                    changed = true;
                }
            }
        }

        return changed;
    }
}
