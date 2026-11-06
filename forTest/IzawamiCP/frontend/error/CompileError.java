package frontend.error;

public class CompileError {
    private int line;
    private ErrorType errorType;

    public CompileError(int line, ErrorType errorType) {
        this.line = line;
        this.errorType = errorType;
    }

    public int  getLine() {
        return line;
    }
    public ErrorType getErrorType() {
        return errorType;
    }

    @Override
    public String toString() {
        return line + " " + errorType.getCode();
    }
}
