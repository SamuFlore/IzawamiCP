
package midend.optimize.pass;

import midend.ir.BasicBlock;
import midend.ir.Function;
import midend.ir.instruction.*;
import midend.ir.type.IntegerType;
import midend.ir.value.ConstInt;
import midend.ir.value.Value;
import midend.ir.value.Use;
import midend.optimize.analysis.CFG;
import midend.optimize.analysis.DominatorTree;

import java.util.*;

public class Mem2Reg {

    private record RenameTask(BasicBlock block, Value incoming) {}

    private CFG cfg;
    private DominatorTree tree;

    public void run(Function function) {
        cfg = new CFG(function);
        tree = new DominatorTree(cfg);

        List<AllocaInstr> allocas = new ArrayList<>();

        // 收集入口块中可以提升的 Alloca
        for (Instruction instr : cfg.getEntry().getInstructions()) {
            if (instr instanceof AllocaInstr alloca
                    && isPromotable(alloca)) {
                allocas.add(alloca);
            }
        }

        for (AllocaInstr alloca : allocas) {
            promote(alloca);
        }
    }

    // HELPER //
    private boolean isPromotable(AllocaInstr alloca) {
        if (!(alloca.getAllocaType() instanceof IntegerType)) {
            return false;
        }

        for (Use use : alloca.getUses()) {
            Instruction user = use.user();

            if (user instanceof LoadInstr load && load.getPointer() == alloca) {
                continue;
            }

            if (user instanceof StoreInstr store
                    && store.getPointer() == alloca
                    && store.getValue().getType().equals(alloca.getAllocaType())) {
                continue;
            }

            return false;
        }

        return true;
    }


    private void promote(AllocaInstr alloca) {
        // 收集变量的定义位置
        Set<BasicBlock> defBlocks = new LinkedHashSet<>();

        for (Use use : alloca.getUses()) {
            if (use.user() instanceof StoreInstr store) {
                defBlocks.add(store.getParent());
            }
        }

        // 分析变量在哪些基本块入口处是活跃的
        Set<BasicBlock> liveIn = computeLiveIn(alloca, defBlocks);

        // 插入 Phi
        Map<BasicBlock, PhiInstr> phis = insertPhis(alloca, defBlocks, liveIn);

        // 初始变量版本
        Value initial = new ConstInt((IntegerType) alloca.getAllocaType(), 0);

        // 沿支配树进行重命名
        rename(alloca, cfg.getEntry(), initial, phis);

        // 删除原来的内存空间
        alloca.eraseFromParent();
    }


    private Set<BasicBlock> computeLiveIn(AllocaInstr alloca, Set<BasicBlock> defBlocks) {
        Set<BasicBlock> liveIn = new LinkedHashSet<>();
        Deque<BasicBlock> queue = new ArrayDeque<>();

        // 找到在本块第一次 Store 前就需要读取变量的块
        for (BasicBlock block : cfg.getFunction().getBasicBlocks()) {

            for (Instruction instr : block.getInstructions()) {

                if (instr instanceof StoreInstr store && store.getPointer() == alloca) {
                    break;
                }

                if (instr instanceof LoadInstr load && load.getPointer() == alloca) {
                    liveIn.add(block);
                    queue.addLast(block);
                    break;
                }
            }
        }

        // 沿 CFG 向前驱反向传播
        while (!queue.isEmpty()) {
            BasicBlock block = queue.removeFirst();

            for (BasicBlock pred : cfg.getPredecessors(block)) {
                if (!defBlocks.contains(pred) && liveIn.add(pred)) {
                    queue.addLast(pred);
                }
            }
        }

        return liveIn;
    }


    private Map<BasicBlock, PhiInstr> insertPhis(AllocaInstr alloca, Set<BasicBlock> defBlocks, Set<BasicBlock> liveIn) {
        Map<BasicBlock, PhiInstr> phis = new LinkedHashMap<>();

        Deque<BasicBlock> queue = new ArrayDeque<>(defBlocks);

        while (!queue.isEmpty()) {
            BasicBlock block = queue.removeFirst();

            for (BasicBlock frontier : tree.getFrontier(block)) {
                // 已经插入，或者变量在此处不活跃
                if (phis.containsKey(frontier) || !liveIn.contains(frontier)) {
                    continue;
                }

                PhiInstr phi = new PhiInstr(alloca.getAllocaType(),
                        "phi." + alloca.getName() + "." + frontier.getName()
                );

                // Phi 必须放在基本块开头
                frontier.insertInstr(0, phi);

                phis.put(frontier, phi);

                // 新插入的 Phi 也属于变量定义
                if (!defBlocks.contains(frontier)) {
                    queue.addLast(frontier);
                }
            }
        }

        return phis;
    }


    private void rename(AllocaInstr alloca, BasicBlock root, Value initial, Map<BasicBlock, PhiInstr> phis) {
        Deque<RenameTask> pending = new ArrayDeque<>();
        pending.push(new RenameTask(root, initial));
        while (!pending.isEmpty()) {
            RenameTask task = pending.pop();
            BasicBlock block = task.block();
            Value outgoing = renameBlock(alloca, block, task.incoming(), phis);
            List<BasicBlock> children = new ArrayList<>(tree.getChildren(block));
            for (int i = children.size() - 1; i >= 0; i--) {
                pending.push(new RenameTask(children.get(i), outgoing));
            }
        }
    }

    private Value renameBlock(AllocaInstr alloca, BasicBlock block, Value current, Map<BasicBlock, PhiInstr> phis) {
        // Phi 是进入当前基本块后的新版本
        if (phis.containsKey(block)) {
            current = phis.get(block);
        }

        // 使用快照，因为遍历过程中需要删除指令
        for (Instruction instr : new ArrayList<>(block.getInstructions())) {

            if (instr instanceof LoadInstr load && load.getPointer() == alloca) {
                load.replaceAllUsesWith(current);
                load.eraseFromParent();
            }
            else if (instr instanceof StoreInstr store && store.getPointer() == alloca) {
                current = store.getValue();
                store.eraseFromParent();
            }
        }

        // 为后继基本块的 Phi 填写 incoming value
        for (BasicBlock successor : cfg.getSuccessors(block)) {
            if (phis.containsKey(successor)) {
                phis.get(successor).addIncoming(current, block);
            }
        }

        return current;
    }




}
