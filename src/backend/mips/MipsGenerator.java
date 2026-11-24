package backend.mips;

import backend.mips.generator.MipsFunctionGenerator;
import backend.mips.generator.MipsGlobalGenerator;
import backend.mips.layout.FramePlanner;
import backend.mips.layout.TypeLayout;
import midend.ir.Function;
import midend.ir.GlobalVar;
import midend.ir.IRModule;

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
