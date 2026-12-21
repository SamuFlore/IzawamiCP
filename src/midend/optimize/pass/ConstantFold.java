package midend.optimize.pass;

import config.CPConfig;
import midend.ir.BasicBlock;
import midend.ir.Function;
import midend.ir.instruction.*;
import midend.ir.type.IntegerType;
import midend.ir.type.IRTypes;
import midend.ir.value.ConstInt;
import midend.ir.value.Value;

import java.util.ArrayList;

/**
 * 常量折叠
 */
public class ConstantFold {

    public boolean run(Function function) {
        boolean changed;
        boolean modified = false;

        do {
            changed = false;

            for (BasicBlock block : function.getBasicBlocks()) {
                for (Instruction instr : new ArrayList<>(block.getInstructions())) {

                    Value replacement = simplify(instr);

                    if (replacement == null) {
                        continue;
                    }

                    instr.replaceAllUsesWith(replacement);
                    instr.eraseFromParent();

                    changed = true;
                    modified = true;
                }
            }
        } while (changed);

        return modified;
    }

    private Value simplify(Instruction instr) {
        if (instr instanceof BinaryInstr binary) {
            return simplifyBinary(binary);
        }
        if (instr instanceof ICmpInstr icmp) {
            return simplifyICmp(icmp);
        }
        if (instr instanceof CastInstr cast) {
            return simplifyCast(cast);
        }
        if (instr instanceof PhiInstr phi) {
            return simplifyPhi(phi);
        }

        return null;
    }

    // HELPER //

    /**
     * 二元运算优化
     */
    private Value simplifyBinary(BinaryInstr instr) {
        Value lhs = instr.getOperand1();
        Value rhs = instr.getOperand2();

        IntegerType type = (IntegerType) instr.getType();

        // 常量折叠
        if (lhs instanceof ConstInt a && rhs instanceof ConstInt b) {
            return foldBinary(instr.getOp(), type, a, b);
        }

        // 代数化简
        return switch (instr.getOp()) {
            case ADD -> {
                if (isConst(lhs, 0)) {
                    yield rhs;
                }
                if (isConst(rhs, 0)) {
                    yield lhs;
                }
                yield null;
            }

            case SUB -> {
                if (lhs == rhs) {
                    yield constant(type, 0);
                }
                if (isConst(rhs, 0)) {
                    yield lhs;
                }
                yield null;
            }

            case MUL -> {
                if (isConst(lhs, 0) || isConst(rhs, 0)) {
                    yield constant(type, 0);
                }
                if (isConst(lhs, 1)) {
                    yield rhs;
                }
                if (isConst(rhs, 1)) {
                    yield lhs;
                }
                yield null;
            }

            case SDIV, UDIV -> {
                if (isConst(rhs, 1)) {
                    yield lhs;
                }
                yield null;
            }

            case SREM, UREM -> {
                if (isConst(rhs, 1)) {
                    yield constant(type, 0);
                }
                yield null;
            }
            default -> null;
        };
    }
    /**
     * ICMP 优化
     */
    private Value simplifyICmp(ICmpInstr instr) {
        Value lhs = instr.getOperand1();
        Value rhs = instr.getOperand2();

        if (lhs instanceof ConstInt a && rhs instanceof ConstInt b) {
            return foldICmp(instr.getPredicate(), a, b);
        }

        if (lhs == rhs) {
            boolean result = switch (instr.getPredicate()) {
                case EQ, UGE, ULE, SGE, SLE -> true;
                case NE, UGT, ULT, SGT, SLT -> false;
            };

            return new ConstInt(IRTypes.I1, result ? 1 : 0);
        }

        if (CPConfig.ENABLE_BOOL_COMPARE) {
            if (lhs instanceof CastInstr cast && rhs instanceof ConstInt bound) {
                return simplifyBoolCompare(instr, cast, instr.getPredicate(), bound);
            }
            if (rhs instanceof CastInstr cast && lhs instanceof ConstInt bound) {
                return simplifyBoolCompare(instr, cast, instr.getPredicate().swap(), bound);
            }
        }
        return null;
    }

    private Value simplifyBoolCompare(ICmpInstr instr, CastInstr cast, ICmpPredicate pred,
                                     ConstInt bound) {
        Value bit = cast.getOperand();
        if (cast.getOp() != CastOp.ZEXT || !bit.getType().equals(IRTypes.I1)) {
            return null;
        }

        // 扩展后的布尔值只有 0 和 1。分别求值即可确定常量、原值或反值。
        IntegerType type = (IntegerType) bound.getType();
        ConstInt onZero = foldICmp(pred, new ConstInt(type, 0), bound);
        ConstInt onOne = foldICmp(pred, new ConstInt(type, 1), bound);
        if (onZero.equals(onOne)) {
            return onZero;
        }
        if (onZero.getValue() == 0) {
            return bit;
        }

        ICmpInstr inverse;
        BasicBlock block = instr.getParent();
        if (bit instanceof ICmpInstr cmp && cmp.getParent() == block && cmp.getUses().size() == 1
                && cast.getUses().size() == 1) {
            inverse = new ICmpInstr(cmp.getPredicate().negate(), cmp.getOperand1(),
                    cmp.getOperand2(), instr.getName());
        }
        else {
            inverse = new ICmpInstr(ICmpPredicate.EQ, bit, new ConstInt(IRTypes.I1, 0), instr.getName());
        }
        block.insertInstr(block.getInstructions().indexOf(instr), inverse);
        return inverse;
    }

    static ConstInt foldICmp(ICmpPredicate predicate, ConstInt a, ConstInt b) {
        long u1 = unsignedValue(a);
        long u2 = unsignedValue(b);
        long s1 = signedValue(a);
        long s2 = signedValue(b);

        boolean result = switch (predicate) {
            case EQ -> u1 == u2;
            case NE -> u1 != u2;
            case UGT -> u1 > u2;
            case UGE -> u1 >= u2;
            case ULT -> u1 < u2;
            case ULE -> u1 <= u2;
            case SGT -> s1 > s2;
            case SGE -> s1 >= s2;
            case SLT -> s1 < s2;
            case SLE -> s1 <= s2;
        };

        return new ConstInt(IRTypes.I1, result ? 1 : 0);
    }

    /**
     * Cast 优化
     */
    private Value simplifyCast(CastInstr instr) {
        if (!(instr.getOperand() instanceof ConstInt c)) {
            return null;
        }

        IntegerType type = (IntegerType) instr.getType();

        return constant(type, unsignedValue(c));
    }
    /**
     * Phi 优化
     */
    private Value simplifyPhi(PhiInstr phi) {
        Value candidate = null;

        for (int i = 0; i < phi.getIncomingCount(); i++) {
            Value incoming = phi.getIncomingValue(i);

            // 忽略自身引用
            if (incoming == phi) {
                continue;
            }

            if (candidate == null) {
                candidate = incoming;
            }
            else if (!sameValue(candidate, incoming)) {
                return null;
            }
        }

        return candidate;
    }


    private boolean sameValue(Value a, Value b) {
        if (a == b) {
            return true;
        }

        return a instanceof ConstInt c1
                && b instanceof ConstInt c2
                && c1.getType().equals(c2.getType())
                && unsignedValue(c1) == unsignedValue(c2);
    }

    private boolean isConst(Value value, long expected) {
        return value instanceof ConstInt c && unsignedValue(c) == expected;
    }


    static ConstInt foldBinary(BinaryOp op, IntegerType type, ConstInt a, ConstInt b) {
        long lhs = unsignedValue(a);
        long rhs = unsignedValue(b);

        // 除法和取余的适用条件
        switch (op) {
            case SDIV, SREM, UDIV, UREM -> {
                if (rhs == 0) {
                    return null;
                }
            }
        }

        long signedLhs = signedValue(a);
        long signedRhs = signedValue(b);

        // 有符号除法的溢出边界
        long min = -(1L << (type.getWidth() - 1));

        if ((op == BinaryOp.SDIV || op == BinaryOp.SREM)
                && signedLhs == min
                && signedRhs == -1) {
            return null;
        }

        Long result = switch (op) {
            case ADD -> lhs + rhs;
            case SUB -> lhs - rhs;
            case MUL -> lhs * rhs;

            case SDIV -> signedLhs / signedRhs;
            case SREM -> signedLhs % signedRhs;

            case UDIV -> lhs / rhs;
            case UREM -> lhs % rhs;
            default -> null;
        };

        return result == null ? null : constant(type, result);
    }


    private static long mask(IntegerType type) {
        return (1L << type.getWidth()) - 1;
    }

    // 将整数解释为无符号数
    private static long unsignedValue(ConstInt constant) {
        IntegerType type = (IntegerType) constant.getType();
        return constant.getValue() & mask(type);
    }

    // 将整数解释为有符号数
    private static long signedValue(ConstInt constant) {
        IntegerType type = (IntegerType) constant.getType();

        long value = unsignedValue(constant);
        long sign = 1L << (type.getWidth() - 1);

        return (value ^ sign) - sign;
    }

    // 创建经过位宽截断的常量
    static ConstInt constant(IntegerType type, long value) {
        value &= mask(type);

        if (type.equals(IRTypes.I32)) {
            value = (int) value;
        }

        return new ConstInt(type, value);
    }
}
