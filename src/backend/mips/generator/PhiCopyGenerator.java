package backend.mips.generator;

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

    public boolean hasPhi(BasicBlock block) {
        return block.getInstructions().get(0) instanceof PhiInstr;
    }

    public void generate(BasicBlock from, BasicBlock to) {

        // destination <- source
        Map<PhiInstr, Value> pending = new LinkedHashMap<>();

        for (Instruction instr : to.getInstructions()) {
            if (!(instr instanceof PhiInstr phi)) {
                break;
            }

            Value source = phi.getIncomingValue(from);

            if (source != phi) {
                pending.put(phi, source);
            }
        }

        // 保存在 T3 中的旧 Value
        PhiInstr saved = null;

        while (!pending.isEmpty()) {

            Set<Value> sources = new HashSet<>(pending.values());

            // saved 的旧值已经安全保存在 T3 中
            sources.remove(saved);

            PhiInstr ready = null;

            // 寻找可以直接覆盖的目标
            for (PhiInstr dest : pending.keySet()) {
                if (!sources.contains(dest)) {
                    ready = dest;
                    break;
                }
            }

            // 存在循环依赖，保存一个旧值
            if (ready == null) {
                saved = pending.keySet().iterator().next();
                values.loadValue(saved, T3);
                continue;
            }

            Value source = pending.remove(ready);

            if (source == saved) {
                values.storeValue(ready, T3);
            }
            else {
                values.loadValue(source, T0);
                values.storeValue(ready, T0);
            }

            // 旧值已经不再被使用，可以释放 T3
            if (saved != null && !pending.containsValue(saved)) {
                saved = null;
            }
        }
    }
}
