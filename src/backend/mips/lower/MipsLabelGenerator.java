
package backend.mips.lower;

import midend.ir.function.Function;
import midend.ir.global.GlobalVar;

/**
 * 标签名生成器
 */
public final class MipsLabelGenerator {

    /**
     * 生成函数标签
     */
    public static String genFuncLabel(Function func) {
        if (func.getName().equals("main")) {
            return "main";
        }
        return "_MIPS_F_" + func.getName();
    }

    /**
     * 生成全局变量的标签
     */
    public static String genGlobalLabel(GlobalVar global) {
        String name = global.getName()
                .replace("_", "__")
                .replace(".", "_d");

        return "_MIPS_G_" + name;
    }

    /**
     * 生成 func 的第 i 个 block 标签
     */
    public static String genBlockLabel(Function func, int index) {
        return "_MIPS_B_" + func.getName() + "_" + index;
    }

    /**
     * 生成 func 的 exit 标签
     */
    public static String genExitLabel(Function func) {
        return "_MIPS_E_" + func.getName();
    }
}
