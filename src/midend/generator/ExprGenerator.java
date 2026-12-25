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
import midend.ir.type.*;
import midend.ir.value.ConstInt;
import midend.ir.value.Value;
import midend.runtime.RuntimeLib;
import static midend.generator.ASTUtils.findChild;

import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

public class ExprGenerator {
    private record ShortCircuitOperand(Node expr, BasicBlock block) {}
    private IRGenContext context;
    private IRBuilder builder;
    private SemanticModel semanticModel;
    private IRBindingTable bindingTable;
    private RuntimeLib runtime;
    /**
     * IR 各种指令的高级封装
     */ 
    private IRScalarOps ops;

    public ExprGenerator(IRGenContext context) {
        this.context = context;
        this.builder = context.getBuilder();
        this.semanticModel = context.getSemanticModel();
        this.bindingTable = context.getBindingTable();
        this.runtime = context.getRuntime();
        this.ops = context.getScalarOps();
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
        return ASTUtils.foldLeft(exp, MulExp.class, this::genMulExp, this::genArithmetic);
    }

    /**
     * MulExp → UnaryExp | MulExp ('*' | '/' | '%') UnaryExp
     */
    private Value genMulExp(MulExp exp) {
        return ASTUtils.foldLeft(exp, UnaryExp.class, this::genUnaryExp, this::genArithmetic);
    }

    private Value genArithmetic(Token op, Value left, Value right) {
    return switch (op.getType()) {
        case PLUS -> ops.add(left, right);
        case MINU -> ops.sub(left, right);
        case MULT -> ops.mul(left, right);
        case DIV -> ops.div(left, right);
        case MOD -> ops.rem(left, right);
        default -> throw new UnsupportedOperationException();
    };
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

        return switch (token.getType()) {
            case PLUS -> operand;
            case MINU -> ops.neg(operand);
            case NOT -> ops.logicalNot(operand);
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
        return ops.convertInteger(operand, targType);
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

        if (callee != runtime.getGetStr()) {
            return builder.buildCall(callee, rArgs);
        }

        // 实参仍按顺序求值；长度不大于零时不读取输入，也不修改缓冲区。
        Value length = rArgs.get(1);
        if (length instanceof ConstInt constant) {
            return (int) constant.getValue() > 0 ? builder.buildCall(callee, rArgs) : null;
        }

        Value positive = ops.gt(length, ops.constantLike(length, 0));
        BasicBlock readBlock = context.newBlock("getstr.read");
        BasicBlock endBlock = context.newBlock("getstr.end");
        builder.buildBr(positive, readBlock, endBlock);

        builder.setInsertPoint(readBlock);
        Value call = builder.buildCall(callee, rArgs);
        builder.buildBr(endBlock);

        builder.setInsertPoint(endBlock);
        return call;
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
        Deque<ShortCircuitOperand> pending = new ArrayDeque<>();
        while (exp.getChildren().size() == 3) {
            var children = exp.getChildren();
            pending.push(new ShortCircuitOperand(children.get(2), context.newBlock("lor.rhs")));
            exp = (LOrExp) children.get(0);
        }
        LAndExp next = (LAndExp) exp.getChildren().get(0);
        while (!pending.isEmpty()) {
            ShortCircuitOperand rhs = pending.pop();
            genLAndBranch(next, t, rhs.block());
            builder.setInsertPoint(rhs.block());
            next = (LAndExp) rhs.expr();
        }
        genLAndBranch(next, t, f);
    }

    /**
     * LAndExp → EqExp | LAndExp '&&' EqExp
     */
    private void genLAndBranch(LAndExp exp, BasicBlock t, BasicBlock f) {
        Deque<ShortCircuitOperand> pending = new ArrayDeque<>();
        while (exp.getChildren().size() == 3) {
            var children = exp.getChildren();
            pending.push(new ShortCircuitOperand(children.get(2), context.newBlock("land.rhs")));
            exp = (LAndExp) children.get(0);
        }
        EqExp next = (EqExp) exp.getChildren().get(0);
        while (!pending.isEmpty()) {
            ShortCircuitOperand rhs = pending.pop();
            genEqBranch(next, rhs.block(), f);
            builder.setInsertPoint(rhs.block());
            next = (EqExp) rhs.expr();
        }
        genEqBranch(next, t, f);
    }

    /**
     * EqExp → RelExp | EqExp ('==' | '!=') RelExp
     */
    private void genEqBranch(EqExp exp, BasicBlock t, BasicBlock f) {
        Value value = genEqExp(exp);
        builder.buildBr(ops.toBool(value), t, f);
    }

    /**
     * EqExp → RelExp | EqExp ('==' | '!=') RelExp
     */
    private Value genEqExp(EqExp exp) {
        return ASTUtils.foldLeft(exp, RelExp.class, this::genRelExp, this::genComparison);
    }

    
    /**
     * RelExp → AddExp | RelExp ('<' | '>' | '<=' | '>=') AddExp
     */
    private Value genRelExp(RelExp exp) {
        return ASTUtils.foldLeft(exp, AddExp.class, this::genAddExp, this::genComparison);
    }

    private Value genComparison(Token op, Value left, Value right) {
        Value result = switch (op.getType()) {
            case EQL -> ops.eq(left, right);
            case NEQ -> ops.ne(left, right);
            case LSS -> ops.lt(left, right);
            case LEQ -> ops.le(left, right);
            case GRE -> ops.gt(left, right);
            case GEQ -> ops.ge(left, right);
            default -> throw new IllegalStateException();
        };
        return ops.toInt(result);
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
}
