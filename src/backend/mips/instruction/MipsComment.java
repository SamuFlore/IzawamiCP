package backend.mips.instruction;

/**
 * 注释
 */
public class MipsComment implements MipsTextItem {
    private String content;

    public MipsComment(String content) {
        this.content = content;
    }

    public String getContent() {
        return content;
    }
}
