
package backend.optimize.regalloc;

import backend.mips.operand.MipsReg;
import midend.ir.BasicBlock;
import midend.ir.Function;
import midend.ir.instruction.*;
import midend.ir.value.Value;

import java.util.*;

import static backend.mips.operand.MipsReg.*;

/**
 * 寄存器分配，图着色
 */
public class RegisterAllocator {

    public static final List<MipsReg> CALLEE_SAVED = List.of(S0, S1, S2, S3, S4, S5, S6, S7);

    public static final List<MipsReg> CALLER_SAVED = List.of(T4, T5, T6, T7);

    private final Map<Value, Set<Value>> graph = new LinkedHashMap<>();

    private final Set<Value> liveAcrossCall = new LinkedHashSet<>();

    public Map<Value, MipsReg> allocate(Function function) {
        graph.clear();
        liveAcrossCall.clear();

        LivenessAnalysis analysis = new LivenessAnalysis(function);

        for (Value value : analysis.getCandidates()) {
            graph.put(value, new LinkedHashSet<>());
        }

        buildGraph(function, analysis);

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
                if (instr instanceof CallInstr) {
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

        // 优先分配使用次数多的 Value
        // 使用次数相同时优先处理干涉程度高的 Value
        order.sort(
                Comparator.<Value>comparingInt(value -> value.getUses().size())
                        .reversed()
                        .thenComparing(Comparator.<Value>comparingInt(value -> graph.get(value).size())
                                        .reversed()
                        )
        );

        for (Value value : order) {
            Set<MipsReg> occupied = EnumSet.noneOf(MipsReg.class);

            for (Value neighbor : graph.get(value)) {
                MipsReg reg = allocation.get(neighbor);

                if (reg != null) {
                    occupied.add(reg);
                }
            }

            List<MipsReg> choices = new ArrayList<>();

            // 不跨调用存活的 Value 优先使用 T 寄存器
            if (!liveAcrossCall.contains(value)) {
                choices.addAll(CALLER_SAVED);
            }

            choices.addAll(CALLEE_SAVED);

            for (MipsReg reg : choices) {
                if (!occupied.contains(reg)) {
                    allocation.put(value, reg);
                    break;
                }
            }

            // 未分配到寄存器的 Value 自动使用栈槽
        }

        return allocation;
    }
}
