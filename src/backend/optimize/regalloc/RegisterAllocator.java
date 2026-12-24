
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
import java.util.function.IntConsumer;

import static backend.mips.operand.MipsReg.*;

/**
 * 寄存器分配，图着色
 */
public class RegisterAllocator {

    public static final List<MipsReg> CALLEE_SAVED = List.of(S0, S1, S2, S3, S4, S5, S6, S7);
    public static final List<MipsReg> CALLER_SAVED = List.of(T4, T5, T6, T7, T8);
    private final Map<Value, Integer> candidateIndices = new IdentityHashMap<>();
    private List<Value> candidates;
    private Neighbors[] graph;
    private final Set<Value> liveAcrossCall = new LinkedHashSet<>();
    private final Map<BasicBlock, Long> blockWeights = new IdentityHashMap<>();
    private final Map<Value, Map<Value, Long>> affinity = new IdentityHashMap<>();

    public Map<Value, MipsReg> allocate(Function function) {
        candidateIndices.clear();
        liveAcrossCall.clear();

        LivenessAnalysis analysis = new LivenessAnalysis(function);

        candidates = new ArrayList<>(analysis.getCandidates());
        graph = new Neighbors[candidates.size()];
        for (int i = 0; i < candidates.size(); i++) {
            candidateIndices.put(candidates.get(i), i);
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
                    addLiveEdges(instr, live);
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
                    addLiveEdges(phi, live);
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

    private void addLiveEdges(Value defined, Set<Value> live) {
        int index = candidateIndices.get(defined);
        for (Value value : live) {
            addEdge(index, candidateIndices.get(value));
        }
    }

    private void addEdge(Value a, Value b) {
        addEdge(candidateIndices.get(a), candidateIndices.get(b));
    }

    private void addEdge(int a, int b) {
        if (a == b) {
            return;
        }

        if (graph[a] == null) {
            graph[a] = new Neighbors();
        }
        if (graph[b] == null) {
            graph[b] = new Neighbors();
        }
        graph[a].add(b, graph.length);
        graph[b].add(a, graph.length);
    }


    private Map<Value, MipsReg> colorGraph() {
        Map<Value, MipsReg> allocation = new IdentityHashMap<>();

        List<Integer> order = new ArrayList<>(candidates.size());
        long[] costs = new long[candidates.size()];
        int[] degrees = new int[candidates.size()];

        for (int i = 0; i < candidates.size(); i++) {
            order.add(i);
            costs[i] = spillCost(candidates.get(i));
            degrees[i] = graph[i] == null ? 0 : graph[i].size();
        }

        order.sort(Comparator.<Integer>comparingLong(index -> costs[index]).reversed()
                .thenComparing(Comparator.<Integer>comparingInt(index -> degrees[index]).reversed()));

        MipsReg[] colors = new MipsReg[candidates.size()];
        for (int index : order) {
            Value value = candidates.get(index);
            Set<MipsReg> occupied = EnumSet.noneOf(MipsReg.class);

            if (graph[index] != null) {
                graph[index].forEach(neighbor -> {
                    MipsReg reg = colors[neighbor];
                    if (reg != null) {
                        occupied.add(reg);
                    }
                });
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
                colors[index] = best;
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
        if (a == b || !candidateIndices.containsKey(a) || !candidateIndices.containsKey(b)) {
            return;
        }

        affinity.get(a).merge(b, weight, Long::sum);
        affinity.get(b).merge(a, weight, Long::sum);
    }

    private void buildAffinity(Function func) {
        affinity.clear();

        for (Value value : candidates) {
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

    // 稀疏行用原生整数存储。若位图比下一次扩容更省空间，则切换到位图。
    private static final class Neighbors {
        private int[] sparse = new int[4];
        private int sparseSize;
        private BitSet dense;

        private void add(int neighbor, int candidateCount) {
            if (dense != null) {
                dense.set(neighbor);
                return;
            }

            int key = neighbor + 1; // 0 表示空槽
            int slot = findSlot(sparse, key);
            if (sparse[slot] != 0) {
                return;
            }

            sparse[slot] = key;
            if (++sparseSize == sparse.length / 2) {
                int[] entries = sparse;
                long bitmapWords = (candidateCount + (long) Long.SIZE - 1) / Long.SIZE;
                if (bitmapWords <= entries.length) {
                    dense = new BitSet(candidateCount);
                    for (int entry : entries) {
                        if (entry != 0) {
                            dense.set(entry - 1);
                        }
                    }
                    sparse = null;
                } else {
                    sparse = new int[entries.length * 2];
                    for (int entry : entries) {
                        if (entry != 0) {
                            sparse[findSlot(sparse, entry)] = entry;
                        }
                    }
                }
            }
        }

        private int size() {
            return dense == null ? sparseSize : dense.cardinality();
        }

        private void forEach(IntConsumer action) {
            if (dense != null) {
                for (int i = dense.nextSetBit(0); i >= 0; i = dense.nextSetBit(i + 1)) {
                    action.accept(i);
                }
            } else {
                for (int entry : sparse) {
                    if (entry != 0) {
                        action.accept(entry - 1);
                    }
                }
            }
        }

        private static int findSlot(int[] entries, int key) {
            int mask = entries.length - 1;
            int hash = key * 0x9e3779b9;
            int slot = (hash ^ (hash >>> 16)) & mask;
            while (entries[slot] != 0 && entries[slot] != key) {
                slot = (slot + 1) & mask;
            }
            return slot;
        }
    }
}
