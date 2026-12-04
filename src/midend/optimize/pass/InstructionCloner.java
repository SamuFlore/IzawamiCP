
package midend.optimize.pass;

import midend.ir.instruction.*;
import midend.ir.type.IntegerType;

class InstructionCloner {

    static Instruction copy(Instruction instr, String name) {
        if (instr instanceof BinaryInstr binary) {
            return new BinaryInstr(binary.getOp(), binary.getOperand1(), binary.getOperand2(), name);
        }

        if (instr instanceof ICmpInstr cmp) {
            return new ICmpInstr(cmp.getPredicate(), cmp.getOperand1(), cmp.getOperand2(), name);
        }

        if (instr instanceof CastInstr cast) {
            return new CastInstr(cast.getOp(), cast.getOperand(), (IntegerType) cast.getType(), name);
        }

        if (instr instanceof GEPInstr gep) {
            return new GEPInstr(gep.getPointer(), gep.getIndices(), name);
        }

        if (instr instanceof LoadInstr load) {
            return new LoadInstr(load.getPointer(), name);
        }

        if (instr instanceof StoreInstr store) {
            return new StoreInstr(store.getValue(), store.getPointer());
        }

        if (instr instanceof CallInstr call) {
            return new CallInstr(call.getCallee(), call.getRArgs(), name);
        }

        throw new UnsupportedOperationException(instr.getOpcode());
    }
}
