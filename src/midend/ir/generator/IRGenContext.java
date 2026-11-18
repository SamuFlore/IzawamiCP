package midend.ir.generator;

import frontend.semantic.SemanticModel;
import midend.ir.binding.IRBindingTable;
import midend.ir.block.BasicBlock;
import midend.ir.builder.IRBuilder;
import midend.ir.constant.ConstExprEvaluator;
import midend.ir.module.IRModule;
import midend.ir.runtime.RuntimeLib;

import java.util.ArrayDeque;
import java.util.Deque;

public class IRGenContext {
    private SemanticModel semanticModel;
    private IRBindingTable bindingTable;
    private IRModule module;
    private IRBuilder builder;
    private RuntimeLib runtime;
    private ConstExprEvaluator constEvaluator;
    private int blockCounter;

    public IRGenContext(SemanticModel semanticModel) {
        this.semanticModel = semanticModel;
        this.bindingTable = new IRBindingTable();
        this.module = new IRModule();
        this.builder = new IRBuilder();
        this.runtime = new RuntimeLib(module);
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
}
