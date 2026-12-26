package service;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.logging.log4j.CloseableThreadContext;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import java.io.IOException;

/** Adds request path context to logs and records failures escaping the servlet chain. */
@Component
class RequestLogContext extends OncePerRequestFilter {
    /** Runs the downstream filter chain with request-path logging context installed. */
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        try (var context = CloseableThreadContext.put("requestPath", request.getRequestURI())) {
            try {
                chain.doFilter(request, response);
            } catch (ServletException | IOException | RuntimeException e) {
                FailureLog.error("REQUEST_FILTER_FAILED", e);
                throw e;
            }
        }
    }
}
