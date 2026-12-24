package midend.generator;

import frontend.ast.Node;
import frontend.ast.decl.*;
import frontend.ast.exp.ConstExp;
import frontend.ast.exp.Exp;
import frontend.ast.token.TokenNode;
import frontend.lexer.TokenType;
import frontend.semantic.SemanticModel;
import frontend.semantic.symbol.Symbol;
import midend.builder.IRBuilder;
import midend.generator.binding.IRBinding;
import midend.generator.binding.IRBindingTable;
import midend.ir.BasicBlock;
import midend.ir.GlobalVar;
import midend.ir.IRModule;
import midend.ir.instruction.BinaryOp;
import midend.ir.instruction.ICmpPredicate;
import midend.ir.instruction.PhiInstr;
import midend.ir.type.ArrayType;
import midend.ir.type.IRType;
import midend.ir.type.IRTypes;
import midend.ir.type.IntegerType;
import midend.ir.value.*;
import midend.runtime.RuntimeLib;
import static midend.generator.ASTUtils.findChild;

import java.util.List;

public class DeclGenerator {
    private static final int ZERO_STORES_PER_ITERATION = 32;
    private static final int ZERO_LOOP_THRESHOLD = 256;
    private final IRGenContext context;
    private ExprGenerator expr;
    private IRBuilder builder;
    private SemanticModel semanticModel;
    private IRBindingTable bindingTable;
    private IRModule module;
    private ConstExprEvaluator constEvaluator;
    private int staticCounter;

    public DeclGenerator(IRGenContext context, ExprGenerator expr) {
        this.context = context;
        this.expr = expr;
        this.builder = context.getBuilder();
        this.semanticModel = context.getSemanticModel();
        this.bindingTable = context.getBindingTable();
        this.module = context.getModule();
        this.constEvaluator = context.getConstEvaluator();
        this.staticCounter = 0;
    }


    /**
     * Decl → ConstDecl | VarDecl
     */
    public void genGlobalDecl(Decl decl) {
        Node child = decl.getChildren().get(0);

        if (child instanceof VarDecl varDecl) {
            // [ 'static' ] BType VarDef { ',' VarDef } ';'
            for (Node node : varDecl.getChildren()) {
                if (node instanceof VarDef varDef) {
                    genGlobalVarDef(varDef);
                }
            }
        }
        else if (child instanceof ConstDecl constDecl) {
            // ConstDecl → 'const' BType ConstDef { ',' ConstDef } ';'
            for (Node node : constDecl.getChildren()) {
                if (node instanceof ConstDef constDef) {
                    genGlobalConstDef(constDef);
                }
            }
        }
    }

    /**
     * VarDef → Ident [ '[' ConstExp ']' ] | Ident [ '[' ConstExp ']' ] '=' InitVal
     */
    private void genGlobalVarDef(VarDef varDef) {
        Symbol symbol = semanticModel.getSymbol(varDef);
        IRType type = genDeclType(symbol, varDef);
        InitVal initVal = findChild(varDef, InitVal.class);

        Const initializer;

        if (initVal == null) {
            initializer = new ConstZero(type);
        }
        else {
            initializer = constEvaluator.evalInitVal(initVal, type);
        }

        GlobalVar global = new GlobalVar(symbol.getName(), type, initializer, false);
        module.addGlobalVar(global);

        bindingTable.bind(symbol, new IRBinding.VariableBinding(global, IRBinding.StorageKind.GLOBAL));
    }

    /**
     * ConstDef → Ident [ '[' ConstExp ']' ] '=' ConstInitVal
     */
    private void genGlobalConstDef(ConstDef constDef) {
        Symbol symbol = semanticModel.getSymbol(constDef);
        IRType type = genDeclType(symbol, constDef);

        ConstInitVal initVal = findChild(constDef, ConstInitVal.class);

        Const initializer = constEvaluator.evalConstInitVal(initVal, type);

        GlobalVar global = new GlobalVar(symbol.getName(), type, initializer, true);

        module.addGlobalVar(global);

        bindingTable.bind(symbol, new IRBinding.VariableBinding(global, IRBinding.StorageKind.GLOBAL));
        constEvaluator.bind(symbol, initializer);
    }

    /**
     * Decl → ConstDecl | VarDecl
     */
    public void genDecl(Decl decl) {
        Node child = decl.getChildren().get(0);
        if (child instanceof VarDecl varDecl) {
            genVarDecl(varDecl);
        }
        else if (child instanceof ConstDecl constDecl) {
            genConstDecl(constDecl);
        }
    }

    /**
     * VarDecl → [ 'static' ] BType VarDef { ',' VarDef } ';'
     */
    private void genVarDecl(VarDecl varDecl) {
        for (Node child : varDecl.getChildren()) {
            if (child instanceof VarDef varDef) { // 类型已保存在 Symbol 中
                genVarDef(varDef);
            }
        }
    }


    /**
     * VarDef → Ident [ '[' ConstExp ']' ] | Ident [ '[' ConstExp ']' ] '=' InitVal
     */
    private void genVarDef(VarDef varDef) {
        Symbol symbol = semanticModel.getSymbol(varDef);

        if (symbol.isStatic()) {
            genStaticVarDef(varDef, symbol);
            return;
        }

        IRType type = genDeclType(symbol, varDef);

        Value ptr = builder.buildAlloca(type);

        bindingTable.bind(
                symbol,
                new IRBinding.VariableBinding(
                        ptr,
                        IRBinding.StorageKind.LOCAL
                )
        );

        InitVal initVal = findChild(varDef, InitVal.class);

        if (initVal == null) {
            return;
        }

        if (type instanceof ArrayType arrayType) {
            genLocalArrayInit(ptr, arrayType, initVal);
            return;
        }

        Exp exp = (Exp) initVal.getChildren().get(0);
        Value value = expr.convertInteger(expr.genExp(exp), (IntegerType) type);
        builder.buildStore(value, ptr);
    }

    /**
     * ConstDecl → 'const' BType ConstDef { ',' ConstDef } ';'
     */
    private void genConstDecl(ConstDecl constDecl) {
        for (Node child : constDecl.getChildren()) {
            if (child instanceof ConstDef constDef) {
                genConstDef(constDef);
            }
        }
    }

    /**
     * ConstDef → Ident [ '[' ConstExp ']' ] '=' ConstInitVal
     */
    private void genConstDef(ConstDef constDef) {
        Symbol symbol = semanticModel.getSymbol(constDef);
        IRType type = genDeclType(symbol, constDef);

        ConstInitVal initVal = findChild(constDef, ConstInitVal.class);

        Const initializer = constEvaluator.evalConstInitVal(initVal, type);

        Value ptr = builder.buildAlloca(type);

        bindingTable.bind(symbol, new IRBinding.VariableBinding(ptr, IRBinding.StorageKind.LOCAL));

        if (type instanceof ArrayType) {
            storeConstArray(ptr, initializer);
        }
        else {
            builder.buildStore(initializer, ptr);
        }
        constEvaluator.bind(symbol, initializer);
    }

    private void genStaticVarDef(VarDef varDef, Symbol symbol) {
        IRType type = genDeclType(symbol, varDef);

        InitVal initVal = findChild(varDef, InitVal.class);

        Const initializer;

        if (initVal == null) {
            initializer = new ConstZero(type);
        }
        else {
            initializer = constEvaluator.evalInitVal(initVal, type);
        }

        String name = ".static." + staticCounter + "." + symbol.getName();
        staticCounter++;

        // static 变量在全局作用域
        GlobalVar global = new GlobalVar(name, type, initializer, false);
        module.addGlobalVar(global);

        bindingTable.bind(symbol, new IRBinding.VariableBinding(global, IRBinding.StorageKind.STATIC_LOCAL));
    }

    // HELPER //
    /**
     * @param symbol 符号表记录
     * @param def AST Def 节点
     * @return IR 类型
     */
    private IRType genDeclType(Symbol symbol, Node def) {
        boolean array = switch (symbol.getValType()) {
            case INT_ARRAY, CHAR_ARRAY -> true;
            case INT, CHAR -> false;
            default -> throw new UnsupportedOperationException(
                    "Invalid declaration type"
            );
        };

        IntegerType elementType = switch (symbol.getValType()) {
            case INT, INT_ARRAY -> IRTypes.I32;
            case CHAR, CHAR_ARRAY -> IRTypes.I8;
            default -> throw new UnsupportedOperationException(
                    "Invalid declaration type"
            );
        };

        if (!array) {
            return elementType;
        }

        ConstExp lenExp = findChild(def, ConstExp.class);
        long len = constEvaluator.evalConstExp(lenExp).getValue();

        return new ArrayType(len, elementType);
    }

    private void genLocalArrayInit(Value ptr, ArrayType type, InitVal initVal) {
        IntegerType elementType = (IntegerType) type.getElemType();
        long index = 0;

        for (Node child : initVal.getChildren()) {
            if (child instanceof Exp exp) {
                Value value = expr.convertInteger(expr.genExp(exp), elementType);

                Value elementPtr = expr.genArrayElementAddr(ptr, new ConstInt(IRTypes.I32, index));
                builder.buildStore(value, elementPtr);
                index++;
            }
            else if (child instanceof TokenNode tokenNode && tokenNode.getToken().getType() == TokenType.STRCON) {
                Const initializer = constEvaluator.evalInitVal(initVal, type);
                storeConstArray(ptr, initializer);
                return;
            }
        }

        zeroArrayTail(ptr, elementType, index, type.getLen());
    }

    private void storeConstArray(Value ptr, Const initializer) {
        if (initializer instanceof ConstArray array) {
            List<Const> elements = array.getElements();
            int explicit = elements.size();
            while (explicit > 0 && elements.get(explicit - 1) instanceof ConstInt value
                    && value.getValue() == 0) {
                explicit--;
            }

            for (int i = 0; i < explicit; i++) {
                Value elementPtr = expr.genArrayElementAddr(ptr, new ConstInt(IRTypes.I32, i));

                builder.buildStore(elements.get(i), elementPtr);
            }
            IntegerType elementType = (IntegerType) ((ArrayType) array.getType()).getElemType();
            zeroArrayTail(ptr, elementType, explicit, elements.size());

            return;
        }

        if (initializer instanceof ConstString string) {
            byte[] bytes = string.getBytes();

            for (int i = 0; i < bytes.length; i++) {
                Value elementPtr = expr.genArrayElementAddr(ptr, new ConstInt(IRTypes.I32, i));

                builder.buildStore(new ConstInt(IRTypes.I8, bytes[i] & 0xFF), elementPtr);
            }

            return;
        }

        throw new IllegalStateException(
                "Expected array constant"
        );
    }

    private void zeroArrayTail(Value array, IntegerType type, long start, long end) {
        ConstInt zero = new ConstInt(type, 0);
        if (end - start < ZERO_LOOP_THRESHOLD) {
            for (long index = start; index < end; index++) {
                builder.buildStore(zero, expr.genArrayElementAddr(array, new ConstInt(IRTypes.I32, index)));
            }
            return;
        }

        // 小尾部仍用直接存储，大段补零用固定大小的循环体。
        long remaining = end - start;
        long groups = remaining / ZERO_STORES_PER_ITERATION;
        long limit = start + groups * ZERO_STORES_PER_ITERATION;
        for (long index = limit; index < end; index++) {
            builder.buildStore(zero, expr.genArrayElementAddr(array, new ConstInt(IRTypes.I32, index)));
        }

        Value first = expr.genArrayElementAddr(array, new ConstInt(IRTypes.I32, start));
        BasicBlock entry = builder.getCurBlock();
        BasicBlock loop = context.newBlock("array.zero");
        BasicBlock done = context.newBlock("array.zero.end");
        builder.buildBr(loop);
        builder.setInsertPoint(loop);

        PhiInstr cursor = builder.buildPhi(first.getType());
        PhiInstr count = builder.buildPhi(IRTypes.I32);
        cursor.addIncoming(first, entry);
        count.addIncoming(new ConstInt(IRTypes.I32, groups), entry);
        for (int offset = 0; offset < ZERO_STORES_PER_ITERATION; offset++) {
            Value element = offset == 0 ? cursor
                    : builder.buildGEP(cursor, List.of(new ConstInt(IRTypes.I32, offset)));
            builder.buildStore(zero, element);
        }

        Value next = builder.buildGEP(cursor, List.of(new ConstInt(IRTypes.I32, ZERO_STORES_PER_ITERATION)));
        Value left = builder.buildBinary(BinaryOp.SUB, count, new ConstInt(IRTypes.I32, 1));
        Value more = builder.buildICmp(ICmpPredicate.NE, left, new ConstInt(IRTypes.I32, 0));
        cursor.addIncoming(next, loop);
        count.addIncoming(left, loop);
        builder.buildBr(more, loop, done);
        builder.setInsertPoint(done);
    }

}
