package frontend.ast.block;

import frontend.ast.NonTerminalNode;
import frontend.ast.SyntaxType;

// 语句块项 BlockItem → Decl | Stmt
public class BlockItem extends NonTerminalNode {
    public BlockItem() {
        super(SyntaxType.BLOCK_ITEM);
    }
}
