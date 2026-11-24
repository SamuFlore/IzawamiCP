package backend.mips.printer;

import backend.mips.MipsModule;
import backend.mips.data.MipsAlign;
import backend.mips.data.MipsByte;
import backend.mips.data.MipsDataItem;
import backend.mips.data.MipsDataLabel;
import backend.mips.data.MipsSpace;
import backend.mips.data.MipsWord;
import backend.mips.instruction.MipsComment;
import backend.mips.instruction.MipsGlobal;
import backend.mips.instruction.MipsInstruction;
import backend.mips.instruction.MipsLabel;
import backend.mips.instruction.MipsTextItem;
import backend.mips.operand.MipsAddr;
import backend.mips.operand.MipsImm;
import backend.mips.operand.MipsLabelOp;
import backend.mips.operand.MipsOperand;
import backend.mips.operand.MipsReg;

import java.util.List;

public class MipsPrinter {
    public String print(MipsModule module) {
        StringBuilder sb = new StringBuilder();

        // Data 段
        sb.append(".data\n");
        for (MipsDataItem item : module.getDataItems()) {
            printDataItem(sb, item);
        }

        // Text 段
        sb.append("\n.text\n");
        for (MipsTextItem item : module.getTextItems()) {
            printTextItem(sb, item);
        }

        return sb.toString();
    }

    // HELPER //
    // data section
    private void printDataItem(StringBuilder sb, MipsDataItem item) {
        if (item instanceof MipsDataLabel label) {
            sb.append(label.getName()).append(":\n");
        }
        else if (item instanceof MipsAlign align) {
            sb.append("\t.align ")
                    .append(align.getPower())
                    .append('\n');
        }
        else if (item instanceof MipsSpace space) {
            sb.append("\t.space ")
                    .append(space.getSize())
                    .append('\n');
        }
        else if (item instanceof MipsWord word) {
            sb.append("\t.word ");
            int[] values = word.getValues();
            for (int i = 0; i < values.length; i++) {
                if (i > 0) { sb.append(", "); }
                sb.append(values[i]);
            }
            sb.append('\n');
        }
        else if (item instanceof MipsByte bytes) {
            sb.append("\t.byte ");
            byte[] values = bytes.getValues();
            for (int i = 0; i < values.length; i++) {
                if (i > 0) { sb.append(", "); }
                sb.append(values[i] & 0xFF); // 去符号
            }
            sb.append('\n');
        }
    }

    // text section
    private void printTextItem(StringBuilder sb, MipsTextItem item) {
        if (item instanceof MipsLabel label) {
            sb.append(label.getName()).append(":\n");
        }
        else if (item instanceof MipsGlobal global) {
            sb.append(".globl ")
                    .append(global.getName())
                    .append('\n');
        }
        else if (item instanceof MipsComment comment) {
            sb.append("# ").append(comment.getContent()).append('\n');
        }
        else if (item instanceof MipsInstruction instr) {
            printInstruction(sb, instr);
        }
    }

    // mips 指令
    private void printInstruction(StringBuilder sb, MipsInstruction instr) {
        sb.append('\t').append(instr.getOpcode().getName());

        List<MipsOperand> operands = instr.getOperands();

        if (!operands.isEmpty()) {
            sb.append(' ');
        }

        for (int i = 0; i < operands.size(); i++) {
            if (i > 0) { sb.append(", "); }
            sb.append(formatOperand(operands.get(i)));
        }
        sb.append('\n');
    }

    /**
     * 将操作数转换为 MIPS 汇编格式。
     */
    private String formatOperand(MipsOperand operand) {
        if (operand instanceof MipsReg reg) {
            return reg.getName();
        }
        else if (operand instanceof MipsImm imm) {
            return Integer.toString(imm.getValue());
        }
        else if (operand instanceof MipsLabelOp label) {
            return label.getName();
        }
        else if (operand instanceof MipsAddr addr) {
            return addr.getOffset()
                    + "(" + addr.getBase().getName() + ")";
        }

        throw new IllegalStateException(
                "Unsupported operand type: " + operand.getClass()
        );
    }
}
