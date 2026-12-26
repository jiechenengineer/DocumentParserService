package service;

/** A processing failure with a safe code suitable for an API response. */
class ProcessingFailure extends RuntimeException {
    /** Stable, safe code mapped to the API error response. */
    private final String code;
    /** Creates a coded failure and logs its origin and cause when present. */
    ProcessingFailure(String code, Throwable cause) {
        super(code, cause);
        this.code = code;
        if (cause == null) FailureLog.error(code);
        else FailureLog.error(code, cause);
    }
    ProcessingFailure(String code) { this(code, null); }
    /** Returns the API-safe failure code. */
    String code() { return code; }
}
