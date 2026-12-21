package midend.generator;

import frontend.ast.Node;
import frontend.ast.decl.BType;
import frontend.ast.exp.*;
import frontend.ast.exp.Number;
import frontend.ast.token.TokenNode;
import frontend.lexer.Token;
import frontend.lexer.TokenType;
import frontend.semantic.SemanticModel;
import frontend.semantic.symbol.Symbol;
import midend.builder.IRBuilder;
import midend.generator.binding.IRBinding;
import midend.generator.binding.IRBindingTable;
import midend.ir.BasicBlock;
import midend.ir.Function;
import midend.ir.instruction.BinaryOp;
import midend.ir.instruction.CastOp;
import midend.ir.instruction.ICmpPredicate;
import midend.ir.type.*;
import midend.ir.value.ConstInt;
import midend.ir.value.Value;
import midend.runtime.RuntimeLib;
import static midend.generator.ASTUtils.findChild;

import java.util.ArrayList;
import java.util.List;

public class ExprGenerator {
    private IRGenContext context;
    private IRBuilder builder;
    private SemanticModel semanticModel;
    private IRBindingTable bindingTable;
    private RuntimeLib runtime;

    public ExprGenerator(IRGenContext context) {
        this.context = context;
        this.builder = context.getBuilder();
        this.semanticModel = context.getSemanticModel();
        this.bindingTable = context.getBindingTable();
        this.runtime = context.getRuntime();
    }


    // 表达式 //
    /**
     * Exp → AddExp
     */
    public Value genExp(Exp exp) {
        return genAddExp((AddExp) exp.getChildren().get(0));
    }

    /**
     * AddExp → MulExp | AddExp ('+' | '−') MulExp
     */
    private Value genAddExp(AddExp exp) {
        List<Node> children = exp.getChildren();

        if (children.size() == 1) {
            return genMulExp((MulExp) children.get(0));
        }
        Value left = genAddExp((AddExp) children.get(0));
        Token op = ((TokenNode) children.get(1)).getToken();
        Value right = genMulExp((MulExp) children.get(2));

        BinaryOp binaryOp = op.getType() == TokenType.PLUS ? BinaryOp.ADD : BinaryOp.SUB;

        return builder.buildBinary(binaryOp, left, right);
    }

    /**
     * MulExp → UnaryExp | MulExp ('*' | '/' | '%') UnaryExp
     */
    private Value genMulExp(MulExp exp) {
        List<Node> children = exp.getChildren();

        if (children.size() == 1) {
            return genUnaryExp((UnaryExp) children.get(0));
        }

        Value left = genMulExp((MulExp) children.get(0));
        Token op = ((TokenNode) children.get(1)).getToken();
        Value right = genUnaryExp((UnaryExp) children.get(2));

        boolean isChar = left.getType().equals(IRTypes.I8); // char 无符号，int 有符号
        BinaryOp binaryOp = switch (op.getType()) {
            case MULT -> BinaryOp.MUL;
            case DIV -> isChar ? BinaryOp.UDIV : BinaryOp.SDIV;
            case MOD -> isChar ? BinaryOp.UREM : BinaryOp.SREM;
            default -> throw new UnsupportedOperationException();
        };
        return builder.buildBinary(binaryOp, left, right);
    }

    /**
     * UnaryExp → PrimaryExp | Ident '(' [FuncRParams] ')' | UnaryOp UnaryExp | '(' BType ')' UnaryExp
     */
    private Value genUnaryExp(UnaryExp exp) {
        List<Node> children = exp.getChildren();
        Node first = children.get(0);
        // PrimaryExp
        if (first instanceof PrimaryExp primary) {
            return genPrimaryExp(primary);
        }

        // Ident '(' [FuncRParams] ')'
        if (first instanceof TokenNode tokenNode
                && tokenNode.getToken().getType() == TokenType.IDENFR) {
            return genCall(exp);
        }

        // UnaryOp UnaryExp
        if (first instanceof UnaryOp unaryOp) {
            Value operand = genUnaryExp((UnaryExp) children.get(1));
            return genUnaryOp(unaryOp, operand);
        }

        // '(' BType ')' UnaryExp
        if (first instanceof TokenNode tokenNode && tokenNode.getToken().getType() == TokenType.LPARENT) {
            BType type = (BType) children.get(1);
            Value operand = genUnaryExp((UnaryExp) children.get(3));
            return genCast(type, operand);
        }
        throw new IllegalStateException(
                "Unsupported UnaryExp structure"
        );
    }

    /**
     * UnaryOp → '+' | '−' | '!'
     */
    private Value genUnaryOp(UnaryOp op, Value operand) {
        Token token = ((TokenNode) op.getChildren().get(0)).getToken();
        ConstInt ZERO = new ConstInt((IntegerType) operand.getType(), 0);

        return switch (token.getType()) {
            case PLUS -> operand;
            case MINU -> builder.buildBinary(BinaryOp.SUB, ZERO, operand);
            case NOT -> {
                // !x 等价于 x == 0
                Value res = builder.buildICmp(ICmpPredicate.EQ, operand, ZERO);
                yield builder.buildCast(CastOp.ZEXT, res, IRTypes.I32);
            }
            default -> throw new IllegalStateException();
        };
    }

    /**
     * PrimaryExp → '(' Exp ')' | LVal | Number
     */
    private Value genPrimaryExp(PrimaryExp exp) {
        List<Node> children = exp.getChildren();
        Node first = children.get(0);

        if (first instanceof Number number) {
            return genNumber(number);
        }
        else if (first instanceof LVal lval) {
            return genLVal(lval);
        }
        else if (children.size() == 3) {
            return genExp((Exp) children.get(1));
        }

        throw new UnsupportedOperationException();
    }

    /**
     * Number → IntConst | CharConst
     */
    public Value genNumber(Number number) {
        Token token = ((TokenNode) number.getChildren().get(0)).getToken();

        if (token.getType() == TokenType.INTCON) {
            return new ConstInt(IRTypes.I32, Long.parseLong(token.getContent()));
        }

        return new ConstInt(IRTypes.I8, decodeChar(token.getContent()));
    }

    // 类型转换 //
    private Value genCast(BType type, Value operand) {
        Token token = ((TokenNode) type.getChildren().get(0)).getToken();
        IntegerType targType = token.getType() == TokenType.INTTK ? IRTypes.I32 : IRTypes.I8;
        return convertInteger(operand, targType);
    }

    Value convertInteger(Value operand, IntegerType targType) {
        if (operand.getType().equals(targType)) {
            return operand;
        }
        CastOp op = targType.equals(IRTypes.I32) ? CastOp.ZEXT : CastOp.TRUNC;
        return builder.buildCast(op, operand, targType);
    }

    // 函数调用 //
    private Value genCall(UnaryExp unaryExp) {
        Symbol symbol = semanticModel.getSymbol(unaryExp);
        Function callee = resolveCallee(symbol);

        List<Value> rArgs = new ArrayList<>();

        FuncRParams params = findChild(unaryExp, FuncRParams.class);

        if (params != null) {
            for (Node child : params.getChildren()) {
                if (child instanceof Exp exp) {
                    rArgs.add(genExp(exp));
                }
            }
        }

        return builder.buildCall(callee, rArgs);
    }

    // 左值，数组地址 //
    public Value genLValAddr(LVal lval) {
        Symbol symbol = semanticModel.getSymbol(lval);
        Value ptr = bindingTable.getVariable(symbol).pointer();

        Exp indexExp = findChild(lval, Exp.class);

        // 普通变量，或者数组整体
        if (indexExp == null) {
            return ptr;
        }

        Value index = genExp(indexExp);

        IRType pointeeType = ((PointerType) ptr.getType()).getPointeeType();

        // 数组下标
        if (pointeeType instanceof ArrayType) {
            return genArrayElementAddr(ptr, index);
        }

        // 数组作为函数形参，指针指向第一个元素
        return builder.buildGEP(ptr, List.of(index));
    }

    private Value genLVal(LVal lval) {
        Symbol symbol = semanticModel.getSymbol(lval);
        Value ptr = genLValAddr(lval);

        boolean isArray = switch (symbol.getValType()) {
            case INT_ARRAY, CHAR_ARRAY -> true;
            default -> false;
        };

        Exp indexExp = findChild(lval, Exp.class);

        // 数组整体
        if (isArray && indexExp == null) {
            IRType pointeeType = ((PointerType) ptr.getType()).getPointeeType();

            // 实际数组
            if (pointeeType instanceof ArrayType) {
                return genArrayElementAddr(ptr, new ConstInt(IRTypes.I32, 0));
            }

            // 数组形参
            return ptr;
        }

        // 标量或数组元素
        return builder.buildLoad(ptr);
    }

    // 条件 //
    /**
     * Cond → LOrExp
     */
    public void genCond(Cond cond, BasicBlock t, BasicBlock f) {
        LOrExp exp = (LOrExp) cond.getChildren().get(0);
        genLOrBranch(exp, t, f);
    }

    /**
     * LOrExp → LAndExp | LOrExp '||' LAndExp
     */
    private void genLOrBranch(LOrExp exp, BasicBlock t, BasicBlock f) {
        List<Node> children = exp.getChildren();
        if (children.size() == 1) {
            genLAndBranch((LAndExp) children.get(0), t, f);
            return;
        }

        BasicBlock rhs = context.newBlock("lor.rhs");
        // 短路求值：左侧为真直接成功
        genLOrBranch((LOrExp) children.get(0), t, rhs);
        builder.setInsertPoint(rhs);

        genLAndBranch((LAndExp) children.get(2), t, f);
    }

    /**
     * LAndExp → EqExp | LAndExp '&&' EqExp
     */
    private void genLAndBranch(LAndExp exp, BasicBlock t, BasicBlock f) {
        List<Node> children = exp.getChildren();
        if (children.size() == 1) {
            genEqBranch((EqExp) children.get(0), t, f);
            return;
        }

        BasicBlock rhs = context.newBlock("land.rhs");

        // 短路求值：左侧为假直接失败
        genLAndBranch((LAndExp) children.get(0), rhs, f);
        builder.setInsertPoint(rhs);

        genEqBranch((EqExp) children.get(2), t, f);
    }

    /**
     * EqExp → RelExp | EqExp ('==' | '!=') RelExp
     */
    private void genEqBranch(EqExp exp, BasicBlock t, BasicBlock f) {
        Value value = genEqExp(exp);
        builder.buildBr(toI1(value), t, f);
    }

    /**
     * EqExp → RelExp | EqExp ('==' | '!=') RelExp
     */
    private Value genEqExp(EqExp exp) {
        List<Node> children = exp.getChildren();
        if (children.size() == 1) {
            return genRelExp((RelExp) children.get(0));
        }

        Value left = genEqExp((EqExp) children.get(0));
        Value right = genRelExp((RelExp) children.get(2));
        Token op = ((TokenNode) children.get(1)).getToken();

        ICmpPredicate predicate = switch (op.getType()) {
            case EQL -> ICmpPredicate.EQ;
            case NEQ  -> ICmpPredicate.NE;
            default -> throw new IllegalStateException();
        };

        Value res = builder.buildICmp(predicate, left, right);

        return builder.buildCast(CastOp.ZEXT, res, IRTypes.I32);
    }

    /**
     * RelExp → AddExp | RelExp ('<' | '>' | '<=' | '>=') AddExp
     */
    private Value genRelExp(RelExp exp) {
        List<Node> children = exp.getChildren();

        if (children.size() == 1) {
            return genAddExp((AddExp) children.get(0));
        }

        Value left = genRelExp((RelExp) children.get(0));
        Value right = genAddExp((AddExp) children.get(2));
        Token op = ((TokenNode) children.get(1)).getToken();

        boolean unsigned = left.getType().equals(IRTypes.I8);

        ICmpPredicate predicate = switch (op.getType()) {
            case LSS -> unsigned ? ICmpPredicate.ULT : ICmpPredicate.SLT;
            case GRE -> unsigned ? ICmpPredicate.UGT : ICmpPredicate.SGT;
            case LEQ -> unsigned ? ICmpPredicate.ULE : ICmpPredicate.SLE;
            case GEQ -> unsigned ? ICmpPredicate.UGE : ICmpPredicate.SGE;
            default -> throw new IllegalStateException();
        };

        Value res = builder.buildICmp(predicate, left, right);

        return builder.buildCast(CastOp.ZEXT, res, IRTypes.I32);
    }


    // HELPER //
    /**
     * 从函数调用中解析被调用函数
     */
    private Function resolveCallee(Symbol symbol) {
        IRBinding binding = bindingTable.get(symbol);

        if (binding instanceof IRBinding.FunctionBinding function) {
            return function.function();
        }

        // 内建函数
        return switch (symbol.getName()) {
            case "get_int" -> runtime.getGetInt();
            case "get_char" -> runtime.getGetChar();
            case "get_string" -> runtime.getGetStr();
            case "put_int" -> runtime.getPutInt();
            case "put_char" -> runtime.getPutChar();
            case "put_string" -> runtime.getPutStr();

            default -> throw new IllegalStateException(
                    "Unbound function: " + symbol.getName()
            );
        };
    }

    public Value genArrayElementAddr(Value arrayPtr, Value index) {
        return builder.buildGEP(arrayPtr, List.of(new ConstInt(IRTypes.I32, 0), index));
    }

    private int decodeChar(String content) {
        if (content.charAt(1) != '\\') {
            return content.charAt(1);
        }

        return switch (content.charAt(2)) {
            case 'n' -> '\n';
            case 't' -> '\t';
            case 'r' -> '\r';
            case '0' -> '\0';
            case '\\' -> '\\';
            case '\'' -> '\'';
            default -> throw new IllegalStateException();
        };
    }

    /**
     * 将 value 转为 I1
     */
    private Value toI1(Value value) {
        if (value.getType().equals(IRTypes.I1)) {
            return value;
        }

        IntegerType type = (IntegerType) value.getType();

        return builder.buildICmp(ICmpPredicate.NE, value, new ConstInt(type, 0));
    }

    private Value selectValue(Value cond, Value a, Value b) {
        Value ptr = builder.buildAlloca(a.getType());

        BasicBlock trueBlock = context.newBlock("select.true");
        BasicBlock falseBlock = context.newBlock("select.false");
        BasicBlock endBlock = context.newBlock("select.end");

        builder.buildBr(toI1(cond), trueBlock, falseBlock);

        builder.setInsertPoint(trueBlock);
        builder.buildStore(a, ptr);
        builder.buildBr(endBlock);

        builder.setInsertPoint(falseBlock);
        builder.buildStore(b, ptr);
        builder.buildBr(endBlock);

        builder.setInsertPoint(endBlock);
        return builder.buildLoad(ptr);
    }

}
