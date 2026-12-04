
package backend.optimize.regalloc;

import backend.mips.operand.MipsReg;
import midend.ir.BasicBlock;
import midend.ir.Function;
import midend.ir.instruction.*;
import midend.ir.value.Value;
import midend.optimize.analysis.CFG;
import midend.optimize.analysis.DominatorTree;
import midend.optimize.analysis.LoopAnalysis;

import java.util.*;

import static backend.mips.operand.MipsReg.*;

/**
 * 寄存器分配，图着色
 */
public class RegisterAllocator {

    public static final List<MipsReg> CALLEE_SAVED = List.of(S0, S1, S2, S3, S4, S5, S6, S7);
    public static final List<MipsReg> CALLER_SAVED = List.of(T4, T5, T6, T7, T8);
    private final Map<Value, Set<Value>> graph = new LinkedHashMap<>();
    private final Set<Value> liveAcrossCall = new LinkedHashSet<>();
    private final Map<BasicBlock, Long> blockWeights = new IdentityHashMap<>();
    private final Map<Value, Map<Value, Long>> affinity = new IdentityHashMap<>();

    public Map<Value, MipsReg> allocate(Function function) {
        graph.clear();
        liveAcrossCall.clear();

        LivenessAnalysis analysis = new LivenessAnalysis(function);

        for (Value value : analysis.getCandidates()) {
            graph.put(value, new LinkedHashSet<>());
        }

        buildGraph(function, analysis);
        computeBlockWeights(function);
        buildAffinity(function);

        return colorGraph();
    }


    private void buildGraph(Function function, LivenessAnalysis analysis) {
        Set<Value> candidates = analysis.getCandidates();

        for (BasicBlock block : function.getBasicBlocks()) {

            Set<Value> live = new LinkedHashSet<>(analysis.getLiveOut(block));

            List<Instruction> instructions = block.getInstructions();

            List<PhiInstr> phis = new ArrayList<>();

            // 从块尾向块首逆向扫描
            for (int i = instructions.size() - 1; i >= 0; i--) {

                Instruction instr = instructions.get(i);

                if (instr instanceof PhiInstr phi) {
                    phis.add(phi);
                    continue;
                }

                // 当前定义不能覆盖仍然活跃的 Value
                if (candidates.contains(instr)) {
                    for (Value value : live) {
                        addEdge(instr, value);
                    }

                    live.remove(instr);
                }

                // Call 的返回值不属于跨 Call 存活的旧值
                if (instr instanceof CallInstr call && !call.getCallee().isDeclare()) {
                    liveAcrossCall.addAll(live);
                }

                // 当前指令的操作数在执行前必须存活
                for (Value operand : instr.getOperands()) {
                    if (candidates.contains(operand)) {
                        live.add(operand);
                    }
                }
            }

            // Phi 的所有结果在块入口并行定义
            for (PhiInstr phi : phis) {
                if (candidates.contains(phi)) {
                    for (Value value : live) {
                        addEdge(phi, value);
                    }
                }
            }

            // 不同 Phi 的结果不能覆盖彼此
            for (int i = 0; i < phis.size(); i++) {
                if (!candidates.contains(phis.get(i))) {
                    continue;
                }

                for (int j = i + 1; j < phis.size(); j++) {
                    if (candidates.contains(phis.get(j))) {
                        addEdge(phis.get(i), phis.get(j));
                    }
                }
            }
        }

        // 所有使用到的形参在函数入口同时定义
        List<Value> args = new ArrayList<>();

        for (Value arg : function.getArgs()) {
            if (candidates.contains(arg)) {
                args.add(arg);
            }
        }

        for (int i = 0; i < args.size(); i++) {
            for (int j = i + 1; j < args.size(); j++) {
                addEdge(args.get(i), args.get(j));
            }
        }
    }

    private void addEdge(Value a, Value b) {
        if (a == b) {
            return;
        }

        graph.get(a).add(b);
        graph.get(b).add(a);
    }


    private Map<Value, MipsReg> colorGraph() {
        Map<Value, MipsReg> allocation = new IdentityHashMap<>();

        List<Value> order = new ArrayList<>(graph.keySet());

        Map<Value, Long> costs = new IdentityHashMap<>();

        for (Value value : order) {
            costs.put(value, spillCost(value));
        }

        order.sort(Comparator.<Value>comparingLong(costs::get).reversed()
                .thenComparing(Comparator.<Value>comparingInt(
                        value -> graph.get(value).size()).reversed()));

        for (Value value : order) {
            Set<MipsReg> occupied = EnumSet.noneOf(MipsReg.class);

            for (Value neighbor : graph.get(value)) {
                MipsReg reg = allocation.get(neighbor);

                if (reg != null) {
                    occupied.add(reg);
                }
            }

            List<MipsReg> choices = new ArrayList<>();

            if (!liveAcrossCall.contains(value)) {
                choices.addAll(CALLER_SAVED);
            }

            choices.addAll(CALLEE_SAVED);

            MipsReg best = null;
            long bestScore = -1;

            for (MipsReg reg : choices) {
                if (occupied.contains(reg)) {
                    continue;
                }

                long score = registerPreference(value, reg, allocation);

                if (score > bestScore) {
                    best = reg;
                    bestScore = score;
                }
            }

            if (best != null) {
                allocation.put(value, best);
            }
        }

        return allocation;
    }

    private void computeBlockWeights(Function func) {
        blockWeights.clear();

        CFG cfg = new CFG(func);
        DominatorTree tree = new DominatorTree(cfg);
        LoopAnalysis analysis = new LoopAnalysis(cfg, tree);

        for (BasicBlock block : func.getBasicBlocks()) {
            blockWeights.put(block, 1L);
        }

        for (LoopAnalysis.Loop loop : analysis.getLoops()) {
            for (BasicBlock block : loop.blocks()) {
                long weight = blockWeights.get(block);
                blockWeights.put(block, Math.min(weight * 8, 4096L));
            }
        }
    }

    private long spillCost(Value value) {
        long cost = 0;

        for (var use : value.getUses()) {
            Instruction user = use.user();
            BasicBlock block = user.getParent();

            if (user instanceof PhiInstr phi) {
                block = phi.getIncomingBlock(use.operandIndex() / 2);
            }

            cost += blockWeights.get(block);
        }

        if (value instanceof Instruction instr) {
            cost += blockWeights.get(instr.getParent());
        }

        return cost;
    }

    private void addAffinity(Value a, Value b, long weight) {
        if (a == b || !graph.containsKey(a) || !graph.containsKey(b)) {
            return;
        }

        affinity.get(a).merge(b, weight, Long::sum);
        affinity.get(b).merge(a, weight, Long::sum);
    }

    private void buildAffinity(Function func) {
        affinity.clear();

        for (Value value : graph.keySet()) {
            affinity.put(value, new IdentityHashMap<>());
        }

        for (BasicBlock block : func.getBasicBlocks()) {
            long weight = blockWeights.get(block);

            for (Instruction instr : block.getInstructions()) {
                if (instr instanceof PhiInstr phi) {
                    for (int i = 0; i < phi.getIncomingCount(); i++) {
                        BasicBlock pred = phi.getIncomingBlock(i);
                        long edgeWeight = blockWeights.get(pred);

                        addAffinity(phi, phi.getIncomingValue(i), edgeWeight);
                    }
                }
                else if (instr instanceof CastInstr cast) {
                    addAffinity(cast, cast.getOperand(), weight);
                }
            }
        }
    }

    private long registerPreference(Value value, MipsReg reg, Map<Value, MipsReg> allocation) {
        long score = 0;

        for (var entry : affinity.get(value).entrySet()) {
            if (allocation.get(entry.getKey()) == reg) {
                score += entry.getValue();
            }
        }

        return score;
    }
}
