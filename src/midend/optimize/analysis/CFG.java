package midend.optimize.analysis;

import midend.ir.BasicBlock;
import midend.ir.Function;
import midend.ir.instruction.BranchInstr;

import java.util.*;

/**
 * Control Flow Graph
 */
public class CFG {
    private final Function function;
    /**
     * 前驱
     */
    private final Map<BasicBlock, Set<BasicBlock>> predecessors = new LinkedHashMap<>();
    /**
     * 后继
     */
    private final Map<BasicBlock, Set<BasicBlock>> successors = new LinkedHashMap<>();

    public CFG(Function function) {
        this.function = function;
        build();
    }

    private void build() {
        // 初始化所有节点
        for (BasicBlock block : function.getBasicBlocks()) {
            predecessors.put(block, new LinkedHashSet<>());
            successors.put(block, new LinkedHashSet<>());
        }

        // 根据 Terminator 建立控制流边
        for (BasicBlock block : function.getBasicBlocks()) {
            if (block.getTerminator() instanceof BranchInstr br) {
                if (br.isConditional()) {
                    addEdge(block, br.getTrueBlock());
                    addEdge(block, br.getFalseBlock());
                }
                else {
                    addEdge(block, br.getTarget());
                }
            }
        }
    }

    private void addEdge(BasicBlock from, BasicBlock to) {
        successors.get(from).add(to);
        predecessors.get(to).add(from);
    }

    public BasicBlock getEntry() {
        return function.getBasicBlocks().get(0);
    }

    public Set<BasicBlock> getPredecessors(BasicBlock block) {
        return predecessors.get(block);
    }

    public Set<BasicBlock> getSuccessors(BasicBlock block) {
        return successors.get(block);
    }

    public Function getFunction() {
        return function;
    }

    public Set<BasicBlock> getReachableBlocks() {
        Set<BasicBlock> reachable = new LinkedHashSet<>();
        Deque<BasicBlock> queue = new ArrayDeque<>();

        BasicBlock entry = getEntry();

        reachable.add(entry);
        queue.add(entry);

        while (!queue.isEmpty()) {
            BasicBlock block = queue.removeFirst();

            for (BasicBlock successor : getSuccessors(block)) {
                if (reachable.add(successor)) {
                    queue.addLast(successor);
                }
            }
        }

        return reachable;
    }
}
