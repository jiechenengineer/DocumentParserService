package service;

/** A processing failure with a safe code suitable for an API response. */
class ProcessingFailure extends RuntimeException {
    private final String code;
    ProcessingFailure(String code, Throwable cause) {
        super(code, cause);
        this.code = code;
        if (cause == null) FailureLog.error(code);
        else FailureLog.error(code, cause);
    }
    ProcessingFailure(String code) { this(code, null); }
    String code() { return code; }
}
