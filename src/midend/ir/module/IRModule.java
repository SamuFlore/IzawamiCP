package midend.ir.module;

import midend.ir.function.Function;
import midend.ir.global.GlobalVar;

import java.util.ArrayList;
import java.util.List;

/**
 * LLVM IR 由全局变量和函数组成
 */
public class IRModule {
    private List<GlobalVar> globalVars;
    private List<Function> funcs;

    public IRModule() {
        this.globalVars = new ArrayList<>();
        this.funcs = new ArrayList<>();
    }

    public void addGlobalVar(GlobalVar var) {
        globalVars.add(var);
    }

    public void addFunc(Function func) {
        funcs.add(func);
    }

    public List<Function> getFuncs() {
        return funcs;
    }

    public List<GlobalVar> getGlobalVars() {
        return globalVars;
    }
}
