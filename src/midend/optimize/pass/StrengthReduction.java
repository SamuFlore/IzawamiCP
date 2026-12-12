package midend.optimize.pass;

import midend.ir.BasicBlock;
import midend.ir.Function;
import midend.ir.instruction.*;
import midend.ir.type.IRTypes;
import midend.ir.value.ConstInt;
import midend.ir.value.Value;
import midend.optimize.analysis.*;

import java.util.*;

/**
 * 乘法转加法，减少计算地址
 */
public class StrengthReduction {

    public boolean run(Function func) {
        CFG cfg = new CFG(func);
        DominatorTree tree = new DominatorTree(cfg);
        LoopAnalysis analysis = new LoopAnalysis(cfg, tree);
        NameAllocator names = new NameAllocator(func, "sr");

        for (LoopAnalysis.Loop loop : analysis.getLoops()) {
            if (reduceLoop(cfg, tree, loop, names)) {
                return true;
            }
        }

        return false;
    }

    private boolean reduceLoop(CFG cfg, DominatorTree tree, LoopAnalysis.Loop loop,
                               NameAllocator names) {
        BasicBlock header = loop.header();
        Set<BasicBlock> members = loop.blocks();

        List<BasicBlock> outside = new ArrayList<>();
        List<BasicBlock> inside = new ArrayList<>();

        for (BasicBlock pred : cfg.getPredecessors(header)) {
            (members.contains(pred) ? inside : outside).add(pred);
        }

        // 只处理单入口、单回边的循环
        if (outside.size() != 1 || inside.size() != 1) {
            return false;
        }

        BasicBlock preheader = outside.get(0);
        BasicBlock latch = inside.get(0);

        List<InductionVariable> variables = new ArrayList<>();

        for (Instruction instr : header.getInstructions()) {
            if (!(instr instanceof PhiInstr phi)) {
                break;
            }

            InductionVariable iv = InductionVariable.detect(phi, preheader, latch);

            if (iv != null && iv.step() != 0) {
                variables.add(iv);
            }
        }

        for (BasicBlock block : members) {
            for (Instruction instr : block.getInstructions()) {
                for (InductionVariable iv : variables) {
                    if (instr instanceof BinaryInstr binary
                            && reduceMultiply(binary, iv, preheader, header, latch, names)) {
                        return true;
                    }

                    if (instr instanceof GEPInstr gep
                            && reduceGEP(gep, iv, preheader, header, latch, loop, tree, names)) {
                        return true;
                    }
                }
            }
        }

        return false;
    }

    private boolean reduceMultiply(BinaryInstr instr, InductionVariable iv, BasicBlock preheader,
                                   BasicBlock header, BasicBlock latch, NameAllocator names) {
        if (instr.getOp() != BinaryOp.MUL || !instr.getType().equals(IRTypes.I32)) {
            return false;
        }

        int factor;

        if (instr.getOperand1() == iv.phi() && instr.getOperand2() instanceof ConstInt c) {
            factor = (int) c.getValue();
        }
        else if (instr.getOperand2() == iv.phi() && instr.getOperand1() instanceof ConstInt c) {
            factor = (int) c.getValue();
        }
        else {
            return false;
        }

        // 0、±1、二次幂已经可以由后端低成本实现
        long magnitude = Math.abs((long) factor);

        if (magnitude == 0 || (magnitude & (magnitude - 1)) == 0) {
            return false;
        }

        BinaryInstr initial = new BinaryInstr(
                BinaryOp.MUL, iv.initial(), new ConstInt(IRTypes.I32, factor), names.next());

        PhiInstr phi = new PhiInstr(IRTypes.I32, names.next());

        BinaryInstr next = new BinaryInstr(
                BinaryOp.ADD, phi, new ConstInt(IRTypes.I32, iv.step() * factor), names.next());

        preheader.insertInstr(preheader.getInstructions().size() - 1, initial);
        header.insertInstr(0, phi);
        latch.insertInstr(latch.getInstructions().size() - 1, next);

        phi.addIncoming(initial, preheader);
        phi.addIncoming(next, latch);

        instr.replaceAllUsesWith(phi);
        instr.eraseFromParent();

        return true;
    }

    private boolean reduceGEP(GEPInstr gep, InductionVariable iv, BasicBlock preheader,
                              BasicBlock header, BasicBlock latch, LoopAnalysis.Loop loop,
                              DominatorTree tree, NameAllocator names) {
        List<Value> indices = gep.getIndices();

        if (indices.isEmpty() || indices.get(indices.size() - 1) != iv.phi()) {
            return false;
        }

        // 除最后一个归纳变量下标之外，其他下标必须为常量
        for (int i = 0; i < indices.size() - 1; i++) {
            if (!(indices.get(i) instanceof ConstInt)) {
                return false;
            }
        }

        Value base = gep.getPointer();

        if (base instanceof Instruction def) {
            if (loop.blocks().contains(def.getParent())
                    || !tree.dominates(def.getParent(), preheader)) {
                return false;
            }
        }

        List<Value> initialIndices = new ArrayList<>(indices);
        initialIndices.set(initialIndices.size() - 1, iv.initial());

        GEPInstr initial = new GEPInstr(base, initialIndices, names.next());

        PhiInstr phi = new PhiInstr(gep.getType(), names.next());

        GEPInstr next = new GEPInstr(
                phi, List.of(new ConstInt(IRTypes.I32, iv.step())), names.next());

        preheader.insertInstr(preheader.getInstructions().size() - 1, initial);
        header.insertInstr(0, phi);
        latch.insertInstr(latch.getInstructions().size() - 1, next);

        phi.addIncoming(initial, preheader);
        phi.addIncoming(next, latch);

        gep.replaceAllUsesWith(phi);
        gep.eraseFromParent();

        return true;
    }
}
