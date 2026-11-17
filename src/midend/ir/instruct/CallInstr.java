package midend.ir.instruct;

import midend.ir.function.Function;
import midend.ir.value.Value;

import java.util.List;

/**
 * [(IRTYPE)NAME = ] call IRTYPE @func(RealARGS)
 */
public class CallInstr extends Instruction {
    public CallInstr(Function callee, List<Value> rArgs, String name) {
        super(callee.getFuncType().getRetType(), name, createOperands(callee, rArgs));
    }

    private static Value[] createOperands(Function callee, List<Value> args) {
        Value[] operands = new Value[args.size() + 1];
        operands[0] = callee;

        for (int i = 0; i < args.size(); i++) {
            operands[i + 1] = args.get(i);
        }
        return operands;
    }

    public Function getCallee() {
        return (Function) getOperands().get(0);
    }

    public List<Value> getRArgs() {
        return getOperands().subList(1, getOperands().size());
    }

    @Override
    public String getOpcode() {
        return "call";
    }
}


