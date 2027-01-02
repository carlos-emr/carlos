/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.utility;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.config.Configuration;
import org.apache.logging.log4j.core.config.ConfigurationSource;
import org.apache.logging.log4j.core.config.xml.XmlConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * At DEBUG, Spring's servlets write the address of each request with its query string, the values they read from it,
 * and the values they hand to a page after a failure. All of these carry patient numbers, names and health numbers
 * (issue #4570). Raising {@code LOG_VERBOSITY} for troubleshooting must not bring them into the log.
 *
 * @since 2026-12-29
 */
@DisplayName("Spring's request logging")
@Tag("unit")
@Tag("fast")
@Tag("security")
class SpringRequestLoggingUnitTest {

    @ParameterizedTest
    @ValueSource(strings = {
            "io.github.carlos_emr.carlos.app.mvc.DeclaredFailureResolver",
            "io.github.carlos_emr.carlos.app.mvc.PageDispatcherServlet",
            "io.github.carlos_emr.carlos.app.mvc.PageHandlerMapping",
            "io.github.carlos_emr.carlos.app.mvc.PageServletConfiguration$1",
            "io.github.carlos_emr.carlos.app.mvc.PageViewResolver",
            "io.github.carlos_emr.carlos.webserv.rest.RestApplication$RestDispatcherServlet",
            "org.springframework.web.servlet.DispatcherServlet",
            "org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerAdapter",
            "org.springframework.web.method.HandlerMethod",
            "org.springframework.beans.BeanWrapperImpl",
            "org.springframework.validation.DataBinder"})
    @DisplayName("should stay out of the log when everything else is logged in detail")
    void shouldStayAtWarn_whenVerbosityIsRaised(String logger) throws Exception {
        assertThat(Class.forName(logger)).isNotNull(); // Its log lines carry the name of the class.

        assertThat(levelWithVerbosity(Level.TRACE, logger)).isEqualTo(Level.WARN);
    }

    @Test
    @DisplayName("should not stop CARLOS from logging in detail")
    void shouldFollowVerbosity_forOtherLoggers() throws IOException {
        assertThat(levelWithVerbosity(Level.TRACE, UserActivityFilter.class.getName())).isEqualTo(Level.TRACE);
    }

    /** The level that the configuration we ship gives a logger while LOG_VERBOSITY has this value. */
    private static Level levelWithVerbosity(Level verbosity, String logger) throws IOException {
        try (InputStream shipped = Files.newInputStream(Path.of("src/main/resources/log4j2.xml"));
             LoggerContext context = new LoggerContext("spring-request-logging")) {
            Configuration configuration = new XmlConfiguration(context, new ConfigurationSource(shipped));
            configuration.initialize();
            configuration.getRootLogger().setLevel(verbosity);
            return configuration.getLoggerConfig(logger).getLevel();
        }
    }
}
