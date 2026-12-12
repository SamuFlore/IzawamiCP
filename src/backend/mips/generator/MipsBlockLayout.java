package backend.mips.generator;

import midend.ir.BasicBlock;
import midend.ir.Function;
import midend.ir.instruction.BranchInstr;
import midend.optimize.analysis.CFG;
import midend.optimize.analysis.DominatorTree;
import midend.optimize.analysis.LoopAnalysis;

import java.util.*;

/**
 * 优化无用的跳转
 */

/** 按循环深度选择顺序执行的边，保留 IR 的 CFG 和块顺序。 */
final class MipsBlockLayout {
    private record Edge(BasicBlock from, BasicBlock to, int depth, int priority,
                        boolean adjacent) {}

    private final CFG cfg;
    private final Map<BasicBlock, Integer> depths = new IdentityHashMap<>();
    private final Map<BasicBlock, Set<BasicBlock>> backEdges = new IdentityHashMap<>();

    MipsBlockLayout(Function function) {
        cfg = new CFG(function);
        // 未做中端优化时可能还有不可达块，直接使用无循环权重的布局。
        if (cfg.getReachableBlocks().size() == function.getBasicBlocks().size()) {
            for (var loop : new LoopAnalysis(cfg, new DominatorTree(cfg)).getLoops()) {
                for (BasicBlock block : loop.blocks()) {
                    depths.merge(block, 1, Integer::sum);
                }
                Set<BasicBlock> latches = new LinkedHashSet<>(cfg.getPredecessors(loop.header()));
                latches.retainAll(loop.blocks());
                backEdges.put(loop.header(), latches);
            }
        }
    }

    int depth(BasicBlock block) {
        return depths.getOrDefault(block, 0);
    }

    List<BasicBlock> order() {
        List<BasicBlock> blocks = cfg.getFunction().getBasicBlocks();
        List<Edge> edges = new ArrayList<>();
        for (int i = 0; i < blocks.size(); i++) {
            BasicBlock from = blocks.get(i);
            BasicBlock originalNext = i + 1 < blocks.size() ? blocks.get(i + 1) : null;
            for (BasicBlock to : cfg.getSuccessors(from)) {
                if (to != cfg.getEntry() && from != to) {
                    BranchInstr branch = (BranchInstr) from.getTerminator();
                    int depth = Math.min(depth(from), depth(to));
                    edges.add(new Edge(from, to, depth, edgePriority(from, to, branch), to == originalNext));
                }
            }
        }

        edges.sort(Comparator.comparingInt(Edge::depth).thenComparingInt(Edge::priority)
                .thenComparing(Edge::adjacent).reversed());

        Map<BasicBlock, BasicBlock> next = new IdentityHashMap<>();
        Map<BasicBlock, BasicBlock> tailByHead = new IdentityHashMap<>();
        Map<BasicBlock, BasicBlock> headByTail = new IdentityHashMap<>();
        for (BasicBlock block : blocks) {
            tailByHead.put(block, block);
            headByTail.put(block, block);
        }
        for (Edge edge : edges) {
            BasicBlock head = headByTail.get(edge.from());
            BasicBlock tail = tailByHead.get(edge.to());
            if (head != null && tail != null && head != edge.to()) {
                next.put(edge.from(), edge.to());
                headByTail.remove(edge.from());
                tailByHead.remove(edge.to());
                headByTail.put(tail, head);
                tailByHead.put(head, tail);
            }
        }

        List<BasicBlock> result = new ArrayList<>(blocks.size());
        for (BasicBlock head : blocks) {
            if (tailByHead.containsKey(head)) {
                for (BasicBlock block = head; block != null; block = next.get(block)) {
                    result.add(block);
                }
            }
        }
        return result;
    }

    private int edgePriority(BasicBlock from, BasicBlock to, BranchInstr branch) {
        Set<BasicBlock> latches = backEdges.get(to);
        if (latches != null && latches.contains(from)) {
            return 3;
        }
        if (!branch.isConditional()) {
            return 1;
        }
        BasicBlock side = to == branch.getTrueBlock() ? branch.getFalseBlock() : branch.getTrueBlock();
        // 循环中的单侧 if，令直通汇合点的边优先于经过分支体再汇合的边。
        if (depth(from) > 0 && depth(from) == depth(to) && depth(from) == depth(side)
                && cfg.getPredecessors(side).equals(Set.of(from))
                && cfg.getSuccessors(side).equals(Set.of(to))) {
            return 2;
        }
        return 0;
    }
}
