package backend.mips.lower;

import backend.mips.MipsModule;
import backend.mips.data.*;
import backend.mips.layout.TypeLayout;
import midend.ir.global.GlobalVar;
import midend.ir.type.ArrayType;
import midend.ir.type.IRType;
import midend.ir.type.IRTypes;
import midend.ir.value.*;

/**
 * .data 区全局变量
 */
public class MipsGlobalGenerator {
    private MipsModule module;
    private TypeLayout typeLayout;

    public MipsGlobalGenerator(MipsModule module, TypeLayout typeLayout) {
        this.module = module;
        this.typeLayout = typeLayout;
    }

    public void generate(GlobalVar global) {
        IRType type = global.getValueType();
        // 对齐
        if (typeLayout.alignof(type) == 4) {
            module.addData(new MipsAlign(2));
        }

        module.addData(new MipsDataLabel(MipsLabelGenerator.genGlobalLabel(global)));

        genInitializer(global.getInitializer());
    }

    private void genInitializer(Const initializer) {
        if (initializer instanceof ConstInt integer) {
            genInteger(integer);
        }
        else if (initializer instanceof ConstZero zero) {
            genZero(typeLayout.sizeof(zero.getType()));
        }
        else if (initializer instanceof ConstString string) {
            module.addData(new MipsByte(string.getBytes()));
        }
        else if (initializer instanceof ConstArray array) {
            for (Const elem : array.getElements()) {
                genInitializer(elem);
            }
            // 如果初始化器没有列出全部元素则补 0
            ArrayType type = (ArrayType) array.getType();
            long remaining = type.getLen() - array.getElements().size();
            genZero(remaining * typeLayout.sizeof(type.getElemType()));
        }
        else {
            throw new UnsupportedOperationException(
                    "Unsupported global initializer: " + initializer.getClass()
            );
        }
    }

    /**
     * 整数初始化
     */
    private void genInteger(ConstInt integer) {
        int value = (int) integer.getValue();

        if (integer.getType().equals(IRTypes.I32)) {
            module.addData(new MipsWord(value));
        }
        else {
            module.addData(new MipsByte((byte) value));
        }
    }

    /**
     * 零初始化
     */
    private void genZero(long size) {
        if (size > 0) {
            module.addData(new MipsSpace(Math.toIntExact(size)));
        }
    }

}
