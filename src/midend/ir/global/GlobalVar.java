package midend.ir.global;

import midend.ir.type.IRType;
import midend.ir.type.PointerType;
import midend.ir.value.Const;
import midend.ir.value.Value;

/**
 * (IRTYPE*)NAME = {global | constant} IRTYPE INITIALIZER
 */
public class GlobalVar extends Value {
    private IRType valueType;
    /**
     * 初始值
     */
    private Const initializer;
    private boolean isConst;

    public GlobalVar(String name, IRType valueType, Const initializer, boolean isConst) {
        super(new PointerType(valueType), name);
        this.valueType = valueType;
        this.initializer = initializer;
        this.isConst = isConst;
    }

    public IRType getValueType() {
        return valueType;
    }

    public Const getInitializer() {
        return initializer;
    }

    public boolean isConstant() {
        return isConst;
    }
}
