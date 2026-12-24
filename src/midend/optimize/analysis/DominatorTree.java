package midend.optimize.analysis;

import midend.ir.BasicBlock;

import java.util.*;

/**
 * 支配关系、支配树与支配边界。直接支配者通过逆后序迭代求解。
 */
public class DominatorTree {
    private record Walk(BasicBlock block, Iterator<BasicBlock> successors) {}

    private final CFG cfg;
    private final Map<BasicBlock, BasicBlock> idoms = new IdentityHashMap<>();
    private final Map<BasicBlock, Set<BasicBlock>> children = new IdentityHashMap<>();
    private final Map<BasicBlock, Integer> entryOrder = new IdentityHashMap<>();
    private final Map<BasicBlock, Integer> exitOrder = new IdentityHashMap<>();
    private Map<BasicBlock, Set<BasicBlock>> frontiers;

    public DominatorTree(CFG cfg) {
        this.cfg = cfg;
        computeIDoms();
        buildTree();
        numberSubtrees();
    }

    public Set<BasicBlock> getDominators(BasicBlock block) {
        Set<BasicBlock> dominators = new LinkedHashSet<>();
        if (entryOrder.containsKey(block)) {
            for (BasicBlock current = block; current != null; current = idoms.get(current)) {
                dominators.add(current);
            }
        }
        return dominators;
    }

    public BasicBlock getIDom(BasicBlock block) {
        return idoms.get(block);
    }

    public Set<BasicBlock> getChildren(BasicBlock block) {
        return children.getOrDefault(block, Set.of());
    }

    public Set<BasicBlock> getFrontier(BasicBlock block) {
        if (frontiers == null) {
            computeFrontiers();
        }
        return frontiers.getOrDefault(block, Set.of());
    }

    public boolean dominates(BasicBlock a, BasicBlock b) {
        Integer startA = entryOrder.get(a);
        Integer startB = entryOrder.get(b);
        return startA != null && startB != null
                && startA <= startB && startB < exitOrder.get(a);
    }

    public BasicBlock getEntry() {
        return cfg.getEntry();
    }

    private List<BasicBlock> reversePostorder() {
        List<BasicBlock> order = new ArrayList<>();
        Set<BasicBlock> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        Deque<Walk> stack = new ArrayDeque<>();
        BasicBlock entry = cfg.getEntry();

        seen.add(entry);
        stack.push(new Walk(entry, cfg.getSuccessors(entry).iterator()));
        while (!stack.isEmpty()) {
            Walk current = stack.peek();
            if (current.successors().hasNext()) {
                BasicBlock successor = current.successors().next();
                if (seen.add(successor)) {
                    stack.push(new Walk(successor, cfg.getSuccessors(successor).iterator()));
                }
            }
            else {
                order.add(stack.pop().block());
            }
        }
        Collections.reverse(order);
        return order;
    }

    private void computeIDoms() {
        List<BasicBlock> order = reversePostorder();
        Map<BasicBlock, Integer> ranks = new IdentityHashMap<>();
        for (int i = 0; i < order.size(); i++) {
            ranks.put(order.get(i), i);
        }

        BasicBlock entry = order.get(0);
        idoms.put(entry, entry);
        boolean changed;
        do {
            changed = false;
            for (int i = 1; i < order.size(); i++) {
                BasicBlock block = order.get(i);
                BasicBlock candidate = null;
                for (BasicBlock pred : cfg.getPredecessors(block)) {
                    if (idoms.containsKey(pred)) {
                        candidate = candidate == null ? pred : intersect(candidate, pred, ranks);
                    }
                }
                if (idoms.get(block) != candidate) {
                    idoms.put(block, candidate);
                    changed = true;
                }
            }
        } while (changed);
        idoms.remove(entry);
    }

    private BasicBlock intersect(BasicBlock a, BasicBlock b, Map<BasicBlock, Integer> ranks) {
        while (a != b) {
            if (ranks.get(a) > ranks.get(b)) {
                a = idoms.get(a);
            }
            else {
                b = idoms.get(b);
            }
        }
        return a;
    }

    private void buildTree() {
        for (BasicBlock block : cfg.getFunction().getBasicBlocks()) {
            BasicBlock parent = idoms.get(block);
            if (parent != null) {
                children.computeIfAbsent(parent, ignored -> new LinkedHashSet<>()).add(block);
            }
        }
    }

    private void numberSubtrees() {
        Deque<Walk> stack = new ArrayDeque<>();
        BasicBlock entry = cfg.getEntry();
        int next = 0;
        entryOrder.put(entry, next++);
        stack.push(new Walk(entry, getChildren(entry).iterator()));

        while (!stack.isEmpty()) {
            Walk current = stack.peek();
            if (current.successors().hasNext()) {
                BasicBlock child = current.successors().next();
                entryOrder.put(child, next++);
                stack.push(new Walk(child, getChildren(child).iterator()));
            }
            else {
                exitOrder.put(stack.pop().block(), next);
            }
        }
    }

    private void computeFrontiers() {
        frontiers = new IdentityHashMap<>();
        for (BasicBlock block : cfg.getFunction().getBasicBlocks()) {
            if (!entryOrder.containsKey(block) || cfg.getPredecessors(block).size() < 2) {
                continue;
            }
            BasicBlock parent = idoms.get(block);
            for (BasicBlock pred : cfg.getPredecessors(block)) {
                if (entryOrder.containsKey(pred)) {
                    for (BasicBlock runner = pred; runner != parent && runner != null;
                         runner = idoms.get(runner)) {
                        // 同一汇合点若已沿这条支配树路径传播，无须遍历第二次。
                        if (!frontiers.computeIfAbsent(runner, ignored -> new LinkedHashSet<>()).add(block)) {
                            break;
                        }
                    }
                }
            }
        }
    }
}
