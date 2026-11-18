package midend.ir.value;

import midend.ir.type.ArrayType;
import midend.ir.type.IRTypes;

/**
 * 字符串字面量（初始化器）: c"..."
 */
public class ConstString extends Const {
    private byte[] bytes;

    public ConstString(byte[] bytes) {
        super(new ArrayType(bytes.length, IRTypes.I8));
        this.bytes = bytes;
    }

    public byte[] getBytes() {
        return bytes;
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder("c\"");
        for (byte b : bytes) {
            int value = b & 0xFF; // 去掉符号
            if (value >= 32 && value <= 126 && value != '"' && value != '\\') {
                sb.append((char) value);
            }
            else {
                sb.append('\\').append(String.format("%02X", value)); // 不可见字符以 \hex 形式输出
            }
        }
        sb.append('"');
        return sb.toString();
    }
}
