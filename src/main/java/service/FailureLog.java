package service;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/** Logs failures without exception messages, which can contain document text or credentials. */
final class FailureLog {
    private static final Logger LOG = LogManager.getLogger(FailureLog.class);
    private static final StackWalker WALKER = StackWalker.getInstance();
    private FailureLog() {}

    private static String origin() {
        return WALKER.walk(frames -> frames
            .filter(f -> !f.getClassName().equals(FailureLog.class.getName())
                && !f.getClassName().equals(ProcessingFailure.class.getName()))
            .findFirst().map(f -> f.getClassName() + "." + f.getMethodName()
                + "(" + f.getFileName() + ":" + f.getLineNumber() + ")")
            .orElse("unknown"));
    }
    private static Throwable safeFailure(Throwable failure, int depth) {
        Throwable safe = new IllegalStateException(failure.getClass().getName());
        safe.setStackTrace(failure.getStackTrace());
        if (depth < 5 && failure.getCause() != null && failure.getCause() != failure)
            safe.initCause(safeFailure(failure.getCause(), depth + 1));
        return safe;
    }
    static void error(String code, Throwable failure) {
        LOG.error("Document processing failed: {} origin={}", code, origin(), safeFailure(failure, 0));
    }
    static void error(String code) {
        LOG.error("Document processing failed: {} origin={}", code, origin());
    }
    static void warn(String code) {
        LOG.warn("Document processing warning: {} origin={}", code, origin());
    }
    static void warn(String code, Throwable failure) {
        LOG.warn("Document processing warning: {} origin={}", code, origin(), safeFailure(failure, 0));
    }
}
