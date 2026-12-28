/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.report.data;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.SQLException;
import java.sql.SQLTimeoutException;

import io.github.carlos_emr.carlos.utility.ReportCapacityException;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** What the shared error page is told about a report that a limit stopped, or that never got its turn. */
@Tag("unit")
@Tag("report")
@DisplayName("Report limit notice")
class ReportLimitNoticeUnitTest {

    @Test
    @DisplayName("should publish the limit, its value and its setting for a wrapped refusal")
    void shouldPublishLimitValueAndSetting_whenFailureWrapsARefusal() {
        var request = new MockHttpServletRequest();
        var refusal = new ConfiguredReportQuery.LimitExceededException(ConfiguredReportQuery.Limit.IDENTIFIERS, 100_000);
        var failure = new IllegalStateException("Clinical report could not be completed; narrow the filters or retry",
                new jakarta.servlet.ServletException("Unable to generate form report", refusal));

        assertThat(ReportLimitNotice.publish(request, failure)).isTrue();

        assertThat(request.getAttribute(ReportLimitNotice.KEY_ATTRIBUTE)).isEqualTo("report.configured.limitIdentifiers");
        assertThat(request.getAttribute(ReportLimitNotice.VALUE_ATTRIBUTE)).isEqualTo(100_000);
        assertThat(request.getAttribute(ReportLimitNotice.SETTING_ATTRIBUTE))
                .isEqualTo("configured_report.max_identifier_rows");
    }

    @Test
    @DisplayName("should leave out the setting when the limit is already at its maximum")
    void shouldOmitSetting_whenLimitIsAtItsMaximum() {
        var request = new MockHttpServletRequest();
        var refusal = new ConfiguredReportQuery.LimitExceededException(ConfiguredReportQuery.Limit.TIME,
                ConfiguredReportQuery.TIMEOUT_SECONDS_CEILING, new java.sql.SQLTimeoutException("deadline"));

        assertThat(ReportLimitNotice.publish(request, refusal)).isTrue();

        assertThat(request.getAttribute(ReportLimitNotice.KEY_ATTRIBUTE)).isEqualTo("report.configured.limitTime");
        assertThat(request.getAttribute(ReportLimitNotice.VALUE_ATTRIBUTE)).isEqualTo(300);
        assertThat(request.getAttribute(ReportLimitNotice.SETTING_ATTRIBUTE)).isNull();
    }

    @Test
    @DisplayName("should publish nothing for a failure that is not a limit refusal")
    void shouldPublishNothing_whenFailureIsNotARefusal() {
        var request = new MockHttpServletRequest();

        assertThat(ReportLimitNotice.publish(request, new IllegalStateException("failed", new SQLException("connection refused"))))
                .isFalse();
        assertThat(ReportLimitNotice.publish(request, (Throwable) null)).isFalse();
        assertThat(ReportLimitNotice.publish(null, new ConfiguredReportQuery.LimitExceededException(
                ConfiguredReportQuery.Limit.ROWS, 10_000))).isFalse();

        assertThat(request.getAttributeNames().hasMoreElements()).isFalse();
    }

    @Test
    @DisplayName("should stop at a cause cycle instead of looping")
    void shouldStopSearching_whenCausesFormACycle() {
        var first = new IllegalStateException("first");
        var second = new IllegalStateException("second", first);
        first.initCause(second);

        assertThat((Object) ReportLimitNotice.find(first)).isNull();
        assertThat(ReportLimitNotice.isRefusal(first)).isFalse();
        assertThat(ReportLimitNotice.publish(new MockHttpServletRequest(), first)).isFalse();
    }

    @Test
    @DisplayName("should say that the server is busy when no report session was free")
    void shouldPublishBusyServer_whenNoReportSessionWasFree() {
        var request = new MockHttpServletRequest();
        var failure = new IllegalStateException("Form report columns could not be read", new ReportCapacityException(4, 20));

        assertThat(ReportLimitNotice.publish(request, failure)).isTrue();

        assertThat(request.getAttribute(ReportLimitNotice.KEY_ATTRIBUTE)).isEqualTo("report.busy");
        assertThat(ReportLimitNotice.isBusy(request)).isTrue();
        assertThat(ReportLimitNotice.isRefusal(failure)).isTrue();
    }

    @Test
    @DisplayName("should say that the server is busy, not that the report was slow, when its time ran out in line")
    void shouldPublishBusyServerInsteadOfTheTimeLimit_whenTimeRanOutInLine() {
        var request = new MockHttpServletRequest();

        assertThat(ReportLimitNotice.publish(request, timedOutInLine())).isTrue();

        assertThat(request.getAttribute(ReportLimitNotice.KEY_ATTRIBUTE)).isEqualTo(ReportLimitNotice.BUSY_KEY);
        // Raising the report's own time limit would not have helped, so the page must not suggest it.
        assertThat(request.getAttribute(ReportLimitNotice.VALUE_ATTRIBUTE)).isNull();
        assertThat(request.getAttribute(ReportLimitNotice.SETTING_ATTRIBUTE)).isNull();
    }

    @Test
    @DisplayName("should count limits and a busy server as refusals, and nothing else")
    void shouldTellRefusalsFromFaults_whenAskedAboutAFailure() {
        var limit = new ConfiguredReportQuery.LimitExceededException(ConfiguredReportQuery.Limit.ROWS, 10_000);
        assertThat(ReportLimitNotice.isRefusal(limit)).isTrue();
        assertThat(ReportLimitNotice.isRefusal(timedOutInLine())).isTrue();
        assertThat(ReportLimitNotice.isRefusal(new SQLException("connection refused"))).isFalse();
        assertThat(ReportLimitNotice.isRefusal(null)).isFalse();

        var request = new MockHttpServletRequest();
        assertThat(ReportLimitNotice.isBusy(request)).isFalse();
        ReportLimitNotice.publish(request, limit);
        assertThat(ReportLimitNotice.isBusy(request)).isFalse();
        assertThat(ReportLimitNotice.isBusy(null)).isFalse();
        assertThat(ReportLimitNotice.publish(null, new ReportCapacityException(4, 20))).isFalse();
    }

    @Test
    @DisplayName("should answer a busy server with 503 and drop everything written so far")
    void shouldAnswerServiceUnavailable_whenServerIsBusy() throws Exception {
        var request = new MockHttpServletRequest();
        var response = new MockHttpServletResponse();
        response.setContentType("application/pdf");
        response.setHeader("Content-Disposition", "attachment; filename=\"report.pdf\"");
        response.getOutputStream().write(new byte[] {1, 2, 3});

        assertThat(ReportLimitNotice.answerBusy(request, response, timedOutInLine())).isTrue();

        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(response.getContentAsByteArray()).isEmpty();
        assertThat(response.getHeader("Content-Disposition")).isNull();
        assertThat(response.getContentType()).isNull();
        assertThat(ReportLimitNotice.isBusy(request)).isTrue();
    }

    @Test
    @DisplayName("should leave every other failure, and a response already sent, to the caller")
    void shouldLeaveTheResponseAlone_whenItIsCommittedOrTheServerIsNotBusy() throws Exception {
        var request = new MockHttpServletRequest();
        var response = new MockHttpServletResponse();
        assertThat(ReportLimitNotice.answerBusy(request, response, new SQLException("connection refused"))).isFalse();
        assertThat(ReportLimitNotice.answerBusy(request, response, new ConfiguredReportQuery.LimitExceededException(
                ConfiguredReportQuery.Limit.ROWS, 10_000))).isFalse();
        assertThat(ReportLimitNotice.answerBusy(request, response, null)).isFalse();
        response.setCommitted(true);
        assertThat(ReportLimitNotice.answerBusy(request, response, new ReportCapacityException(4, 20))).isFalse();

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(request.getAttributeNames().hasMoreElements()).isFalse();
    }

    /** What a configured report throws when its time limit passes while it is still waiting for its turn. */
    private static ConfiguredReportQuery.LimitExceededException timedOutInLine() {
        return new ConfiguredReportQuery.LimitExceededException(ConfiguredReportQuery.Limit.TIME, 30,
                (SQLException) new SQLTimeoutException("Report timed out before a session was free")
                        .initCause(new ReportCapacityException(4, 3)));
    }
}
