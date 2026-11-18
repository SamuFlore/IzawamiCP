
package midend.ir.binding;

import midend.ir.function.Function;
import midend.ir.type.PointerType;
import midend.ir.value.Value;

import java.util.Objects;

/**
 * 描述源程序中的 Symbol 在 IR 中的表示
 */
public interface IRBinding {

    record VariableBinding(Value pointer, StorageKind storageKind) implements IRBinding {
        /**
         * 变量绑定，pointer 表示变量在 IR 中对应的地址
         */
        public VariableBinding {

            if (!(pointer.getType() instanceof PointerType)) {
                throw new IllegalArgumentException(
                        "Variable binding must contain a pointer"
                );
            }
        }
    }

    /**
     * 函数绑定
     */
    record FunctionBinding(Function function) implements IRBinding {

        public FunctionBinding {
            Objects.requireNonNull(function);
        }
    }


    enum StorageKind {
        GLOBAL,             // 全局变量
        LOCAL,              // 普通局部变量
        STATIC_LOCAL,       // 静态局部变量
        SCALAR_PARAMETER,   // 普通标量形参
        ARRAY_PARAMETER     // 数组形参
    }
}
