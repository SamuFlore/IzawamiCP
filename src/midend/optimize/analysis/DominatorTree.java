
package midend.optimize.analysis;

import midend.ir.BasicBlock;

import java.util.*;

/**
 * 支配关系、支配树与支配边界
 */
public class DominatorTree {
    private final CFG cfg;

    // Dom 集合
    private final Map<BasicBlock, Set<BasicBlock>> dominators = new LinkedHashMap<>();

    // 直接支配者
    private final Map<BasicBlock, BasicBlock> idoms = new LinkedHashMap<>();

    // 支配树中的子节点
    private final Map<BasicBlock, Set<BasicBlock>> children = new LinkedHashMap<>();

    // 支配边界
    private final Map<BasicBlock, Set<BasicBlock>> frontiers = new LinkedHashMap<>();

    public DominatorTree(CFG cfg) {
        this.cfg = cfg;

        computeDominators();
        computeIDoms();
        buildTree();
        computeFrontiers();
    }

    public Set<BasicBlock> getDominators(BasicBlock block) {
        return dominators.get(block);
    }

    public BasicBlock getIDom(BasicBlock block) {
        return idoms.get(block);
    }

    public Set<BasicBlock> getChildren(BasicBlock block) {
        return children.get(block);
    }

    public Set<BasicBlock> getFrontier(BasicBlock block) {
        return frontiers.get(block);
    }

    public boolean dominates(BasicBlock a, BasicBlock b) {
        return dominators.get(b).contains(a);
    }

    public BasicBlock getEntry() {
        return cfg.getEntry();
    }

    // HELPER //

    private void computeDominators() {
        List<BasicBlock> blocks = cfg.getFunction().getBasicBlocks();

        BasicBlock entry = cfg.getEntry();

        // 初始化
        for (BasicBlock block : blocks) {
            Set<BasicBlock> dom = new LinkedHashSet<>();

            if (block == entry) {
                dom.add(entry);
            }
            else {
                dom.addAll(blocks);
            }

            dominators.put(block, dom);
        }
        // 迭代至不动点
        boolean changed;

        do {
            changed = false;

            for (BasicBlock block : blocks) {
                if (block == entry) {
                    continue;
                }

                Set<BasicBlock> newDom = new LinkedHashSet<>(blocks);

                // 对所有前驱的 Dom 集合取交集
                for (BasicBlock pred : cfg.getPredecessors(block)) {
                    newDom.retainAll(dominators.get(pred));
                }

                // 每个基本块都支配自身
                newDom.add(block);

                if (!newDom.equals(dominators.get(block))) {
                    dominators.put(block, newDom);
                    changed = true;
                }
            }
        } while (changed);
    }

    /**
     * 计算直接支配者
     */
    private void computeIDoms() {
        for (BasicBlock block : cfg.getFunction().getBasicBlocks()) {

            BasicBlock idom = null;
            int maxDepth = 0;

            for (BasicBlock dom : dominators.get(block)) {
                // 仅考虑严格支配者
                if (dom == block) {
                    continue;
                }

                int depth = dominators.get(dom).size();

                if (depth > maxDepth) {
                    maxDepth = depth;
                    idom = dom;
                }
            }

            idoms.put(block, idom);
        }
    }


    private void buildTree() {
        List<BasicBlock> blocks = cfg.getFunction().getBasicBlocks();

        for (BasicBlock block : blocks) {
            children.put(block, new LinkedHashSet<>());
        }

        for (BasicBlock block : blocks) {
            if (block != cfg.getEntry()) {
                children.get(idoms.get(block)).add(block);
            }
        }
    }


    private void computeFrontiers() {
        List<BasicBlock> blocks = cfg.getFunction().getBasicBlocks();

        for (BasicBlock block : blocks) {
            frontiers.put(block, new LinkedHashSet<>());
        }

        for (BasicBlock block : blocks) {
            Set<BasicBlock> preds = cfg.getPredecessors(block);

            if (preds.size() < 2) {
                continue;
            }

            for (BasicBlock pred : preds) {
                BasicBlock runner = pred;

                while (runner != idoms.get(block)) {
                    frontiers.get(runner).add(block);
                    runner = idoms.get(runner);
                }
            }
        }
    }




}
