package frontend.error;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public class ErrorHandler {
    private List<CompileError> compileErrors;

    public ErrorHandler() {
        this.compileErrors = new ArrayList<>();
    }

    public void addError(int line, ErrorType errorType) {
        this.compileErrors.add(new CompileError(line, errorType));
    }

    public boolean hasError() {
        return !compileErrors.isEmpty();
    }

    public List<CompileError> getCompileErrors() {
        return new ArrayList<>(compileErrors);
    }

    // 按行号排序
    public List<CompileError> sortErrors() {
        List<CompileError> res = new ArrayList<>(compileErrors);
        res.sort(Comparator.comparingInt(CompileError::getLine));
        return res;
    }
}
