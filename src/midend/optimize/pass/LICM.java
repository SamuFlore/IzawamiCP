
package midend.optimize.pass;

import midend.ir.BasicBlock;
import midend.ir.Function;
import midend.ir.instruction.*;
import midend.ir.value.Value;
import midend.optimize.analysis.*;

import java.util.*;

public class LICM {
    private final AliasAnalysis alias = new AliasAnalysis();

    public boolean run(Function func, FunctionEffects effects) {
        CFG cfg = new CFG(func);
        DominatorTree tree = new DominatorTree(cfg);
        LoopAnalysis analysis = new LoopAnalysis(cfg, tree);

        for (LoopAnalysis.Loop loop : analysis.getLoops()) {
            if (hoistLoop(cfg, tree, loop, effects)) {
                return true;
            }
        }

        return false;
    }

    private boolean hoistLoop(CFG cfg, DominatorTree tree, LoopAnalysis.Loop loop,
                              FunctionEffects effects) {
        BasicBlock header = loop.header();
        Set<BasicBlock> members = loop.blocks();

        List<BasicBlock> outsidePreds = new ArrayList<>();

        for (BasicBlock pred : cfg.getPredecessors(header)) {
            if (!members.contains(pred)) {
                outsidePreds.add(pred);
            }
        }

        // 本轮只处理具有唯一外部前驱的自然循环
        if (outsidePreds.size() != 1) {
            return false;
        }

        BasicBlock pred = outsidePreds.get(0);
        Set<Instruction> invariants = new LinkedHashSet<>();

        boolean changed;
        do {
            changed = false;

            for (BasicBlock block : cfg.getFunction().getBasicBlocks()) {
                if (!members.contains(block)) {
                    continue;
                }

                for (Instruction instr : block.getInstructions()) {
                    if (!invariants.contains(instr) && isMovable(instr, effects, members)
                            && hasInvariantOperands(instr, members, invariants, pred, tree)) {
                        invariants.add(instr);
                        changed = true;
                    }
                }
            }
        } while (changed);

        if (invariants.isEmpty()) {
            return false;
        }

        BasicBlock preheader = pred;

        // 外部前驱还有其他后继时，拆分进入循环的边
        if (cfg.getSuccessors(pred).size() != 1) {
            preheader = createPreheader(cfg.getFunction(), pred, header);
        }

        // LinkedHashSet 保证按照依赖关系发现指令的顺序进行迁移
        for (Instruction instr : invariants) {
            instr.getParent().moveInstrBeforeTerminator(instr, preheader);
        }

        return true;
    }

    private boolean isMovable(Instruction instr, FunctionEffects effects, Set<BasicBlock> members) {
        if (instr instanceof BinaryInstr binary) {
            return FunctionEffects.isSafeBinary(binary);
        }

        if (instr instanceof CallInstr call) {
            return effects.isSpeculatable(call.getCallee());
        }

        if (instr instanceof LoadInstr load) {
            return canHoistLoad(load, effects, members);
        }

        return instr instanceof ICmpInstr || instr instanceof CastInstr || instr instanceof GEPInstr;
    }

    private boolean canHoistLoad(LoadInstr load, FunctionEffects effects, Set<BasicBlock> members) {
        Value pointer = load.getPointer();

        // 即使循环执行零次，也必须保证提前读取的地址有效
        if (!alias.isDereferenceable(pointer)) {
            return false;
        }

        for (BasicBlock block : members) {
            for (Instruction instr : block.getInstructions()) {
                if (alias.mayWrite(instr, pointer, effects)) {
                    return false;
                }
            }
        }

        return true;
    }

    private boolean hasInvariantOperands(Instruction instr, Set<BasicBlock> members,
                                         Set<Instruction> invariants, BasicBlock pred,
                                         DominatorTree tree) {
        for (Value operand : instr.getOperands()) {
            if (!(operand instanceof Instruction def)) {
                continue;
            }

            if (members.contains(def.getParent())) {
                if (!invariants.contains(def)) {
                    return false;
                }
            }
            else if (!tree.dominates(def.getParent(), pred)) {
                return false;
            }
        }

        return true;
    }

    /**
     * 将 pred -> header 拆分为 pred -> preheader -> header
     */
    private BasicBlock createPreheader(Function func, BasicBlock pred, BasicBlock header) {
        NameAllocator names = new NameAllocator(func, "licm.pre");
        BasicBlock preheader = new BasicBlock(names.next());

        int position = func.getBasicBlocks().indexOf(header);
        func.getBasicBlocks().add(position, preheader);

        BranchInstr branch = (BranchInstr) pred.getTerminator();

        for (int i = 0; i < branch.getOperands().size(); i++) {
            if (branch.getOperands().get(i) == header) {
                branch.setOperand(i, preheader);
            }
        }

        preheader.addInstr(new BranchInstr(header));

        // Header 中来自 pred 的 Phi incoming 改为来自 preheader
        for (Instruction instr : header.getInstructions()) {
            if (!(instr instanceof PhiInstr phi)) {
                break;
            }

            for (int i = 0; i < phi.getIncomingCount(); i++) {
                if (phi.getIncomingBlock(i) == pred) {
                    phi.setOperand(2 * i + 1, preheader);
                }
            }
        }

        return preheader;
    }
}
