package midend.optimize.pass;

import midend.ir.BasicBlock;
import midend.ir.Function;
import midend.ir.instruction.*;
import midend.ir.type.IRTypes;
import midend.ir.value.ConstInt;
import midend.ir.value.Value;
import midend.optimize.analysis.*;

import java.util.*;

/** 删除可证明有限且无副作用的计数循环，计算可求出的出口值。 */
public class SimplifyCountedLoops {
    private static final long UNKNOWN = -1;

    private record ExitValue(Value initial, int delta) {}

    public boolean run(Function func) {
        CFG cfg = new CFG(func);
        for (LoopAnalysis.Loop loop : new LoopAnalysis(cfg, new DominatorTree(cfg)).getLoops()) {
            if (simplify(cfg, loop)) {
                new RemoveUnreachableBlocks().run(func);
                return true;
            }
        }
        return false;
    }

    private boolean simplify(CFG cfg, LoopAnalysis.Loop loop) {
        BasicBlock header = loop.header();
        if (loop.blocks().size() != 2 || cfg.getPredecessors(header).size() != 2
                || !(header.getTerminator() instanceof BranchInstr branch) || !branch.isConditional()
                || !(branch.getCond() instanceof ICmpInstr cmp) || cmp.getParent() != header
                || cmp.getUses().size() != 1) {
            return false;
        }

        BasicBlock body = loop.blocks().stream().filter(block -> block != header).findFirst().orElseThrow();
        boolean continueOnTrue = branch.getTrueBlock() == body;
        if (!continueOnTrue && branch.getFalseBlock() != body) {
            return false;
        }
        BasicBlock exit = continueOnTrue ? branch.getFalseBlock() : branch.getTrueBlock();
        if (loop.blocks().contains(exit) || !cfg.getSuccessors(body).equals(Set.of(header))
                || !cfg.getPredecessors(body).equals(Set.of(header))) {
            return false;
        }

        List<PhiInstr> phis = new ArrayList<>();
        for (Instruction instr : header.getInstructions()) {
            if (instr instanceof PhiInstr phi) {
                phis.add(phi);
            }
            else if (instr != cmp && instr != branch) {
                return false;
            }
        }
        for (Instruction instr : body.getInstructions()) {
            if (!canDiscard(instr) || escapes(instr, loop)) {
                return false;
            }
        }

        BasicBlock preheader = cfg.getPredecessors(header).stream()
                .filter(pred -> pred != body).findFirst().orElseThrow();
        boolean ivOnLeft = cmp.getOperand1() instanceof PhiInstr phi && phi.getParent() == header;
        Value counter = ivOnLeft ? cmp.getOperand1() : cmp.getOperand2();
        Value limit = ivOnLeft ? cmp.getOperand2() : cmp.getOperand1();
        if (!(counter instanceof PhiInstr phi) || phi.getParent() != header
                || limit instanceof Instruction def && loop.blocks().contains(def.getParent())) {
            return false;
        }
        InductionVariable iv = InductionVariable.detect(phi, preheader, body);
        if (iv == null) {
            return false;
        }
        ICmpPredicate pred = ivOnLeft ? cmp.getPredicate() : cmp.getPredicate().swap();
        if (!continueOnTrue) {
            pred = pred.negate();
        }
        long trips = tripCount(iv, pred, limit);
        // 严格有符号边界配合单位步长时，继续条件保证下一步不会回绕。
        if (trips == UNKNOWN && !(pred == ICmpPredicate.SLT && iv.step() == 1
                || pred == ICmpPredicate.SGT && iv.step() == -1)) {
            return false;
        }

        Map<PhiInstr, ExitValue> values = new LinkedHashMap<>();
        for (PhiInstr current : phis) {
            if (escapes(current, loop)) {
                ExitValue value = exitValue(current, preheader, body, trips);
                if (value == null) {
                    return false;
                }
                values.put(current, value);
            }
        }

        // 保留退出边的前驱标签，从而直接保留出口 Phi 的 incoming block。
        NameAllocator names = new NameAllocator(cfg.getFunction(), "loop.exit");
        for (var entry : values.entrySet()) {
            PhiInstr current = entry.getKey();
            ExitValue value = entry.getValue();
            Value replacement = value.initial();
            if (replacement instanceof ConstInt c && c.getType().equals(IRTypes.I32)) {
                replacement = ConstantFold.constant(IRTypes.I32, c.getValue() + value.delta());
            }
            else if (value.delta() != 0) {
                Instruction add = new BinaryInstr(BinaryOp.ADD, replacement,
                        new ConstInt(IRTypes.I32, value.delta()), names.next());
                header.insertInstr(header.getInstructions().size() - 1, add);
                replacement = add;
            }
            for (var use : current.getUses()) {
                if (!loop.blocks().contains(use.user().getParent())) {
                    use.user().setOperand(use.operandIndex(), replacement);
                }
            }
        }
        branch.eraseFromParent();
        cmp.eraseFromParent();
        header.addInstr(new BranchInstr(exit));
        return true;
    }

    private boolean canDiscard(Instruction instr) {
        if (instr instanceof BinaryInstr binary) {
            return FunctionEffects.isSafeBinary(binary);
        }
        return instr instanceof BranchInstr || instr instanceof CastInstr
                || instr instanceof ICmpInstr || instr instanceof GEPInstr;
    }

    private boolean escapes(Instruction instr, LoopAnalysis.Loop loop) {
        return instr.getUses().stream().anyMatch(use -> !loop.blocks().contains(use.user().getParent()));
    }

    private long tripCount(InductionVariable iv, ICmpPredicate pred, Value limit) {
        if (!(iv.initial() instanceof ConstInt initial) || !(limit instanceof ConstInt bound)) {
            return UNKNOWN;
        }
        if (ConstantFold.foldICmp(pred, initial, bound).getValue() == 0) {
            return 0;
        }
        long start = (int) initial.getValue();
        long end = (int) bound.getValue();
        long step = iv.step();
        long distance = end - start;
        long count = switch (pred) {
            case SLT, SLE -> step > 0 ? (distance + (pred == ICmpPredicate.SLE ? 1 : 0)
                    + step - 1) / step : UNKNOWN;
            case SGT, SGE -> step < 0 ? (-distance + (pred == ICmpPredicate.SGE ? 1 : 0)
                    - step - 1) / -step : UNKNOWN;
            case EQ -> step != 0 ? 1 : UNKNOWN;
            case NE -> step != 0 && distance % step == 0 && distance / step > 0
                    ? distance / step : UNKNOWN;
            default -> UNKNOWN;
        };
        // EQ 一步后必然不相等。其余情况只接受退出前无需回绕的证明。
        if (count == UNKNOWN || pred == ICmpPredicate.EQ) {
            return count;
        }
        long last = start + count * step;
        return (int) last == last ? count : UNKNOWN;
    }

    private ExitValue exitValue(PhiInstr phi, BasicBlock preheader, BasicBlock body, long trips) {
        Value initial = phi.getIncomingValue(preheader);
        if (trips == 0) {
            return new ExitValue(initial, 0);
        }
        if (trips == UNKNOWN || !phi.getType().equals(IRTypes.I32)) {
            return null;
        }
        InductionVariable iv = InductionVariable.detect(phi, preheader, body);
        if (iv != null) {
            return new ExitValue(initial, (int) trips * iv.step());
        }

        Value incoming = phi.getIncomingValue(body);
        if (!(incoming instanceof BinaryInstr update)) {
            return null;
        }
        Value addend;
        if (update.getOp() == BinaryOp.ADD && update.getOperand2() == phi) {
            addend = update.getOperand1();
        }
        else if ((update.getOp() == BinaryOp.ADD || update.getOp() == BinaryOp.SUB)
                && update.getOperand1() == phi) {
            addend = update.getOperand2();
        }
        else {
            return null;
        }
        if (!(addend instanceof PhiInstr term) || term == phi || term.getParent() != phi.getParent()) {
            return null;
        }
        InductionVariable termIV = InductionVariable.detect(term, preheader, body);
        if (termIV == null || !(termIV.initial() instanceof ConstInt start)) {
            return null;
        }

        // 先将三角数偶数因子除以二，余下乘加在 i32 模环中计算。
        int triangular = trips % 2 == 0 ? (int) (trips / 2) * (int) (trips - 1)
                : (int) trips * (int) ((trips - 1) / 2);
        int delta = (int) trips * (int) start.getValue() + triangular * termIV.step();
        return new ExitValue(initial, update.getOp() == BinaryOp.SUB ? -delta : delta);
    }
}
