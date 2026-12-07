package com.example.student.logging;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import jakarta.servlet.ServletException;
import org.junit.jupiter.api.*;
import org.slf4j.LoggerFactory;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.IOException;

import static org.assertj.core.api.Assertions.*;

class RequestLoggingFilterTest {
    private final RequestLoggingFilter filter = new RequestLoggingFilter();
    private final Logger logger = (Logger) LoggerFactory.getLogger(RequestLoggingFilter.class);
    private ListAppender<ILoggingEvent> appender;
    private Level oldLevel;

    @BeforeEach
    void captureLogs() {
        oldLevel = logger.getLevel();
        logger.setLevel(Level.INFO);
        appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
    }

    @AfterEach
    void stopCapture() {
        logger.detachAppender(appender);
        appender.stop();
        logger.setLevel(oldLevel);
    }

    @Test
    void successLogContainsMethodPathStatusAndDurationButNoSecrets() throws Exception {
        var request = new MockHttpServletRequest("POST", "/api/v1/auth/login");
        request.addHeader("Authorization", "Bearer private-token");
        request.setQueryString("password=query-secret");
        request.setContent("{\"password\":\"body-secret\"}".getBytes());
        filter.doFilter(request, new MockHttpServletResponse(), (req, res) -> {});
        assertThat(appender.list).singleElement().satisfies(event -> {
            assertThat(event.getLevel()).isEqualTo(Level.INFO);
            assertThat(event.getFormattedMessage()).contains("method=POST", "path=/api/v1/auth/login", "status=200", "durationMs=")
                    .doesNotContain("private-token", "query-secret", "body-secret", "Authorization");
        });
    }

    @Test
    void clientErrorIsWarn() throws Exception {
        var response = new MockHttpServletResponse();
        filter.doFilter(new MockHttpServletRequest("GET", "/api/v1/student"), response,
                (req, res) -> response.setStatus(403));
        assertThat(appender.list).singleElement().satisfies(event -> {
            assertThat(event.getLevel()).isEqualTo(Level.WARN);
            assertThat(event.getFormattedMessage()).contains("status=403");
        });
    }

    @Test
    void serverErrorIsError() throws Exception {
        var response = new MockHttpServletResponse();
        filter.doFilter(new MockHttpServletRequest("GET", "/api/v1/student"), response,
                (req, res) -> response.setStatus(500));
        assertThat(appender.list).singleElement().satisfies(event -> assertThat(event.getLevel()).isEqualTo(Level.ERROR));
    }

    @Test
    void exceptionIsLoggedWithoutItsSensitiveMessageAndRethrown() {
        assertThatThrownBy(() -> filter.doFilter(new MockHttpServletRequest("GET", "/api/v1/student"),
                new MockHttpServletResponse(), (req, res) -> { throw new ServletException("secret-detail"); }))
                .isInstanceOf(ServletException.class);
        assertThat(appender.list).singleElement().satisfies(event -> {
            assertThat(event.getLevel()).isEqualTo(Level.ERROR);
            assertThat(event.getFormattedMessage()).contains("status=500").doesNotContain("secret-detail");
        });
    }

    @Test
    void ioExceptionIsNotSwallowed() {
        assertThatThrownBy(() -> filter.doFilter(new MockHttpServletRequest("GET", "/api/v1/student"),
                new MockHttpServletResponse(), (req, res) -> { throw new IOException("failed"); }))
                .isInstanceOf(IOException.class);
        assertThat(appender.list).hasSize(1);
    }

    @Test
    void runtimeExceptionIsNotSwallowed() {
        assertThatThrownBy(() -> filter.doFilter(new MockHttpServletRequest("GET", "/api/v1/student"),
                new MockHttpServletResponse(), (req, res) -> { throw new IllegalStateException("failed"); }))
                .isInstanceOf(IllegalStateException.class);
        assertThat(appender.list).hasSize(1);
    }
}
