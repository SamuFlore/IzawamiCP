package midend.ir.generator;

import frontend.ast.Node;
import frontend.ast.block.Block;
import frontend.ast.func.FuncDef;
import frontend.ast.func.FuncFParam;
import frontend.ast.func.FuncFParams;
import frontend.ast.func.MainFuncDef;
import frontend.semantic.SemanticModel;
import frontend.semantic.Symbol;
import frontend.semantic.ValueType;
import midend.ir.binding.IRBinding;
import midend.ir.binding.IRBindingTable;
import midend.ir.block.BasicBlock;
import midend.ir.builder.IRBuilder;
import midend.ir.function.Function;
import midend.ir.module.IRModule;
import midend.ir.runtime.RuntimeLib;
import midend.ir.type.FunctionType;
import midend.ir.type.IRType;
import midend.ir.type.IRTypes;
import midend.ir.type.PointerType;
import midend.ir.value.Value;

import java.util.ArrayList;
import java.util.List;

import static midend.ir.generator.ASTUtils.findChild;

public class FuncGenerator {
    private IRGenContext context;
    private StmtGenerator stmt;
    private IRBuilder builder;
    private SemanticModel semanticModel;
    private IRBindingTable bindingTable;
    private IRModule module;

    public FuncGenerator(IRGenContext context, StmtGenerator stmt) {
        this.context = context;
        this.stmt = stmt;
        this.builder = context.getBuilder();
        this.semanticModel = context.getSemanticModel();
        this.bindingTable = context.getBindingTable();
        this.module = context.getModule();
    }


    /**
     * MainFuncDef -> int main() Block
     */
    public void genMain(MainFuncDef main) {
        Function function = new Function("main", new FunctionType(IRTypes.I32, List.of()));
        module.addFunc(function);
        genFunctionBody(function, null, findChild(main, Block.class));
    }

    /**
     * FuncDef → FuncType Ident '(' [FuncFParams] ')' Block
     */
    public void genFuncDef(FuncDef funcDef) {
        Symbol symbol = semanticModel.getSymbol(funcDef);
        Function function = bindingTable.getFunction(symbol).function();

        FuncFParams params = findChild(funcDef, FuncFParams.class);
        Block block = findChild(funcDef, Block.class);

        genFunctionBody(function, params, block);
    }

    // HELPER //
    private void genFunctionBody(Function func, FuncFParams params, Block body) {
        builder.setCurFunc(func);
        BasicBlock entry = builder.createBlock("entry");
        builder.setInsertPoint(entry);

        if (params != null) {
            int index = 0;
            for (Node child : params.getChildren()) {
                if (child instanceof FuncFParam param) {
                    bindParameter(param, func.getArgs().get(index));
                    index++;
                }
            }
        }
        stmt.genBlock(body);

        if (!builder.getCurBlock().isTerminated()) {
            if (func.getFuncType().getRetType().equals(IRTypes.VOID)) {
                builder.buildRet();
            }
            else {
                throw new IllegalStateException(
                        "Non-void function has no return: " + func.getName()
                );
            }
        }
    }

    /**
     * FuncDef → FuncType Ident '(' [FuncFParams] ')' Block
     */
    public void declareFunc(FuncDef funcDef) {
        Symbol symbol = semanticModel.getSymbol(funcDef);
        IRType retType = toFunctionIRType(symbol.getValType());
        List<IRType> paramTypes = new ArrayList<>();

        for (ValueType type : symbol.getParameterType()) {
            paramTypes.add(toFunctionIRType(type));
        }

        Function function = new Function(symbol.getName(), new FunctionType(retType, paramTypes));
        module.addFunc(function);
        bindingTable.bind(symbol, new IRBinding.FunctionBinding(function));
    }

    /**
     * 函数类型 int char void 和它们的指针类型
     */
    private IRType toFunctionIRType(ValueType type) {
        return switch (type) {
            case INT -> IRTypes.I32;
            case CHAR -> IRTypes.I8;
            case VOID -> IRTypes.VOID;
            case INT_ARRAY -> new PointerType(IRTypes.I32);
            case CHAR_ARRAY -> new PointerType(IRTypes.I8);
            default -> throw new IllegalArgumentException(
                    "Invalid function type: " + type
            );
        };
    }

    private void bindParameter(FuncFParam param, Value arg) {
        Symbol symbol = semanticModel.getSymbol(param);

        boolean isArray = switch (symbol.getValType()) {
            case INT_ARRAY, CHAR_ARRAY -> true;
            case INT, CHAR -> false;
            default -> throw new IllegalArgumentException(
                    "Invalid parameter type"
            );
        };

        if (isArray) {
            // 数组形参本身已经是首元素指针
            bindingTable.bind(symbol, new IRBinding.VariableBinding(arg, IRBinding.StorageKind.ARRAY_PARAMETER));
        }
        else {
            // 标量形参需要一个可写的局部存储空间
            Value ptr = builder.buildAlloca(arg.getType());
            builder.buildStore(arg, ptr);

            bindingTable.bind(symbol, new IRBinding.VariableBinding(ptr, IRBinding.StorageKind.SCALAR_PARAMETER));
        }
    }
}
