
package midend.optimize.analysis;

import midend.ir.BasicBlock;

import java.util.*;

/**
 * 自然循环识别
 */
public class LoopAnalysis {

    public record Loop(BasicBlock header, Set<BasicBlock> blocks) {}

    private final CFG cfg;
    private final DominatorTree tree;
    private final List<Loop> loops = new ArrayList<>();

    public LoopAnalysis(CFG cfg, DominatorTree tree) {
        this.cfg = cfg;
        this.tree = tree;
        computeLoops();
    }

    private void computeLoops() {
        Map<BasicBlock, Set<BasicBlock>> naturalLoops = new LinkedHashMap<>();

        for (BasicBlock block : cfg.getFunction().getBasicBlocks()) {
            for (BasicBlock succ : cfg.getSuccessors(block)) {
                if (!tree.dominates(succ, block)) {
                    continue;
                }

                Set<BasicBlock> members =
                        naturalLoops.computeIfAbsent(succ, k -> new LinkedHashSet<>());

                collectLoop(succ, block, members);
            }
        }

        for (var entry : naturalLoops.entrySet()) {
            loops.add(new Loop(entry.getKey(), entry.getValue()));
        }

        // 优先处理内层循环
        loops.sort(Comparator.comparingInt(loop -> loop.blocks().size()));
    }

    private void collectLoop(BasicBlock header, BasicBlock latch, Set<BasicBlock> members) {
        members.add(header);

        Deque<BasicBlock> queue = new ArrayDeque<>();

        if (members.add(latch)) {
            queue.addLast(latch);
        }

        while (!queue.isEmpty()) {
            BasicBlock block = queue.removeFirst();

            for (BasicBlock pred : cfg.getPredecessors(block)) {
                if (members.add(pred)) {
                    queue.addLast(pred);
                }
            }
        }
    }

    public List<Loop> getLoops() {
        return loops;
    }
}
