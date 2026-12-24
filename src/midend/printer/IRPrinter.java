package midend.printer;

import midend.ir.BasicBlock;
import midend.ir.Function;
import midend.ir.GlobalVar;
import midend.ir.IRModule;
import midend.ir.instruction.*;
import midend.ir.type.IRType;
import midend.ir.value.*;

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
        sb.append(formatGlobalName(var))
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
                .append(' ').append(formatGlobalName(func))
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
            printAllocaInstr(sb, alloca);
        }
        else if (instr instanceof LoadInstr load) {
            printLoadInstr(sb, load);
        }
        else if (instr instanceof StoreInstr store) {
            printStoreInstr(sb, store);
        }
        else if (instr instanceof BinaryInstr binary) {
            printBinaryInstr(sb, binary);
        }
        else if (instr instanceof ReturnInstr ret) {
            printReturnInstr(sb, ret);
        }
        else if (instr instanceof ICmpInstr icmp) {
            printICmpInstr(sb, icmp);
        }
        else if (instr instanceof BranchInstr branch) {
            printBranchInstr(sb, branch);
        }
        else if (instr instanceof CallInstr call) {
            printCallInstr(sb, call);
        }
        else if (instr instanceof GEPInstr gep) {
            printGEPInstr(sb, gep);
        }
        else if (instr instanceof CastInstr cast) {
            printCastInstr(sb, cast);
        }
        else if (instr instanceof UnreachableInstr) {
            sb.append("unreachable");
        }
        else if (instr instanceof PhiInstr phi) {
            printPhiInstr(sb, phi);
        }
        else {
            throw new UnsupportedOperationException(
                    "Unsupported instruction: "
                            + instr.getClass().getSimpleName()
            );
        }
    }

    private void printAllocaInstr(StringBuilder sb, AllocaInstr instr) {
        printResultName(sb, instr);
        sb.append("alloca ")
                .append(formatType(instr.getAllocaType()));
    }

    private void printLoadInstr(StringBuilder sb, LoadInstr instr) {
        Value pointer = instr.getPointer();
        printResultName(sb, instr);
        sb.append("load ")
                .append(formatType(instr.getType()))
                .append(", ")
                .append(formatType(pointer.getType()))
                .append(' ')
                .append(formatValue(pointer));
    }

    private void printStoreInstr(StringBuilder sb, StoreInstr instr) {
        Value value = instr.getValue();
        Value pointer = instr.getPointer();

        sb.append("store ")
                .append(formatType(value.getType()))
                .append(' ')
                .append(formatValue(value))
                .append(", ")
                .append(formatType(pointer.getType()))
                .append(' ')
                .append(formatValue(pointer));
    }

    private void printBinaryInstr(StringBuilder sb, BinaryInstr instr) {
        printResultName(sb, instr);
        sb.append(instr.getOpcode())
                .append(' ')
                .append(formatType(instr.getType()))
                .append(' ')
                .append(formatValue(instr.getOperand1()))
                .append(", ")
                .append(formatValue(instr.getOperand2()));
    }

    private void printReturnInstr(StringBuilder sb, ReturnInstr instr) {
        if (!instr.hasRetValue()) {
            sb.append("ret void");
        }
        else {
            Value value = instr.getRetValue();
            sb.append("ret ")
                    .append(formatType(value.getType()))
                    .append(' ')
                    .append(formatValue(value));
        }
    }

    private void printICmpInstr(StringBuilder sb, ICmpInstr instr) {
        printResultName(sb, instr);
        sb.append("icmp ")
                .append(instr.getPredicate().getText())
                .append(' ')
                .append(formatType(instr.getOperand1().getType()))
                .append(' ')
                .append(formatValue(instr.getOperand1()))
                .append(", ")
                .append(formatValue(instr.getOperand2()));
    }

    private void printBranchInstr(StringBuilder sb, BranchInstr instr) {
        if (instr.isConditional()) {
            sb.append("br i1 ")
                    .append(formatValue(instr.getCond()))
                    .append(", label ")
                    .append(formatValue(instr.getTrueBlock()))
                    .append(", label ")
                    .append(formatValue(instr.getFalseBlock()));
        }
        else {
            sb.append("br label ")
                    .append(formatValue(instr.getTarget()));
        }
    }

    private void printCallInstr(StringBuilder sb, CallInstr instr) {
        if (instr.hasName()) {
            printResultName(sb, instr);
        }

        sb.append("call ")
                .append(formatType(instr.getType()))
                .append(' ')
                .append(formatValue(instr.getCallee()))
                .append('(');

        for (int i = 0; i < instr.getRArgs().size(); i++) {
            if (i > 0) {
                sb.append(", ");
            }

            Value arg = instr.getRArgs().get(i);
            sb.append(formatType(arg.getType()))
                    .append(' ')
                    .append(formatValue(arg));
        }

        sb.append(')');
    }

    private void printGEPInstr(StringBuilder sb, GEPInstr instr) {
        printResultName(sb, instr);
        sb.append(instr.getOpcode()).append(' ')
                .append(formatType(instr.getSourceType()))
                .append(", ")
                .append(formatType(instr.getPointer().getType()))
                .append(' ')
                .append(formatValue(instr.getPointer()));

        for (Value index : instr.getIndices()) {
            sb.append(", ")
                    .append(formatType(index.getType()))
                    .append(' ')
                    .append(formatValue(index));
        }
    }

    private void printCastInstr(StringBuilder sb, CastInstr instr) {
        printResultName(sb, instr);

        sb.append(instr.getOpcode())
                .append(' ')
                .append(formatType(instr.getOperand().getType()))
                .append(' ')
                .append(formatValue(instr.getOperand()))
                .append(" to ")
                .append(formatType(instr.getType()));
    }


    private void printPhiInstr(StringBuilder sb, PhiInstr instr) {
        printResultName(sb, instr);

        sb.append("phi ")
                .append(formatType(instr.getType()))
                .append(' ');

        for (int i = 0; i < instr.getIncomingCount(); i++) {
            if (i > 0) {
                sb.append(", ");
            }

            sb.append("[ ")
                    .append(formatValue(instr.getIncomingValue(i)))
                    .append(", ")
                    .append(formatValue(instr.getIncomingBlock(i)))
                    .append(" ]");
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
        if (value instanceof Const) { // 初始化器 或 常量
            return value.toString();
        }
        if (value instanceof GlobalVar || value instanceof Function) {
            return formatGlobalName(value);
        }
        return "%" + requireName(value);
    }

    private String formatGlobalName(Value value) {
        String name = requireName(value);
        // SysY 标识符不能包含点，且编译器生成的全局对象不使用 .sysy. 前缀。
        if ((value instanceof GlobalVar && !name.startsWith("."))
                || (value instanceof Function function && !function.isDeclare() && !name.equals("main"))) {
            return "@.sysy." + name;
        }
        return "@" + name;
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
