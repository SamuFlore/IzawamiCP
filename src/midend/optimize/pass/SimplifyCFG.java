package midend.optimize.pass;

import config.CPConfig;
import midend.ir.BasicBlock;
import midend.ir.Function;
import midend.ir.instruction.*;
import midend.ir.value.ConstInt;
import midend.ir.value.Value;
import midend.optimize.analysis.CFG;

import java.util.*;

/**
 * 消除常量条件跳转，删除不可达/空基本块，合并基本块
 */

public class SimplifyCFG {

    public boolean run(Function function) {
        boolean modified = false;

        while (true) {
            boolean changed = simplifyBranches(function);

            changed |= new RemoveUnreachableBlocks().run(function);

            CFG cfg = new CFG(function);

            // 每次修改 CFG 后重新构建分析结果
            if (tryMergeBlock(cfg)) {
                modified = true;
                continue;
            }

            if (tryRemoveEmptyBlock(cfg)) {
                modified = true;
                continue;
            }

            modified |= changed;

            if (!changed) {
                return modified;
            }
        }
    }

    /**
     * 消除常量条件跳转及两个目标相同的条件跳转
     */
    private boolean simplifyBranches(Function function) {
        boolean changed = false;

        for (BasicBlock block : function.getBasicBlocks()) {
            if (!(block.getTerminator() instanceof BranchInstr br)
                    || !br.isConditional()) {
                continue;
            }

            BasicBlock target;

            if (br.getTrueBlock() == br.getFalseBlock()) {
                target = br.getTrueBlock();
            }
            else if (br.getCond() instanceof ConstInt constant) {
                target = (constant.getValue() & 1) != 0
                        ? br.getTrueBlock()
                        : br.getFalseBlock();
            }
            else {
                continue;
            }

            br.eraseFromParent();
            block.addInstr(new BranchInstr(target));

            changed = true;
        }

        return changed;
    }

    /**
     * 合并 A -> B，其中 A 只有 B 一个后继，且 B 只有 A 一个前驱
     */
    private boolean tryMergeBlock(CFG cfg) {
        Function function = cfg.getFunction();

        for (BasicBlock block : function.getBasicBlocks()) {
            if (!(block.getTerminator() instanceof BranchInstr br)
                    || br.isConditional()) {
                continue;
            }

            BasicBlock target = br.getTarget();

            if (target == block
                    || target == cfg.getEntry()
                    || cfg.getPredecessors(target).size() != 1) {
                continue;
            }

            // 单前驱 Phi 交给 ConstantFold 消除，
            // 下一轮迭代再尝试合并
            if (target.getInstructions().get(0) instanceof PhiInstr) {
                continue;
            }

            // 删除 A 原来的跳转指令
            br.eraseFromParent();

            // 将 B 的所有指令移动到 A
            List<Instruction> moving =
                    new ArrayList<>(target.getInstructions());

            target.clearInstructions();

            for (Instruction instr : moving) {
                block.addInstr(instr);
            }

            // 更新原来引用 B 的后继 Phi 等
            target.replaceAllUsesWith(block);

            function.getBasicBlocks().remove(target);

            return true;
        }

        return false;
    }

    /**
     * 消除仅包含一条无条件跳转的基本块
     */
    private boolean tryRemoveEmptyBlock(CFG cfg) {
        Function function = cfg.getFunction();

        for (BasicBlock block : function.getBasicBlocks()) {
            if (block == cfg.getEntry()
                    || block.getInstructions().size() != 1
                    || !(block.getTerminator() instanceof BranchInstr br)
                    || br.isConditional()) {
                continue;
            }

            BasicBlock target = br.getTarget();

            if (target == block) {
                continue;
            }

            Set<BasicBlock> preds = cfg.getPredecessors(block);

            List<PhiInstr> phis = new ArrayList<>();

            for (Instruction instr : target.getInstructions()) {
                if (!(instr instanceof PhiInstr phi)) {
                    break;
                }
                phis.add(phi);
            }

            Set<BasicBlock> targetPreds = cfg.getPredecessors(target);

            if (!phis.isEmpty() && !Collections.disjoint(preds, targetPreds)) {
                if (!CPConfig.ENABLE_SAME_PHI_CFG) {
                    continue;
                }

                boolean sameInputs = true;

                for (PhiInstr phi : phis) {
                    Value incoming = phi.getIncomingValue(block);

                    for (BasicBlock pred : preds) {
                        if (targetPreds.contains(pred)
                                && !samePhiValue(incoming, phi.getIncomingValue(pred))) {
                            sameInputs = false;
                            break;
                        }
                    }

                    if (!sameInputs) {
                        break;
                    }
                }

                if (!sameInputs) {
                    continue;
                }
            }

            // 原来来自 block 的 incoming，
            // 改为来自 block 的各个前驱；已有相同值的 incoming 保留原项。
            for (PhiInstr phi : phis) {
                Value incoming = phi.getIncomingValue(block);
                phi.removeIncoming(block);

                for (BasicBlock pred : preds) {
                    if (!targetPreds.contains(pred)) {
                        phi.addIncoming(incoming, pred);
                    }
                }
            }

            // 将所有跳向 block 的分支改为跳向 target
            block.replaceAllUsesWith(target);

            block.clearInstructions();
            function.getBasicBlocks().remove(block);

            return true;
        }

        return false;
    }

    /** Phi incoming 只按 SSA 身份或同类型、同表示的整数常量相等处理。 */
    private boolean samePhiValue(Value left, Value right) {
        if (left == right) {
            return true;
        }

        return left instanceof ConstInt && right instanceof ConstInt && left.equals(right);
    }
}
