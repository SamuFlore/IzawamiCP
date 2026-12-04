package midend.ir.value;

import midend.ir.instruction.Instruction;

/**
 * 记录一个 IR Value 的使用位置
 * @param user 使用该 Value 的指令
 * @param operandIndex 操作数下标
 */
public record Use(Instruction user, int operandIndex) {
}
