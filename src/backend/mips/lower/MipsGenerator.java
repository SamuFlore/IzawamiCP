package backend.mips.lower;

import backend.mips.MipsModule;
import backend.mips.layout.TypeLayout;
import backend.mips.stackframe.FramePlanner;
import midend.ir.function.Function;
import midend.ir.global.GlobalVar;
import midend.ir.module.IRModule;

/**
 * MIPS 生成器
 */
public class MipsGenerator {

    public MipsModule generate(IRModule irModule) {
        MipsModule mipsModule = new MipsModule();
        TypeLayout typeLayout = new TypeLayout();
        FramePlanner framePlanner = new FramePlanner(typeLayout);
        MipsGlobalGenerator globalGenerator = new MipsGlobalGenerator(mipsModule, typeLayout);
        MipsFunctionGenerator funcGenerator = new MipsFunctionGenerator(mipsModule, framePlanner);

        // 全局数据
        for (GlobalVar global : irModule.getGlobalVars()) {
            globalGenerator.generate(global);
        }

        // 函数，从 main 开始
        for (Function func : irModule.getFuncs()) {
            if (func.getName().equals("main")) {
                funcGenerator.generate(func);
            }
        }
        for (Function func : irModule.getFuncs()) {
            if (!func.getName().equals("main")) {
                funcGenerator.generate(func);
            }
        }
        return mipsModule;
    }
}
