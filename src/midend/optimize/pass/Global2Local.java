package midend.optimize.pass;

import midend.ir.BasicBlock;
import midend.ir.Function;
import midend.ir.GlobalVar;
import midend.ir.IRModule;
import midend.ir.instruction.*;
import midend.ir.type.IntegerType;
import midend.ir.value.*;

import java.util.*;

/**
 * 将仅在非递归 main 中直接读写的全局标量提升为局部 Alloca，交给 Mem2Reg 转为 SSA。
 */
public class Global2Local {

    public boolean run(IRModule module) {
        Function main = findMain(module);
        if (main == null || main.getBasicBlocks().isEmpty() || isCalled(module, main)) {
            return false;
        }

        Set<BasicBlock> mainBlocks = new HashSet<>(main.getBasicBlocks());
        BasicBlock entry = main.getBasicBlocks().get(0);
        NameAllocator names = new NameAllocator(main, "g2l");
        boolean changed = false;

        for (GlobalVar global : new ArrayList<>(module.getGlobalVars())) {
            if (!(global.getValueType() instanceof IntegerType type)) {
                continue;
            }
            ConstInt initial = initialScalar(global, type);
            if (initial == null || !canPromoteToMain(global, type, mainBlocks)) {
                continue;
            }

            AllocaInstr alloca = new AllocaInstr(type, names.next());
            entry.insertInstr(0, alloca);
            entry.insertInstr(firstNonAllocaIndex(entry), new StoreInstr(initial, alloca));
            global.replaceAllUsesWith(alloca);
            module.getGlobalVars().remove(global);
            changed = true;
        }

        return changed;
    }

    private Function findMain(IRModule module) {
        for (Function func : module.getFuncs()) {
            if (!func.isDeclare() && func.getName().equals("main")) {
                return func;
            }
        }
        return null;
    }

    private boolean isCalled(IRModule module, Function target) {
        for (Function func : module.getFuncs()) {
            if (func.isDeclare()) {
                continue;
            }
            for (BasicBlock block : func.getBasicBlocks()) {
                for (Instruction instr : block.getInstructions()) {
                    if (instr instanceof CallInstr call && call.getCallee() == target) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private ConstInt initialScalar(GlobalVar global, IntegerType type) {
        if (global.getInitializer() instanceof ConstInt value) {
            return value;
        }
        if (global.getInitializer() instanceof ConstZero) {
            return new ConstInt(type, 0);
        }
        return null;
    }

    private boolean canPromoteToMain(GlobalVar global, IntegerType type, Set<BasicBlock> mainBlocks) {
        List<Use> uses = global.getUses();
        if (uses.isEmpty()) {
            return false;
        }
        for (Use use : uses) {
            Instruction user = use.user();
            if (user.getParent() == null || !mainBlocks.contains(user.getParent())) {
                return false;
            }
            if (user instanceof LoadInstr load && load.getPointer() == global) {
                continue;
            }
            if (user instanceof StoreInstr store && store.getPointer() == global
                    && store.getValue().getType().equals(type)) {
                continue;
            }
            return false;
        }
        return true;
    }

    private int firstNonAllocaIndex(BasicBlock entry) {
        List<Instruction> instrs = entry.getInstructions();
        int index = 0;
        while (index < instrs.size() && instrs.get(index) instanceof AllocaInstr) {
            index++;
        }
        return index;
    }
}
