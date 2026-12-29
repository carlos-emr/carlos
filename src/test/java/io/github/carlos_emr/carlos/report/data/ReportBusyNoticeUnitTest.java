/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.report.data;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.sql.SQLTimeoutException;
import java.util.Properties;

import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.utility.ReportCapacityException;
import org.apache.logging.log4j.Level;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** What a user is told when others were using every report session. */
@Tag("unit")
@Tag("report")
@DisplayName("Report busy notice")
class ReportBusyNoticeUnitTest {
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    @Test
    @DisplayName("should answer 503 and log one warning without a trace for a wrapped refusal")
    void shouldAnswer503WithOneWarning_whenAFullQueueRefusedTheReport() throws Exception {
        var failure = new IllegalStateException("Clinical report could not be completed; narrow the filters or retry",
                new SQLTimeoutException("Report acquisition deadline exceeded", new ReportCapacityException()));
        try (var log = LogCapture.forLogger(ReportBusyNotice.class)) {
            assertThat(ReportBusyNotice.send(request, response, failure)).isTrue();
            assertThat(log.events()).singleElement().satisfies(event -> {
                assertThat(event.getLevel()).isEqualTo(Level.WARN);
                assertThat(event.getThrown()).isNull();
                assertThat(event.getMessage().getFormattedMessage()).contains("db_report_max_active");
            });
        }
        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(response.getContentAsByteArray()).isEmpty();
        assertThat(request.getAttribute(ReportBusyNotice.ATTRIBUTE)).isEqualTo(true);
    }

    @Test
    @DisplayName("should leave a report's own time limit to its more specific message")
    void shouldLeaveTheReportLimitMessage_whenTheTimeLimitEndedTheWait() throws Exception {
        assertNotSent(new ConfiguredReportQuery.LimitExceededException(ConfiguredReportQuery.Limit.TIME, 30,
                new SQLTimeoutException("Report acquisition deadline exceeded", new ReportCapacityException())));
    }

    @Test
    @DisplayName("should not claim that the server is busy for any other failure")
    void shouldSendNothing_forAnyOtherFailure() throws Exception {
        assertNotSent(new IllegalStateException("failed", new SQLException("connection refused")));
        assertNotSent(new SQLTimeoutException("Report acquisition deadline exceeded"));
        assertNotSent(null);
    }

    @Test
    @DisplayName("should leave a response alone once part of it has been sent")
    void shouldSendNothing_whenTheResponseIsCommitted() throws Exception {
        response.setCommitted(true);
        assertNotSent(new ReportCapacityException());
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "fr", "es", "pl", "pt_BR"})
    @DisplayName("should have the busy message in every bundle")
    void shouldHaveTheBusyMessage_inEveryBundle(String locale) throws Exception {
        var bundle = new Properties();
        try (InputStream in = Files.newInputStream(Path.of("src/main/resources/oscarResources_" + locale + ".properties"))) {
            bundle.load(in);
        }
        assertThat(bundle.getProperty("report.busy")).isNotBlank().doesNotContain("{0}");
    }

    private void assertNotSent(Throwable failure) throws Exception {
        try (var log = LogCapture.forLogger(ReportBusyNotice.class)) {
            assertThat(ReportBusyNotice.send(request, response, failure)).isFalse();
            assertThat(log.events()).isEmpty();
        }
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(request.getAttributeNames().hasMoreElements()).isFalse();
    }
}
