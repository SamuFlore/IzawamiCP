
package midend.optimize.pass;

import midend.ir.BasicBlock;
import midend.ir.Function;
import midend.ir.instruction.*;
import midend.ir.type.IntegerType;
import midend.ir.value.ConstInt;
import midend.ir.value.Value;

import java.util.*;

public class Reassociation {

    private static final int MAX_EXPR_NODES = 64;

    private static class LinearForm {
        final Map<Value, Integer> terms = new LinkedHashMap<>();
        long constant;
        int expanded;
        int nodes;
    }

    public boolean run(Function func) {
        NameAllocator names = new NameAllocator(func, "reassoc");
        boolean changed = false;

        for (BasicBlock block : func.getBasicBlocks()) {
            for (Instruction instr : new ArrayList<>(block.getInstructions())) {
                if (!instr.hasUses()) {
                    continue;
                }

                Value replacement = simplify(instr, names);

                if (replacement != null) {
                    instr.replaceAllUsesWith(replacement);
                    instr.eraseFromParent();
                    changed = true;
                }
            }
        }

        return changed;
    }

    private Value simplify(Instruction instr, NameAllocator names) {
        if (instr instanceof BinaryInstr binary) {
            return switch (binary.getOp()) {
                case ADD, SUB -> simplifyAddSub(binary, names);
                case MUL -> simplifyMultiply(binary, names);
                default -> null;
            };
        }

        if (instr instanceof CastInstr cast) {
            return simplifyCast(cast);
        }

        return null;
    }

    private boolean collect(Value value, int sign, boolean root, BasicBlock rootBlock,
                            LinearForm form) {
        if (++form.nodes > MAX_EXPR_NODES) {
            return false;
        }

        if (value instanceof ConstInt constant) {
            form.constant += sign * constant.getValue();
            return true;
        }

        // 仅展开同块单用表达式，避免把循环不变量搬进热循环。
        if (value instanceof BinaryInstr binary
                && (root || (binary.getParent() == rootBlock && binary.getUses().size() == 1))) {
            if (binary.getOp() == BinaryOp.ADD || binary.getOp() == BinaryOp.SUB) {
                form.expanded++;

                int rhsSign = binary.getOp() == BinaryOp.ADD ? sign : -sign;

                return collect(binary.getOperand1(), sign, false, rootBlock, form)
                        && collect(binary.getOperand2(), rhsSign, false, rootBlock, form);
            }
        }

        form.terms.merge(value, sign, Integer::sum);
        return true;
    }

    private Value simplifyAddSub(BinaryInstr instr, NameAllocator names) {
        LinearForm form = new LinearForm();

        if (!collect(instr, 1, true, instr.getParent(), form)) {
            return null;
        }

        IntegerType type = (IntegerType) instr.getType();
        ConstInt constant = ConstantFold.constant(type, form.constant);

        List<Value> positive = new ArrayList<>();
        List<Value> negative = new ArrayList<>();

        for (var entry : form.terms.entrySet()) {
            int coefficient = entry.getValue();
            List<Value> target = coefficient > 0 ? positive : negative;

            for (int i = 0; i < Math.abs(coefficient); i++) {
                target.add(entry.getKey());
            }
        }

        boolean hasConstant = constant.getValue() != 0;

        int cost = positive.size() + negative.size() + (hasConstant ? 1 : 0);

        if (!positive.isEmpty() || hasConstant) {
            cost--;
        }

        // 必须严格减少运算指令数量
        if (cost >= form.expanded) {
            return null;
        }

        Value result;

        if (!positive.isEmpty()) {
            result = positive.get(0);

            for (int i = 1; i < positive.size(); i++) {
                result = emit(instr, BinaryOp.ADD, result, positive.get(i), names);
            }

            for (Value term : negative) {
                result = emit(instr, BinaryOp.SUB, result, term, names);
            }

            if (hasConstant) {
                result = emit(instr, BinaryOp.ADD, result, constant, names);
            }
        }
        else {
            result = constant;

            for (Value term : negative) {
                result = emit(instr, BinaryOp.SUB, result, term, names);
            }
        }

        return result;
    }

    private Value simplifyMultiply(BinaryInstr instr, NameAllocator names) {
        ConstInt outer = getConstantOperand(instr);

        if (outer == null) {
            return null;
        }

        Value operand = getOtherOperand(instr, outer);

        // 跨块合并可能把廉价移位变成循环内的乘法。
        if (!(operand instanceof BinaryInstr inner) || inner.getOp() != BinaryOp.MUL
                || inner.getParent() != instr.getParent()
                || inner.getUses().size() != 1) {
            return null;
        }

        ConstInt innerConstant = getConstantOperand(inner);

        if (innerConstant == null) {
            return null;
        }

        IntegerType type = (IntegerType) instr.getType();
        ConstInt factor = ConstantFold.foldBinary(BinaryOp.MUL, type, outer, innerConstant);
        Value base = getOtherOperand(inner, innerConstant);

        return emit(instr, BinaryOp.MUL, base, factor, names);
    }

    private ConstInt getConstantOperand(BinaryInstr instr) {
        if (instr.getOperand2() instanceof ConstInt constant) {
            return constant;
        }

        if (instr.getOperand1() instanceof ConstInt constant) {
            return constant;
        }

        return null;
    }

    private Value getOtherOperand(BinaryInstr instr, ConstInt constant) {
        return instr.getOperand1() == constant ? instr.getOperand2() : instr.getOperand1();
    }

    private Value simplifyCast(CastInstr instr) {
        if (instr.getOp() == CastOp.TRUNC && instr.getOperand() instanceof CastInstr inner
                && inner.getOp() == CastOp.ZEXT && instr.getType().equals(inner.getOperand().getType())) {
            return inner.getOperand();
        }

        return null;
    }

    private Value emit(Instruction before, BinaryOp op, Value lhs, Value rhs, NameAllocator names) {
        BinaryInstr result = new BinaryInstr(op, lhs, rhs, names.next());
        BasicBlock block = before.getParent();

        int index = block.getInstructions().indexOf(before);
        block.insertInstr(index, result);

        return result;
    }
}
