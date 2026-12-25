package midend.generator;

import frontend.semantic.SemanticModel;
import midend.builder.IRBuilder;
import midend.generator.binding.IRBindingTable;
import midend.ir.BasicBlock;
import midend.ir.IRModule;
import midend.runtime.RuntimeLib;



public class IRGenContext {
    private SemanticModel semanticModel;
    private IRBindingTable bindingTable;
    private IRModule module;
    private IRBuilder builder;
    private RuntimeLib runtime;
    private ConstExprEvaluator constEvaluator;
    private int blockCounter;
    private IRScalarOps scalarOps;
    private ControlFlowBuilder flow;

    public IRGenContext(SemanticModel semanticModel) {
        this.semanticModel = semanticModel;
        this.bindingTable = new IRBindingTable();
        this.module = new IRModule();
        this.builder = new IRBuilder();
        this.scalarOps = new IRScalarOps(builder);
        this.runtime = new RuntimeLib(module);
        this.flow = new ControlFlowBuilder(this);
        this.constEvaluator = new ConstExprEvaluator(semanticModel);
        this.blockCounter = 0;
    }

    public BasicBlock newBlock(String prefix) {
        return builder.createBlock(prefix + "." + blockCounter++);
    }

    public IRBuilder getBuilder() {
        return builder;
    }

    public SemanticModel getSemanticModel() {
        return semanticModel;
    }

    public IRBindingTable getBindingTable() {
        return bindingTable;
    }

    public RuntimeLib getRuntime() {
        return runtime;
    }

    public IRModule getModule() {
        return module;
    }

    public ConstExprEvaluator getConstEvaluator() {
        return constEvaluator;
    }

    public IRScalarOps getScalarOps() {
        return scalarOps;
    }

    public ControlFlowBuilder getFlow() {
        return flow;
    }
}
