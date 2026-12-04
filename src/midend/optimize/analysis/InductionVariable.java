package midend.optimize.analysis;

import midend.ir.BasicBlock;
import midend.ir.instruction.*;
import midend.ir.type.IRTypes;
import midend.ir.value.ConstInt;
import midend.ir.value.Value;

public record InductionVariable(PhiInstr phi, Value initial, int step) {

    public static InductionVariable detect(PhiInstr phi, BasicBlock preheader, BasicBlock latch) {
        if (!phi.getType().equals(IRTypes.I32) || phi.getIncomingCount() != 2) {
            return null;
        }

        Value initial = phi.getIncomingValue(preheader);
        Value incoming = phi.getIncomingValue(latch);

        if (!(incoming instanceof BinaryInstr binary)) {
            return null;
        }

        BinaryOp op = binary.getOp();

        if (op != BinaryOp.ADD && op != BinaryOp.SUB) {
            return null;
        }

        if (binary.getOperand1() == phi && binary.getOperand2() instanceof ConstInt c) {
            int step = (int) c.getValue();
            return new InductionVariable(phi, initial, op == BinaryOp.ADD ? step : -step);
        }

        if (op == BinaryOp.ADD && binary.getOperand2() == phi
                && binary.getOperand1() instanceof ConstInt c) {
            return new InductionVariable(phi, initial, (int) c.getValue());
        }

        return null;
    }
}
