package midend.ir.instruction;

import midend.ir.type.IntegerType;
import midend.ir.value.Value;

/**
 * zext，trunc 等 <br>
 * %name = OP SRC_TYPE VALUE to TARG_TYPE
 */
public class CastInstr extends Instruction {
    private CastOp op;
    public CastInstr(CastOp op, Value src, IntegerType targType, String name) {
        super(targType, name, src);
        this.op = op;
    }

    public CastOp getOp() {
        return op;
    }

    public Value getOperand() {
        return getOperands().get(0);
    }

    @Override
    public String getOpcode() {
        return op.getOpcode();
    }
}
