
package midend.optimize.pass;

import midend.ir.BasicBlock;
import midend.ir.Function;
import midend.ir.GlobalVar;
import midend.ir.IRModule;
import midend.ir.instruction.*;
import midend.ir.type.IntegerType;
import midend.ir.value.*;
import midend.optimize.analysis.AliasAnalysis;
import midend.optimize.analysis.FunctionEffects;

import java.util.*;

public class MemoryOptimization {

    private final AliasAnalysis alias = new AliasAnalysis();

    /**
     * 将从未被写入、也没有地址逃逸的全局标量替换为常量
     */
    public boolean foldGlobals(IRModule module) {
        boolean changed = false;

        for (GlobalVar global : module.getGlobalVars()) {
            if (!(global.getValueType() instanceof IntegerType type)) {
                continue;
            }

            List<Use> uses = global.getUses();
            boolean readOnly = true;

            for (Use use : uses) {
                if (!(use.user() instanceof LoadInstr load) || load.getPointer() != global) {
                    readOnly = false;
                    break;
                }
            }

            if (!readOnly) {
                continue;
            }

            ConstInt constant;

            if (global.getInitializer() instanceof ConstInt value) {
                constant = value;
            }
            else if (global.getInitializer() instanceof ConstZero) {
                constant = new ConstInt(type, 0);
            }
            else {
                continue;
            }

            for (Use use : uses) {
                LoadInstr load = (LoadInstr) use.user();

                load.replaceAllUsesWith(constant);
                load.eraseFromParent();
                changed = true;
            }
        }

        return changed;
    }

    public boolean run(Function func, FunctionEffects effects) {
        boolean changed = false;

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
}
