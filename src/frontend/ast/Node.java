package frontend.ast;

import java.util.ArrayList;
import java.util.List;

public abstract class Node {
    protected List<Node> components;

    public Node() {
        this.components = new ArrayList<>();
    }

    public void addChild(Node child) {
        this.components.add(child);
    }

    public List<Node> getChildren() {
        return this.components;
    }
}
