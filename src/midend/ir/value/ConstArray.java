package midend.ir.value;

import midend.ir.type.ArrayType;

import java.util.List;

/**
 * 数组初始化器：[IRTYPE VALUE, ...]
 */
public class ConstArray extends Const {
    private List<Const> elements;

    public ConstArray(ArrayType type, List<Const> elements) {
        super(type);
        this.elements = elements;
    }

    public List<Const> getElements() {
        return elements;
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < elements.size(); i++) {
            if (i > 0) {
                sb.append(", ");
            }
            Const elem = elements.get(i);
            sb.append(elem.getType())
                    .append(' ')
                    .append(elem);
        }
        sb.append(']');
        return sb.toString();
    }
}
