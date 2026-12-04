package backend.mips.generator;

import backend.mips.operand.MipsReg;
import backend.mips.value.ValueAccess;
import midend.ir.BasicBlock;
import midend.ir.instruction.Instruction;
import midend.ir.instruction.PhiInstr;
import midend.ir.value.Value;

import java.util.*;

import static backend.mips.operand.MipsReg.*;

public class PhiCopyGenerator {

    private final ValueAccess values;

    public PhiCopyGenerator(ValueAccess values) {
        this.values = values;
    }

    /**
     * 已分配寄存器的 Value 使用寄存器作为位置标识。
     * 其他 Value 使用自身作为位置标识。
     *
     * 当前不同 Spill Value 仍使用独立栈槽。
     */
    private Object location(Value value) {
        MipsReg reg = values.getRegister(value);

        return reg != null ? reg : value;
    }

    /**
     * 收集真正需要执行的复制
     */
    private Map<PhiInstr, Value> collectCopies(BasicBlock from, BasicBlock to) {
        Map<PhiInstr, Value> pending = new LinkedHashMap<>();

        for (Instruction instr : to.getInstructions()) {
            if (!(instr instanceof PhiInstr phi)) {
                break;
            }

            Value source = phi.getIncomingValue(from);

            // 源和目标位于同一个位置，无需复制
            if (!location(phi).equals(location(source))) {
                pending.put(phi, source);
            }
        }

        return pending;
    }

    public boolean hasCopies(BasicBlock from, BasicBlock to) {
        return !collectCopies(from, to).isEmpty();
    }

    public void generate(BasicBlock from, BasicBlock to) {
        Map<PhiInstr, Value> pending = collectCopies(from, to);

        // T3 中保存的旧物理位置
        Object saved = null;

        while (!pending.isEmpty()) {

            Set<Object> sources = new HashSet<>();

            for (Value source : pending.values()) {
                sources.add(location(source));
            }

            sources.remove(saved);

            PhiInstr ready = null;

            // 寻找可以直接覆盖的目标位置
            for (PhiInstr dest : pending.keySet()) {
                if (!sources.contains(location(dest))) {
                    ready = dest;
                    break;
                }
            }

            // 存在循环依赖
            if (ready == null) {
                PhiInstr dest = pending.keySet().iterator().next();

                saved = location(dest);

                values.loadValue(dest, T3);
                continue;
            }

            Value source = pending.remove(ready);

            if (location(source).equals(saved)) {
                values.storeNormalizedValue(ready, T3);
            }
            else {
                copy(ready, source);
            }

            // 判断 T3 中保存的旧值是否还会被使用
            if (saved != null) {
                boolean stillNeeded = false;

                for (Value remaining : pending.values()) {
                    if (location(remaining).equals(saved)) {
                        stillNeeded = true;
                        break;
                    }
                }

                if (!stillNeeded) {
                    saved = null;
                }
            }
        }
    }

    private void copy(PhiInstr dest, Value source) {
        MipsReg reg = values.getRegister(dest);

        if (reg != null) {
            // 直接将源 Value 加载至目标寄存器
            values.loadValue(source, reg);
        }
        else {
            values.loadValue(source, T0);
            values.storeNormalizedValue(dest, T0);
        }
    }
}
