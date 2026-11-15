package midend.ir.printer;

import midend.ir.block.BasicBlock;
import midend.ir.function.Function;
import midend.ir.global.GlobalVar;
import midend.ir.instruct.AllocaInstr;
import midend.ir.instruct.BinaryInstr;
import midend.ir.instruct.Instruction;
import midend.ir.instruct.LoadInstr;
import midend.ir.instruct.ReturnInstr;
import midend.ir.instruct.StoreInstr;
import midend.ir.module.IRModule;
import midend.ir.type.IRType;
import midend.ir.value.Const;
import midend.ir.value.ConstInt;
import midend.ir.value.ConstZero;
import midend.ir.value.Value;

/**
 * 输出 IR
 */
public class IRPrinter {
    public String print(IRModule module) {
        if (module == null) {
            throw new IllegalArgumentException("Null IR module");
        }
        StringBuilder sb = new StringBuilder();

        for (GlobalVar var : module.getGlobalVars()) {
            printGlobalVar(sb, var);
        }

        if (!module.getGlobalVars().isEmpty() && !module.getFuncs().isEmpty()) {
            sb.append('\n');
        }

        for (int i = 0; i < module.getFuncs().size(); i++) {
            printFunc(sb, module.getFuncs().get(i));
            if (i + 1 < module.getFuncs().size()) {
                sb.append('\n');
            }
        }
        return sb.toString();
    }

    /**
     * GlobalVar: @name = {constant | global} IRType initializer
     */
    private void printGlobalVar(StringBuilder sb, GlobalVar var) {
        Const init = var.getInitializer();
        if (init == null || !init.getType().equals(var.getValueType())) {
            throw new IllegalArgumentException("Invalid initializer");
        }
        sb.append('@').append(requireName(var))
                .append(" = ")
                .append(var.isConstant() ? "constant " : "global ")
                .append(formatType(var.getValueType()))
                .append(' ')
                .append(formatValue(init))
                .append('\n');
    }

    /**
     * Func: declare RETURN_TYPE @name(PARAM_TYPE %name, ...)
     * <br>
     * <br>
     * define RETURN_TYPE @name(PARAM_TYPE %name, ...) {BASIC_BLOCK}
     */
    private void printFunc(StringBuilder sb, Function func) {
        boolean isDeclare = func.isDeclare();

        sb.append(isDeclare ? "declare " : "define ")
                .append(formatType(func.getFuncType().getRetType()))
                .append(" @").append(requireName(func))
                .append('(');

        for (int i = 0; i < func.getArgs().size(); i++) {
            if (i > 0) {
                sb.append(", ");
            }
            Value arg = func.getArgs().get(i);
            sb.append(formatType(arg.getType()))
                    .append(' ')
                    .append(formatValue(arg));
        }
        sb.append(")");

        if (isDeclare) {
            sb.append("\n");
            return;
        }

        sb.append(" {\n");
        for (BasicBlock block : func.getBasicBlocks()) {
            printBasicBlock(sb, block);
        }
        sb.append("}\n");
    }

    /**
     * LABEL:\n {\t INSTRUCTION \n}
     */
    private void printBasicBlock(StringBuilder sb, BasicBlock block) {
        sb.append(requireName(block)).append(":\n");
        for (Instruction instr : block.getInstructions()) {
            sb.append('\t');
            printInstruction(sb, instr);
            sb.append('\n');
        }
    }

    /**
     *  [%name = ] OP OPERANDS
     */
    private void printInstruction(StringBuilder sb, Instruction instr) {
        if (instr instanceof AllocaInstr alloca) {
            printResultName(sb, instr);
            sb.append("alloca ")
                    .append(formatType(alloca.getAllocaType()));
        }
        else if (instr instanceof LoadInstr load) {
            Value pointer = load.getPointer();
            printResultName(sb, instr);
            sb.append("load ")
                    .append(formatType(load.getType()))
                    .append(", ")
                    .append(formatType(pointer.getType()))
                    .append(' ')
                    .append(formatValue(pointer));
        }
        else if (instr instanceof StoreInstr store) {
            Value val = store.getValue();
            Value pointer = store.getPointer();

            sb.append("store ")
                    .append(formatType(val.getType()))
                    .append(' ')
                    .append(formatValue(val))
                    .append(", ")
                    .append(formatType(pointer.getType()))
                    .append(' ')
                    .append(formatValue(pointer));
        }
        else if (instr instanceof BinaryInstr binary) {
            printResultName(sb, binary);

            sb.append(binary.getOpcode())
                    .append(' ')
                    .append(formatType(binary.getType()))
                    .append(' ')
                    .append(formatValue(binary.getOperand1()))
                    .append(", ")
                    .append(formatValue(binary.getOperand2()));
        }
        else if (instr instanceof ReturnInstr ret) {
            if (!ret.hasRetValue()) {
                sb.append("ret void");
            }
            else {
                Value val = ret.getRetValue();
                sb.append("ret ")
                        .append(formatType(val.getType()))
                        .append(' ')
                        .append(formatValue(val));
            }
        }
    }

    /**
     * %name =
     */
    private void printResultName(StringBuilder sb, Instruction instr) {
        sb.append('%').append(requireName(instr)).append(" = ");
    }

    /**
     * @return IRType 的文字表示
     */
    private String formatType(IRType type) {
        if (type == null) {
            throw new IllegalArgumentException("Null IR type");
        }
        return type.toString();
    }

    /**
     * @return value 的文字表示（@name, %name, Const）
     */
    private String formatValue(Value value) {
        if (value == null) {
            throw new IllegalArgumentException("Null IR value");
        }
        if (value instanceof Const) {
            if (value instanceof ConstInt
                    || value instanceof ConstZero) {
                return value.toString();
            }

            throw new UnsupportedOperationException(
                    "Unsupported constant: "
                            + value.getClass().getSimpleName()
            );
        }
        String name = requireName(value);
        if (value instanceof GlobalVar
                || value instanceof Function) {
            return "@" + name;
        }
        return "%" + name;
    }

    private String requireName(Value value) {
        if (!value.hasName()) {
            throw new IllegalArgumentException(
                    "Unnamed value: " + value.getClass().getSimpleName()
            );
        }
        return value.getName();
    }
}
