package com.example.student.logging;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
@Slf4j
public class RequestLoggingFilter extends OncePerRequestFilter {
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        long started = System.nanoTime();
        boolean failed = false;
        try {
            chain.doFilter(request, response);
        } catch (IOException | ServletException | RuntimeException exception) {
            failed = true;
            throw exception;
        } finally {
            int status = failed ? 500 : response.getStatus();
            long duration = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);
            // Тело, параметры запроса, Authorization, пароли и JWT сюда не попадают.
            String message = "HTTP method={} path={} status={} durationMs={}";
            if (status >= 500) {
                log.error(message, request.getMethod(), request.getRequestURI(), status, duration);
            } else if (status >= 400) {
                log.warn(message, request.getMethod(), request.getRequestURI(), status, duration);
            } else {
                log.info(message, request.getMethod(), request.getRequestURI(), status, duration);
            }
        }
    }
}
