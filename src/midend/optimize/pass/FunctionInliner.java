
package midend.optimize.pass;

import midend.ir.BasicBlock;
import midend.ir.Function;
import midend.ir.IRModule;
import midend.ir.instruction.*;
import midend.ir.type.IntegerType;
import midend.ir.type.IRTypes;
import midend.ir.value.Arg;
import midend.ir.value.Value;
import midend.optimize.analysis.CFG;

import java.util.*;

/**
 * 函数内联
 */
public class FunctionInliner {

    private static final int MAX_CALLEE_INSTRS = 48;
    private static final int MAX_CALLEE_BLOCKS = 12;
    private static final int MAX_CALLER_GROWTH = 192;

    private final Set<Function> recursive = new HashSet<>();

    private static class NameAllocator {
        private final Set<String> names = new HashSet<>();
        private int nextId = 0;

        /**
         * 名称分配
         */
        NameAllocator(Function func) {
            for (Arg arg : func.getArgs()) {
                names.add(arg.getName());
            }

            for (BasicBlock block : func.getBasicBlocks()) {
                names.add(block.getName());

                for (Instruction instr : block.getInstructions()) {
                    if (instr.hasName()) {
                        names.add(instr.getName());
                    }
                }
            }
        }

        String next() {
            String name;

            do {
                name = "inl." + nextId++;
            } while (!names.add(name));

            return name;
        }
    }

    public boolean run(IRModule module) {
        recursive.clear();

        for (Function func : module.getFuncs()) {
            if (!func.isDeclare() && isRecursive(func)) {
                recursive.add(func);
            }
        }

        boolean changed = false;

        for (Function caller : module.getFuncs()) {
            if (caller.isDeclare()) {
                continue;
            }

            List<CallInstr> calls = collectCalls(caller);
            NameAllocator names = new NameAllocator(caller);
            int budget = MAX_CALLER_GROWTH;

            for (CallInstr call : calls) {
                Function callee = call.getCallee();

                if (!canInline(callee)) {
                    continue;
                }

                int cost = countInstructions(callee) + 2;

                if (cost > budget) {
                    continue;
                }

                inline(caller, call, names);

                budget -= cost;
                changed = true;
            }
        }

        return changed;
    }

    private List<CallInstr> collectCalls(Function func) {
        List<CallInstr> calls = new ArrayList<>();

        for (BasicBlock block : func.getBasicBlocks()) {
            for (Instruction instr : block.getInstructions()) {
                if (instr instanceof CallInstr call) {
                    calls.add(call);
                }
            }
        }

        return calls;
    }

    private int countInstructions(Function func) {
        int count = 0;

        for (BasicBlock block : func.getBasicBlocks()) {
            count += block.getInstructions().size();
        }

        return count;
    }

    private boolean canInline(Function func) {
        if (func.isDeclare() || recursive.contains(func)
                || func.getBasicBlocks().size() > MAX_CALLEE_BLOCKS
                || countInstructions(func) > MAX_CALLEE_INSTRS) {
            return false;
        }

        boolean hasReturn = false;

        for (BasicBlock block : func.getBasicBlocks()) {
            for (Instruction instr : block.getInstructions()) {
                if (instr instanceof AllocaInstr) {
                    return false;
                }

                if (instr instanceof ReturnInstr) {
                    hasReturn = true;
                }
            }
        }

        return hasReturn;
    }


    private void inline(Function caller, CallInstr call, NameAllocator names) {
        Function callee = call.getCallee();
        BasicBlock original = call.getParent();

        CFG cfg = new CFG(caller);
        Set<BasicBlock> successors = cfg.getSuccessors(original);

        BasicBlock continuation = new BasicBlock(names.next());

        // 拆分调用点所在基本块
        original.moveTailTo(call, continuation);

        // 原基本块的出边现在属于 continuation
        for (BasicBlock succ : successors) {
            for (Instruction instr : succ.getInstructions()) {
                if (!(instr instanceof PhiInstr phi)) {
                    break;
                }

                for (int i = 0; i < phi.getIncomingCount(); i++) {
                    if (phi.getIncomingBlock(i) == original) {
                        phi.setOperand(i * 2 + 1, continuation);
                    }
                }
            }
        }

        Map<Value, Value> mapping = new IdentityHashMap<>();

        // 1. 形参映射到实参
        for (int i = 0; i < callee.getArgs().size(); i++) {
            mapping.put(callee.getArgs().get(i), call.getRArgs().get(i));
        }

        // 2. 创建全部基本块
        List<BasicBlock> clonedBlocks = new ArrayList<>();

        for (BasicBlock block : callee.getBasicBlocks()) {
            BasicBlock cloned = new BasicBlock(names.next());
            mapping.put(block, cloned);
            clonedBlocks.add(cloned);
        }

        // 3. 创建全部指令对象，暂时不插入基本块
        for (BasicBlock block : callee.getBasicBlocks()) {
            for (Instruction instr : block.getInstructions()) {
                String name = instr.getType().equals(IRTypes.VOID) ? null : names.next();
                mapping.put(instr, cloneInstr(instr, name, continuation));
            }
        }

        // 4. 如果 Call 结果被使用，用 Phi 汇聚所有返回值
        PhiInstr result = null;

        if (call.hasUses()) {
            result = new PhiInstr(call.getType(), names.next());
            continuation.insertInstr(0, result);
        }

        // 5. 重映射操作数并插入新基本块
        for (BasicBlock block : callee.getBasicBlocks()) {
            BasicBlock cloned = (BasicBlock) mapping.get(block);

            for (Instruction instr : block.getInstructions()) {
                Instruction copy = (Instruction) mapping.get(instr);

                if (instr instanceof ReturnInstr ret) {
                    if (result != null) {
                        result.addIncoming(remap(ret.getRetValue(), mapping), cloned);
                    }
                }
                else if (instr instanceof PhiInstr phi) {
                    PhiInstr clonedPhi = (PhiInstr) copy;

                    for (int i = 0; i < phi.getIncomingCount(); i++) {
                        Value value = remap(phi.getIncomingValue(i), mapping);
                        BasicBlock pred = (BasicBlock) mapping.get(phi.getIncomingBlock(i));
                        clonedPhi.addIncoming(value, pred);
                    }
                }
                else {
                    for (int i = 0; i < instr.getOperands().size(); i++) {
                        copy.setOperand(i, remap(instr.getOperands().get(i), mapping));
                    }
                }

                cloned.addInstr(copy);
            }
        }

        // 6. 替换原 Call 的结果
        if (result != null) {
            call.replaceAllUsesWith(result);
        }

        call.eraseFromParent();

        // 7. 原基本块跳向内联函数入口
        BasicBlock entry = (BasicBlock) mapping.get(callee.getBasicBlocks().get(0));
        original.addInstr(new BranchInstr(entry));

        // 8. 将复制出的基本块插入调用者
        int index = caller.getBasicBlocks().indexOf(original) + 1;
        caller.getBasicBlocks().addAll(index, clonedBlocks);
        caller.getBasicBlocks().add(index + clonedBlocks.size(), continuation);
    }


    private boolean isRecursive(Function root) {
        Set<Function> visited = new HashSet<>();
        Deque<Function> queue = new ArrayDeque<>();

        for (CallInstr call : collectCalls(root)) {
            queue.addLast(call.getCallee());
        }

        while (!queue.isEmpty()) {
            Function func = queue.removeFirst();

            if (func == root) {
                return true;
            }

            if (func.isDeclare() || !visited.add(func)) {
                continue;
            }

            for (CallInstr call : collectCalls(func)) {
                queue.addLast(call.getCallee());
            }
        }

        return false;
    }


    private Instruction cloneInstr(Instruction instr, String name, BasicBlock continuation) {
        if (instr instanceof BinaryInstr binary) {
            return new BinaryInstr(binary.getOp(), binary.getOperand1(), binary.getOperand2(), name);
        }

        if (instr instanceof ICmpInstr cmp) {
            return new ICmpInstr(cmp.getPredicate(), cmp.getOperand1(), cmp.getOperand2(), name);
        }

        if (instr instanceof CastInstr cast) {
            return new CastInstr(cast.getOp(), cast.getOperand(), (IntegerType) cast.getType(), name);
        }

        if (instr instanceof GEPInstr gep) {
            return new GEPInstr(gep.getPointer(), gep.getIndices(), name);
        }

        if (instr instanceof LoadInstr load) {
            return new LoadInstr(load.getPointer(), name);
        }

        if (instr instanceof StoreInstr store) {
            return new StoreInstr(store.getValue(), store.getPointer());
        }

        if (instr instanceof CallInstr call) {
            return new CallInstr(call.getCallee(), call.getRArgs(), name);
        }

        if (instr instanceof PhiInstr phi) {
            return new PhiInstr(phi.getType(), name);
        }

        if (instr instanceof BranchInstr br) {
            if (br.isConditional()) {
                return new BranchInstr(br.getCond(), br.getTrueBlock(), br.getFalseBlock());
            }
            return new BranchInstr(br.getTarget());
        }

        if (instr instanceof ReturnInstr) {
            return new BranchInstr(continuation);
        }

        if (instr instanceof UnreachableInstr) {
            return new UnreachableInstr();
        }

        throw new UnsupportedOperationException(instr.getOpcode());
    }

    private Value remap(Value value, Map<Value, Value> mapping) {
        if (value instanceof Instruction || value instanceof Arg || value instanceof BasicBlock) {
            return mapping.get(value);
        }

        return value;
    }
}
