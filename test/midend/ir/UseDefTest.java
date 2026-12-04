
package midend.ir;

import midend.ir.instruction.*;
import midend.ir.type.IRTypes;
import midend.ir.value.ConstInt;

import org.junit.Test;

import static org.junit.Assert.*;

public class UseDefTest {

    @Test
    public void testReplaceAllUses() {
        BasicBlock block = new BasicBlock("entry");

        BinaryInstr def = new BinaryInstr(
                BinaryOp.ADD,
                new ConstInt(IRTypes.I32, 2),
                new ConstInt(IRTypes.I32, 3),
                "t1"
        );

        BinaryInstr user = new BinaryInstr(
                BinaryOp.MUL,
                def,
                def,
                "t2"
        );

        block.addInstr(def);
        block.addInstr(user);

        // 同一条指令中的两个 Use
        assertEquals(2, def.getUses().size());

        ConstInt replacement =
                new ConstInt(IRTypes.I32, 5);

        def.replaceAllUsesWith(replacement);

        assertSame(replacement, user.getOperand1());
        assertSame(replacement, user.getOperand2());

        assertFalse(def.hasUses());
        assertEquals(2, replacement.getUses().size());

        def.eraseFromParent();

        assertEquals(1, block.getInstructions().size());
        assertNull(def.getParent());

        user.eraseFromParent();

        // 删除 user 后，常量的 Use 也应当消失
        assertFalse(replacement.hasUses());
    }

    @Test
    public void testBranchOperandReplacement() {
        BasicBlock entry = new BasicBlock("entry");
        BasicBlock trueBlock = new BasicBlock("true");
        BasicBlock falseBlock = new BasicBlock("false");

        ConstInt cond = new ConstInt(IRTypes.I1, 1);

        BranchInstr branch =
                new BranchInstr(cond, trueBlock, falseBlock);

        entry.addInstr(branch);

        ConstInt replacement =
                new ConstInt(IRTypes.I1, 0);

        cond.replaceAllUsesWith(replacement);

        assertSame(replacement, branch.getCond());
        assertFalse(cond.hasUses());
        assertEquals(1, replacement.getUses().size());

        assertSame(trueBlock, branch.getTrueBlock());
        assertSame(falseBlock, branch.getFalseBlock());
    }
}
