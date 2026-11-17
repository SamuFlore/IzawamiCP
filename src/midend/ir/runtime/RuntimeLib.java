package midend.ir.runtime;

import midend.ir.function.Function;
import midend.ir.module.IRModule;
import midend.ir.type.FunctionType;
import midend.ir.type.IRType;
import midend.ir.type.IRTypes;
import midend.ir.type.PointerType;

import java.util.List;

/**
 * 运行时库函数
 */
public class RuntimeLib {
    private final Function getInt;
    private final Function getChar;
    private final Function getString;
    private final Function putInt;
    private final Function putChar;
    private final Function putStr;

    public RuntimeLib(IRModule module) {
        IRType charPtr = new PointerType(IRTypes.I8);

        getInt = declare(module, "get_int", IRTypes.I32);
        getChar = declare(module, "get_char", IRTypes.I8);
        // get_string(首地址, 缓冲区长度)
        getString = declare(module, "get_string", IRTypes.VOID, charPtr, IRTypes.I32);
        putInt = declare(module, "put_int", IRTypes.VOID, IRTypes.I32);
        putChar = declare(module, "put_char", IRTypes.VOID, IRTypes.I8);
        // put_str(首地址)
        putStr = declare(module, "put_str", IRTypes.VOID, charPtr);
    }

    /**
     * 声明一个库函数
     */
    private Function declare(IRModule module, String name, IRType retType, IRType... paramTypes) {
        Function func = new Function(name, new FunctionType(retType, List.of(paramTypes)));
        module.addFunc(func);
        return func;
    }

    public Function getGetChar() {
        return getChar;
    }

    public Function getGetInt() {
        return getInt;
    }

    public Function getGetString() {
        return getString;
    }

    public Function getPutChar() {
        return putChar;
    }

    public Function getPutInt() {
        return putInt;
    }

    public Function getPutStr() {
        return putStr;
    }
}
