
package backend.optimize.regalloc;

import midend.ir.BasicBlock;
import midend.ir.Function;
import midend.ir.instruction.*;
import midend.ir.type.IRTypes;
import midend.ir.value.Arg;
import midend.ir.value.Value;
import midend.optimize.analysis.CFG;

import java.util.*;

/**
 * 活跃变量分析
 */
public class LivenessAnalysis {

    private final CFG cfg;

    private final Set<Value> candidates = new LinkedHashSet<>();

    private final Map<BasicBlock, Set<Value>> uses = new LinkedHashMap<>();

    private final Map<BasicBlock, Set<Value>> defs = new LinkedHashMap<>();

    private final Map<BasicBlock, Set<Value>> liveIn = new LinkedHashMap<>();

    private final Map<BasicBlock, Set<Value>> liveOut = new LinkedHashMap<>();

    public LivenessAnalysis(Function function) {
        cfg = new CFG(function);

        collectCandidates();
        computeUseDef();
        computeLiveness();
    }

    /**
     * 收集可以分配物理寄存器的 Value
     */
    private void collectCandidates() {
        Function function = cfg.getFunction();

        for (Arg arg : function.getArgs()) {
            if (arg.hasUses()) {
                candidates.add(arg);
            }
        }

        for (BasicBlock block : function.getBasicBlocks()) {
            for (Instruction instr : block.getInstructions()) {
                if (!(instr instanceof AllocaInstr)
                        && !instr.getType().equals(IRTypes.VOID)
                        && instr.hasUses()) {
                    candidates.add(instr);
                }
            }
        }
    }

    /**
     * 计算每个基本块的 USE 和 DEF
     */
    private void computeUseDef() {
        for (BasicBlock block : cfg.getFunction().getBasicBlocks()) {

            Set<Value> use = new LinkedHashSet<>();
            Set<Value> def = new LinkedHashSet<>();

            for (Instruction instr : block.getInstructions()) {

                // Phi 的 incoming value 不属于本块的 USE
                if (!(instr instanceof PhiInstr)) {
                    for (Value operand : instr.getOperands()) {
                        if (candidates.contains(operand)
                                && !def.contains(operand)) {
                            use.add(operand);
                        }
                    }
                }

                if (candidates.contains(instr)) {
                    def.add(instr);
                }
            }

            uses.put(block, use);
            defs.put(block, def);

            liveIn.put(block, new LinkedHashSet<>());
            liveOut.put(block, new LinkedHashSet<>());
        }
    }

    private void computeLiveness() {
        List<BasicBlock> blocks = cfg.getFunction().getBasicBlocks();

        boolean changed;

        do {
            changed = false;

            // 逆序扫描，加快反向数据流分析收敛
            for (int i = blocks.size() - 1; i >= 0; i--) {
                BasicBlock block = blocks.get(i);

                Set<Value> out = new LinkedHashSet<>();

                for (BasicBlock succ : cfg.getSuccessors(block)) {

                    out.addAll(liveIn.get(succ));

                    // Phi 的边使用
                    for (Instruction instr : succ.getInstructions()) {

                        if (!(instr instanceof PhiInstr phi)) {
                            break;
                        }

                        Value incoming = phi.getIncomingValue(block);

                        if (candidates.contains(incoming)) {
                            out.add(incoming);
                        }
                    }
                }

                Set<Value> in = new LinkedHashSet<>(out);

                in.removeAll(defs.get(block));
                in.addAll(uses.get(block));

                if (!out.equals(liveOut.get(block))) {
                    liveOut.put(block, out);
                    changed = true;
                }

                if (!in.equals(liveIn.get(block))) {
                    liveIn.put(block, in);
                    changed = true;
                }
            }
        } while (changed);
    }

    public Set<Value> getCandidates() {
        return candidates;
    }

    public Set<Value> getLiveIn(BasicBlock block) {
        return liveIn.get(block);
    }

    public Set<Value> getLiveOut(BasicBlock block) {
        return liveOut.get(block);
    }
}
