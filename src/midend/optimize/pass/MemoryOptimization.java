package midend.optimize.pass;

import config.CPConfig;
import midend.ir.BasicBlock;
import midend.ir.Function;
import midend.ir.GlobalVar;
import midend.ir.IRModule;
import midend.ir.instruction.*;
import midend.ir.type.ArrayType;
import midend.ir.type.IRType;
import midend.ir.type.IRTypes;
import midend.ir.type.IntegerType;
import midend.ir.type.PointerType;
import midend.ir.value.*;
import midend.optimize.analysis.AliasAnalysis;
import midend.optimize.analysis.FunctionEffects;

import java.util.*;

public class MemoryOptimization {

    private final AliasAnalysis alias = new AliasAnalysis();

    /**
     * 模块级全局对象内存优化：
     * 1. 只读全局标量替换为常量；
     * 2. 只读全局数组的常量下标读取替换为常量（受 optim.objectMemory 控制）；
     * 3. 全模块只写不读且未逃逸的全局对象消除死存储（受 optim.objectMemory 控制）。
     */
    public boolean foldGlobals(IRModule module) {
        boolean changed = false;

        for (GlobalVar global : module.getGlobalVars()) {
            if (global.getValueType() instanceof IntegerType type) {
                if (foldReadOnlyScalar(global, type)) {
                    changed = true;
                    continue;
                }
            }
            if (!CPConfig.ENABLE_OBJECT_MEMORY) {
                continue;
            }
            if (global.getValueType() instanceof ArrayType arrayType
                    && foldReadOnlyArray(global, arrayType)) {
                changed = true;
                continue;
            }
            if (eliminateWriteOnlyObject(global)) {
                changed = true;
            }
        }

        return changed;
    }

    public boolean run(Function func, FunctionEffects effects) {
        boolean changed = false;

        if (CPConfig.ENABLE_OBJECT_MEMORY) {
            changed |= eliminateWriteOnlyAllocas(func);
        }

        for (BasicBlock block : func.getBasicBlocks()) {
            Map<Value, Value> available = new IdentityHashMap<>();

            for (Instruction instr : new ArrayList<>(block.getInstructions())) {
                if (instr instanceof LoadInstr load) {
                    Value pointer = load.getPointer();
                    Value previous = available.get(pointer);

                    if (previous != null && previous.getType().equals(load.getType())) {
                        load.replaceAllUsesWith(previous);
                        load.eraseFromParent();
                        changed = true;
                    }
                    else {
                        available.put(pointer, load);
                    }
                }
                else if (instr instanceof StoreInstr store) {
                    // 所有可能被此次 Store 修改的缓存均失效
                    available.keySet().removeIf(p -> alias.mayAlias(p, store.getPointer()));

                    // 已知当前指针对应的最新值
                    available.put(store.getPointer(), store.getValue());
                }
                else if (instr instanceof CallInstr) {
                    available.keySet().removeIf(p -> alias.mayWrite(instr, p, effects));
                }
            }
        }

        return changed;
    }

    private boolean foldReadOnlyScalar(GlobalVar global, IntegerType type) {
        List<Use> uses = global.getUses();
        if (uses.isEmpty()) {
            return false;
        }
        for (Use use : uses) {
            if (!(use.user() instanceof LoadInstr load) || load.getPointer() != global) {
                return false;
            }
        }

        ConstInt constant;
        if (global.getInitializer() instanceof ConstInt value) {
            constant = value;
        }
        else if (global.getInitializer() instanceof ConstZero) {
            constant = new ConstInt(type, 0);
        }
        else {
            return false;
        }

        boolean changed = false;
        for (Use use : uses) {
            LoadInstr load = (LoadInstr) use.user();
            load.replaceAllUsesWith(constant);
            load.eraseFromParent();
            changed = true;
        }
        return changed;
    }

    /** 若全局数组全模块从未写入且未逃逸，将常量合法下标的 Load 折叠为初始化常量。 */
    private boolean foldReadOnlyArray(GlobalVar global, ArrayType arrayType) {
        if (global.getUses().isEmpty()) {
            return false;
        }

        Map<Value, Long> offsets = new IdentityHashMap<>();
        Set<Value> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        Deque<Value> queue = new ArrayDeque<>();
        List<LoadInstr> loads = new ArrayList<>();

        offsets.put(global, 0L);
        visited.add(global);
        queue.addLast(global);

        while (!queue.isEmpty()) {
            Value ptr = queue.removeFirst();
            Long baseOffset = offsets.get(ptr);

            for (Use use : ptr.getUses()) {
                Instruction user = use.user();
                if (user instanceof LoadInstr load && load.getPointer() == ptr) {
                    loads.add(load);
                }
                else if (user instanceof GEPInstr gep && gep.getPointer() == ptr) {
                    if (baseOffset != null) {
                        Long nextOffset = resolveGepOffset(gep, baseOffset);
                        if (nextOffset != null) {
                            offsets.put(gep, nextOffset);
                        }
                    }
                    if (visited.add(gep)) {
                        queue.addLast(gep);
                    }
                }
                else {
                    return false;
                }
            }
        }

        long totalElements = elementCount(arrayType);
        boolean changed = false;
        for (LoadInstr load : loads) {
            Long flatIndex = offsets.get(load.getPointer());
            if (flatIndex == null || flatIndex < 0 || flatIndex >= totalElements
                    || !(load.getType() instanceof IntegerType loadType)) {
                continue;
            }
            ConstInt value = extractElement(global.getInitializer(), arrayType, flatIndex, loadType);
            if (value == null) {
                continue;
            }
            load.replaceAllUsesWith(value);
            load.eraseFromParent();
            changed = true;
        }
        return changed;
    }

    private Long resolveGepOffset(GEPInstr gep, long baseOffset) {
        IRType curType = ((PointerType) gep.getPointer().getType()).getPointeeType();
        List<Value> indices = gep.getIndices();
        long offset = baseOffset;
        for (int i = 0; i < indices.size(); i++) {
            if (!(indices.get(i) instanceof ConstInt ci)) {
                return null;
            }
            long idx = (int) ci.getValue();
            if (i == 0) {
                offset += idx * elementCount(curType);
            }
            else {
                if (!(curType instanceof ArrayType arr) || idx < 0 || idx >= arr.getLen()) {
                    return null;
                }
                curType = arr.getElemType();
                offset += idx * elementCount(curType);
            }
        }
        return offset;
    }

    private long elementCount(IRType type) {
        if (type instanceof ArrayType arr) {
            return arr.getLen() * elementCount(arr.getElemType());
        }
        return 1L;
    }

    private ConstInt extractElement(Const init, IRType type, long flatIndex, IntegerType expected) {
        if (init instanceof ConstZero) {
            return new ConstInt(expected, 0);
        }
        if (init instanceof ConstString str) {
            byte[] bytes = str.getBytes();
            if (!expected.equals(IRTypes.I8) || flatIndex < 0 || flatIndex >= bytes.length) {
                return null;
            }
            return new ConstInt(IRTypes.I8, bytes[(int) flatIndex] & 0xFF);
        }
        if (init instanceof ConstArray array && type instanceof ArrayType arrType) {
            long stride = elementCount(arrType.getElemType());
            int elemIndex = (int) (flatIndex / stride);
            if (elemIndex < 0 || elemIndex >= array.getElements().size()) {
                return null;
            }
            return extractElement(array.getElements().get(elemIndex),
                    arrType.getElemType(), flatIndex % stride, expected);
        }
        if (init instanceof ConstInt ci && ci.getType().equals(expected) && flatIndex == 0) {
            return ci;
        }
        return null;
    }

    /** 消除从未被读取且未逃逸的局部 Alloca 的死存储。 */
    private boolean eliminateWriteOnlyAllocas(Function func) {
        boolean changed = false;
        for (BasicBlock block : func.getBasicBlocks()) {
            for (Instruction instr : new ArrayList<>(block.getInstructions())) {
                if (instr instanceof AllocaInstr alloca && eliminateWriteOnlyObject(alloca)) {
                    changed = true;
                }
            }
        }
        return changed;
    }

    /** 若对象指针链上仅存在 Store 与 GEP（零 Load 且无逃逸），删除所有 Store。 */
    private boolean eliminateWriteOnlyObject(Value root) {
        if (root.getUses().isEmpty()) {
            return false;
        }

        Set<Value> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        Deque<Value> queue = new ArrayDeque<>();
        List<StoreInstr> stores = new ArrayList<>();

        visited.add(root);
        queue.addLast(root);

        while (!queue.isEmpty()) {
            Value ptr = queue.removeFirst();
            for (Use use : ptr.getUses()) {
                Instruction user = use.user();
                if (user instanceof StoreInstr store && store.getPointer() == ptr) {
                    stores.add(store);
                }
                else if (user instanceof GEPInstr gep && gep.getPointer() == ptr) {
                    if (visited.add(gep)) {
                        queue.addLast(gep);
                    }
                }
                else {
                    return false;
                }
            }
        }

        if (stores.isEmpty()) {
            return false;
        }
        for (StoreInstr store : stores) {
            store.eraseFromParent();
        }
        return true;
    }
}
