package midend.optimize.pass;

import config.CPConfig;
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

    private record ExitValue(Value initial, Value overwrite, Affine update) {
        boolean requiresIteration() {
            return overwrite != null || update.self == 0;
        }
    }

    // 回边值 = self * 当前值 + constant + sum(terms) + slope * 迭代下标。
    private static class Affine {
        final Map<Value, Integer> terms = new LinkedHashMap<>();
        int self;
        int constant;
        int slope;
        int remainingNodes = 128;

        void addTerm(Value value, int factor) {
            if (value instanceof ConstInt c) {
                constant += (int) c.getValue() * factor;
            }
            else {
                int total = terms.getOrDefault(value, 0) + factor;
                if (total == 0) {
                    terms.remove(value);
                }
                else {
                    terms.put(value, total);
                }
            }
        }

        boolean hasIntercept() {
            return constant != 0 || !terms.isEmpty();
        }
    }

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
        boolean unitStrict = pred == ICmpPredicate.SLT && iv.step() == 1
                || pred == ICmpPredicate.SGT && iv.step() == -1;
        boolean unitNE = pred == ICmpPredicate.NE && (iv.step() == 1 || iv.step() == -1);
        boolean unitInclusive = pred == ICmpPredicate.SLE && iv.step() == 1
                || pred == ICmpPredicate.SGE && iv.step() == -1;
        int extreme = iv.step() == 1 ? Integer.MAX_VALUE : Integer.MIN_VALUE;
        long trips = tripCount(iv, pred, limit);
        if (trips == UNKNOWN && CPConfig.ENABLE_SYMBOLIC_COUNTED_LOOPS && unitNE
                && iv.initial() instanceof ConstInt start && limit instanceof ConstInt bound) {
            int distance = (int) bound.getValue() - (int) start.getValue();
            trips = Integer.toUnsignedLong(iv.step() == 1 ? distance : -distance);
        }
        boolean guarded = false;
        if (trips == UNKNOWN && !unitStrict) {
            if (!CPConfig.ENABLE_SYMBOLIC_COUNTED_LOOPS || !(unitNE || unitInclusive)) {
                return false;
            }
            if (unitInclusive && limit instanceof ConstInt bound && (int) bound.getValue() == extreme) {
                return false;
            }
            guarded = unitInclusive && !(limit instanceof ConstInt);
        }

        Map<PhiInstr, ExitValue> values = new LinkedHashMap<>();
        for (PhiInstr current : phis) {
            if (escapes(current, loop)) {
                if (trips == UNKNOWN && !CPConfig.ENABLE_SYMBOLIC_COUNTED_LOOPS) {
                    return false;
                }
                ExitValue value = exitValue(current, preheader, body, loop, trips);
                if (value == null) {
                    return false;
                }
                values.put(current, value);
            }
        }

        NameAllocator names = new NameAllocator(cfg.getFunction(), "loop.exit");
        branch.eraseFromParent();
        cmp.eraseFromParent();
        if (trips != UNKNOWN || (values.isEmpty() && !guarded)) {
            // 保留退出边的前驱标签，从而直接保留出口 Phi 的 incoming block。
            Emitter emitter = new Emitter(header, names, constant((int) trips));
            for (var entry : values.entrySet()) {
                Value replacement = evaluate(entry.getValue(), emitter, trips);
                replaceOutsideUses(entry.getKey(), loop, replacement);
            }
            header.addInstr(new BranchInstr(exit));
        }
        else {
            emitSymbolic(cfg.getFunction(), loop, exit, iv, pred, limit, names, values, guarded, extreme);
        }
        return true;
    }

    private void emitSymbolic(Function func, LoopAnalysis.Loop loop, BasicBlock exit,
                              InductionVariable iv, ICmpPredicate pred, Value limit, NameAllocator names,
                              Map<PhiInstr, ExitValue> values, boolean guarded, int extreme) {
        BasicBlock header = loop.header();
        BasicBlock check = header;
        if (guarded) {
            BasicBlock infinite = newBlock(func, names);
            check = newBlock(func, names);
            // 极值边界让原条件对所有 i32 都为真。循环体无可观察操作，只需保留不终止语义。
            infinite.addInstr(new BranchInstr(infinite));
            ICmpInstr guard = new ICmpInstr(ICmpPredicate.EQ, limit, constant(extreme), names.next());
            header.addInstr(guard);
            header.addInstr(new BranchInstr(guard, infinite, check));
        }

        // NE 的模差本身可以表示零次。只有覆盖型出口值仍需跳过最后一次迭代的求值。
        boolean zeroEdge = !values.isEmpty()
                && (pred != ICmpPredicate.NE || values.values().stream().anyMatch(ExitValue::requiresIteration));
        BasicBlock closed = check;
        BasicBlock join = check;
        if (zeroEdge) {
            closed = newBlock(func, names);
            join = newBlock(func, names);
            ICmpInstr enter = new ICmpInstr(pred, iv.initial(), limit, names.next());
            check.addInstr(enter);
            check.addInstr(new BranchInstr(enter, closed, join));
        }

        if (!values.isEmpty()) {
            Emitter emitter = new Emitter(closed, names, null);
            Value start = iv.step() == 1 ? iv.initial() : limit;
            Value end = iv.step() == 1 ? limit : iv.initial();
            emitter.trips = emitter.binary(BinaryOp.SUB, end, start);
            if (pred == ICmpPredicate.SLE || pred == ICmpPredicate.SGE) {
                emitter.trips = emitter.binary(BinaryOp.ADD, emitter.trips, constant(1));
            }
            for (var entry : values.entrySet()) {
                ExitValue value = entry.getValue();
                Value replacement = evaluate(value, emitter, UNKNOWN);
                if (zeroEdge && replacement != value.initial()) {
                    PhiInstr merged = new PhiInstr(entry.getKey().getType(), names.next());
                    join.addInstr(merged);
                    merged.addIncoming(value.initial(), check);
                    merged.addIncoming(replacement, closed);
                    replacement = merged;
                }
                replaceOutsideUses(entry.getKey(), loop, replacement);
            }
        }

        if (zeroEdge) {
            closed.addInstr(new BranchInstr(join));
        }
        for (Instruction instr : exit.getInstructions()) {
            if (!(instr instanceof PhiInstr phi)) {
                break;
            }
            for (int i = 0; i < phi.getIncomingCount(); i++) {
                if (phi.getIncomingBlock(i) == header) {
                    phi.setOperand(i * 2 + 1, join);
                }
            }
        }
        join.addInstr(new BranchInstr(exit));
    }

    private BasicBlock newBlock(Function func, NameAllocator names) {
        BasicBlock block = new BasicBlock(names.next());
        func.addBasicBlock(block);
        return block;
    }

    private void replaceOutsideUses(PhiInstr phi, LoopAnalysis.Loop loop, Value replacement) {
        for (var use : phi.getUses()) {
            if (!loop.blocks().contains(use.user().getParent())) {
                use.user().setOperand(use.operandIndex(), replacement);
            }
        }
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

    private ExitValue exitValue(PhiInstr phi, BasicBlock preheader, BasicBlock body,
                                LoopAnalysis.Loop loop, long trips) {
        Value initial = phi.getIncomingValue(preheader);
        if (trips == 0) {
            return new ExitValue(initial, initial, null);
        }

        Value incoming = phi.getIncomingValue(body);
        if (!(incoming instanceof Instruction def) || !loop.blocks().contains(def.getParent())) {
            return new ExitValue(initial, incoming, null);
        }
        if (!phi.getType().equals(IRTypes.I32)) {
            return null;
        }
        Affine update = new Affine();
        if (!collect(incoming, 1, phi, preheader, body, loop, update)) {
            return null;
        }
        boolean linear = update.self == 0 || update.self == 1;
        boolean geometric = update.slope == 0 && !update.hasIntercept();
        boolean alternating = update.self == -1 && update.slope == 0;
        if (!linear && (trips == UNKNOWN || !(geometric || alternating))) {
            return null;
        }
        return new ExitValue(initial, null, update);
    }

    private boolean collect(Value value, int factor, PhiInstr accumulator, BasicBlock preheader,
                            BasicBlock body, LoopAnalysis.Loop loop, Affine result) {
        if (factor == 0) {
            return true;
        }
        // 限制共享子表达式反复展开的成本。
        if (--result.remainingNodes < 0) {
            return false;
        }
        if (value == accumulator) {
            result.self += factor;
        }
        else if (!(value instanceof Instruction def) || !loop.blocks().contains(def.getParent())) {
            result.addTerm(value, factor);
        }
        else if (def instanceof PhiInstr phi) {
            InductionVariable term = InductionVariable.detect(phi, preheader, body);
            if (term == null) {
                return false;
            }
            result.addTerm(term.initial(), factor);
            result.slope += term.step() * factor;
        }
        else if (def instanceof BinaryInstr binary) {
            Value lhs = binary.getOperand1();
            Value rhs = binary.getOperand2();
            switch (binary.getOp()) {
                case ADD, SUB -> {
                    int sign = binary.getOp() == BinaryOp.ADD ? factor : -factor;
                    return collect(lhs, factor, accumulator, preheader, body, loop, result)
                            && collect(rhs, sign, accumulator, preheader, body, loop, result);
                }
                case MUL -> {
                    if (lhs instanceof ConstInt c) {
                        return collect(rhs, factor * (int) c.getValue(), accumulator, preheader, body, loop, result);
                    }
                    if (rhs instanceof ConstInt c) {
                        return collect(lhs, factor * (int) c.getValue(), accumulator, preheader, body, loop, result);
                    }
                    return false;
                }
                default -> {
                    return false;
                }
            }
        }
        else {
            return false;
        }
        return true;
    }

    private Value evaluate(ExitValue value, Emitter emitter, long trips) {
        if (value.overwrite() != null) {
            return value.overwrite();
        }

        Affine form = value.update();
        Value init = value.initial();
        if (form.self != 0 && form.self != 1) {
            if (!form.hasIntercept()) {
                return emitter.scale(init, power(form.self, trips));
            }
            return (trips & 1) == 0 ? init : emitter.binary(BinaryOp.SUB, emitter.intercept(form), init);
        }

        Value base = emitter.intercept(form);
        if (form.self == 0) {
            if (form.slope == 0) {
                return base;
            }
            Value last = emitter.binary(BinaryOp.SUB, emitter.trips, constant(1));
            return emitter.binary(BinaryOp.ADD, base, emitter.scale(last, form.slope));
        }

        Value delta = emitter.binary(BinaryOp.MUL, base, emitter.trips);
        if (form.slope != 0) {
            delta = emitter.binary(BinaryOp.ADD, delta, emitter.scale(emitter.triangular(), form.slope));
        }
        return emitter.binary(BinaryOp.ADD, init, delta);
    }

    private int power(int base, long exponent) {
        int result = 1;
        for (long n = exponent; n != 0; n >>>= 1) {
            if ((n & 1) != 0) {
                result *= base;
            }
            base *= base;
        }
        return result;
    }

    private static ConstInt constant(int value) {
        return new ConstInt(IRTypes.I32, value);
    }

    private static class Emitter {
        private final BasicBlock block;
        private final NameAllocator names;
        private Value trips;
        private Value triangular;

        Emitter(BasicBlock block, NameAllocator names, Value trips) {
            this.block = block;
            this.names = names;
            this.trips = trips;
        }

        Value intercept(Affine form) {
            Value value = constant(form.constant);
            for (var term : form.terms.entrySet()) {
                value = binary(BinaryOp.ADD, value, scale(term.getKey(), term.getValue()));
            }
            return value;
        }

        Value scale(Value value, int factor) {
            return binary(BinaryOp.MUL, value, constant(factor));
        }

        Value triangular() {
            if (triangular == null) {
                // t 是无符号行程。乘法前先将偶数因子除以二，保留回绕前的最低 32 位。
                Value half = binary(BinaryOp.UDIV, trips, constant(2));
                Value parity = binary(BinaryOp.UREM, trips, constant(2));
                Value other = binary(BinaryOp.ADD, binary(BinaryOp.SUB, trips, constant(1)), parity);
                triangular = binary(BinaryOp.MUL, half, other);
            }
            return triangular;
        }

        Value binary(BinaryOp op, Value lhs, Value rhs) {
            if (lhs instanceof ConstInt a && rhs instanceof ConstInt b) {
                return ConstantFold.foldBinary(op, IRTypes.I32, a, b);
            }
            if (op == BinaryOp.ADD) {
                if (lhs instanceof ConstInt a && a.getValue() == 0) {
                    return rhs;
                }
                if (rhs instanceof ConstInt b && b.getValue() == 0) {
                    return lhs;
                }
            }
            if (op == BinaryOp.MUL) {
                ConstInt c = lhs instanceof ConstInt a ? a : rhs instanceof ConstInt b ? b : null;
                if (c != null && c.getValue() == 0) {
                    return c;
                }
                if (c != null && c.getValue() == 1) {
                    return lhs == c ? rhs : lhs;
                }
            }
            BinaryInstr instr = new BinaryInstr(op, lhs, rhs, names.next());
            block.addInstr(instr);
            return instr;
        }
    }
}
