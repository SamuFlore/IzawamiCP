package frontend.ast;

// 非叶子节点继承自该类
public abstract class NonTerminalNode extends Node {
    private SyntaxType syntaxType;

    public NonTerminalNode(SyntaxType syntaxType) {
        super(); // 各节点保存自己的子节点
        this.syntaxType = syntaxType;
    }

    public SyntaxType getSyntaxType() {
        return syntaxType;
    }
}
