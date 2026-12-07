package com.example.student.controller;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.*;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ApplicationLoggingTest extends ControllerTestSupport {
    private final Logger logger = (Logger) LoggerFactory.getLogger("com.example.student");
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

    private String messages() {
        return String.join("\n", appender.list.stream().map(ILoggingEvent::getFormattedMessage).toList());
    }

    @Test
    void successfulLoginLogsEventButNotCredentialsOrToken() throws Exception {
        String body = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"admin@example.com\",\"password\":\"admin\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String token = JsonMapper.builder().build().readTree(body).get("token").asText();
        assertThat(messages()).contains("Authentication succeeded", "status=200")
                .doesNotContain("admin@example.com", "\"password\"", token);
    }

    @Test
    void failedLoginProducesWarningWithoutPassword() throws Exception {
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"admin@example.com\",\"password\":\"must-not-be-logged\"}"))
                .andExpect(status().isForbidden());
        assertThat(messages()).contains("Authentication rejected", "status=403")
                .doesNotContain("must-not-be-logged", "admin@example.com");
        assertThat(appender.list).anySatisfy(event -> {
            assertThat(event.getLevel()).isEqualTo(Level.WARN);
            assertThat(event.getFormattedMessage()).contains("Authentication rejected");
        });
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void studentCreationLogsIdInsteadOfContactDetails() throws Exception {
        mvc.perform(post("/api/v1/student/save").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"PrivateName\",\"surname\":\"PrivateSurname\",\"email\":\"private-contact@example.com\",\"phone_number\":\"private-phone\"}"))
                .andExpect(status().isOk());
        assertThat(messages()).contains("Student created: id=")
                .doesNotContain("PrivateName", "PrivateSurname", "private-contact@example.com", "private-phone");
    }
}
