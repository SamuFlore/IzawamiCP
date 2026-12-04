
package midend.optimize.pass;

import midend.ir.BasicBlock;
import midend.ir.Function;
import midend.ir.instruction.Instruction;
import midend.ir.value.Arg;

import java.util.HashSet;
import java.util.Set;

class NameAllocator {

    private final Set<String> names = new HashSet<>();
    private final String prefix;
    private int nextId = 0;

    NameAllocator(Function func, String prefix) {
        this.prefix = prefix;

        for (Arg arg : func.getArgs()) {
            names.add(arg.getName());
        }

        for (BasicBlock block : func.getBasicBlocks()) {
            names.add(block.getName());

            for (Instruction instr : block.getInstructions()) {
                if (instr.hasName()) {
                    names.add(instr.getName());
                }
            }
        }
    }

    String next() {
        String name;

        do {
            name = prefix + "." + nextId++;
        } while (!names.add(name));

        return name;
    }
}
