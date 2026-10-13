package frontend.ast.block;

import frontend.ast.NonTerminalNode;
import frontend.ast.SyntaxType;

// 语句块 Block → '{' { BlockItem } '}'
public class Block extends NonTerminalNode {
    public Block() {
        super(SyntaxType.BLOCK);
    }
}
