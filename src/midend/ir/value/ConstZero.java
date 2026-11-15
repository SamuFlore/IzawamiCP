package midend.ir.value;

import midend.ir.type.IRType;

/**
 * 零初始化器，用于全局变量定义时无初始化
 */
public class ConstZero extends Const {
    public ConstZero(IRType type) {
        super(type);
    }

    @Override
    public String toString() {
        return "zeroinitializer";
    }
}


