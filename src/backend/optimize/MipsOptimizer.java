package backend.optimize;

import backend.mips.MipsModule;
import backend.mips.instruction.*;
import backend.mips.operand.MipsAddr;
import backend.mips.operand.MipsLabelOp;
import backend.mips.operand.MipsOperand;
import backend.mips.operand.MipsReg;

import java.util.ArrayList;
import java.util.List;

import static backend.mips.instruction.MipsOpcode.*;
import static backend.mips.operand.MipsReg.*;


/**
 * MIPS peephole 优化
 */
public class MipsOptimizer {
    public void run(MipsModule module) {
        List<MipsTextItem> items = module.getTextItems();
        List<MipsTextItem> optimized = new ArrayList<>();

        for (int i = 0; i < items.size(); i++) {
            MipsTextItem item = items.get(i);

            if (!(item instanceof MipsInstruction instr)) {
                optimized.add(item); // 标签注释等保留
                continue;
            }
            // 1. 无意义 move 删掉
            if (isRedundantMove(instr)) {
                continue;
            }
            // 2. 相邻 sw lw 转发
            if (tryForward(instr, optimized)) {
                continue;
            }
            // 3. 无意义 j 转顺序执行
            if (instr.getOpcode() == J
                    && instr.getOperands().get(0) instanceof MipsLabelOp target
                    && isNextLabel(items, i + 1, target.getName())) {
                continue;
            }
            // 4. 反转跳转条件
            MipsInstruction inverted = tryInvertBr(items, i);
            if (inverted != null) {
                optimized.add(inverted);
                i++; // 跳过 j
                continue;
            }

            optimized.add(instr); // 无法优化
        }

        items.clear();
        items.addAll(optimized);
    }


    // HELPER //
    private boolean isRedundantMove(MipsInstruction instr) {
        return instr.getOpcode() == MOVE
                && instr.getOperands().get(0) == instr.getOperands().get(1);
    }


    private boolean tryForward(MipsInstruction instr, List<MipsTextItem> optimized) {
        if (instr.getOpcode() != LW || optimized.isEmpty()) {
            return false;
        }

        MipsTextItem previous = optimized.get(optimized.size() - 1);

        // 上一条必须是 sw
        if (!(previous instanceof MipsInstruction store)
                || store.getOpcode() != SW) {
            return false;
        }

        MipsReg src = (MipsReg) store.getOperands().get(0);
        MipsReg dst = (MipsReg) instr.getOperands().get(0);

        MipsAddr storeAddr = (MipsAddr) store.getOperands().get(1);

        MipsAddr loadAddr = (MipsAddr) instr.getOperands().get(1);

        // 仅处理普通栈内存
        if (storeAddr.getBase() != FP
                && storeAddr.getBase() != SP) {
            return false;
        }

        // 必须访问完全相同的地址
        if (storeAddr.getBase() != loadAddr.getBase()
                || storeAddr.getOffset() != loadAddr.getOffset()) {
            return false;
        }

        // 寄存器不同时，生成 move
        if (src != dst) {
            optimized.add(new MipsInstruction(MOVE, dst, src));
        }

        // 寄存器相同时，直接删除 lw
        return true;
    }


    private boolean isNextLabel(List<MipsTextItem> items, int start, String target) {
        for (int i = start; i < items.size(); i++) {
            MipsTextItem item = items.get(i);

            if (item instanceof MipsLabel label) {
                if (label.getName().equals(target)) {
                    return true;
                }
            }
            else if (item instanceof MipsComment) {
                // 注释
                continue;
            }
            else {
                return false;
            }
        }

        return false;
    }


    private MipsInstruction tryInvertBr(List<MipsTextItem> items, int index) {
        MipsInstruction branch = (MipsInstruction) items.get(index);

        MipsOpcode inverted = switch (branch.getOpcode()) {
            case BEQ -> BNE;
            case BNE -> BEQ;
            case BLTZ -> BGEZ;
            case BGEZ -> BLTZ;
            case BGTZ -> BLEZ;
            case BLEZ -> BGTZ;
            default -> null;
        };
        if (inverted == null) {
            return null;
        }

        if (index + 1 >= items.size()) {
            return null;
        }

        // 条件分支的下一条指令必须是 j
        if (!(items.get(index + 1) instanceof MipsInstruction jump)
                || jump.getOpcode() != J) {
            return null;
        }

        MipsLabelOp branchTarget = (MipsLabelOp) branch.getOperands().get(branch.getOperands().size() - 1);
        MipsLabelOp jumpTarget = (MipsLabelOp) jump.getOperands().get(0);

        // 判断条件分支目标是否紧跟在 j 后面
        if (!isNextLabel(items, index + 2, branchTarget.getName())) {
            return null;
        }

        MipsOperand[] operands = branch.getOperands().toArray(MipsOperand[]::new);
        operands[operands.length - 1] = jumpTarget;
        return new MipsInstruction(inverted, operands);
    }



}
