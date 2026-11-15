package midend.ir.value;

import midend.ir.type.IRType;

/**
 * 常量基类，常量是匿名的
 */
public abstract class Const extends Value {
    /**
     * @param type IR 类型
     */
    public Const(IRType type) {
        super(type, null);
    }
}
