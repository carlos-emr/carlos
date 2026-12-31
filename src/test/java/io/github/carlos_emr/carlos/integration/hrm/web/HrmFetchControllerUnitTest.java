/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.integration.hrm.web;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.providerOf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.integration.hrm.dao.HrmPollRunDao;
import io.github.carlos_emr.carlos.integration.hrm.dao.HrmSftpConfigDao;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmPollRun;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmSftpConfig;
import io.github.carlos_emr.carlos.integration.hrm.service.HrmSftpPollingOrchestrator;
import io.github.carlos_emr.carlos.integration.hrm.web.HrmFetchReportsViewModel.Outcome;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.ui.ExtendedModelMap;

/**
 * Fetching hospital reports by hand, and how a provider learns how that ended.
 *
 * @since 2026-12-29
 */
@Tag("unit")
@Tag("hrm")
@DisplayName("Fetching HRM reports by hand")
class HrmFetchControllerUnitTest {

    private final HrmSftpPollingOrchestrator poller = mock(HrmSftpPollingOrchestrator.class);
    private final HrmPollRunDao pollRuns = mock(HrmPollRunDao.class);
    private final HrmSftpConfigDao settings = mock(HrmSftpConfigDao.class);
    private final HrmFetchController controller =
            new HrmFetchController(providerOf(poller), providerOf(pollRuns), providerOf(settings));
    private final LoggedInInfo user = new LoggedInInfo();
    private final HrmPollRun run = new HrmPollRun();

    @BeforeEach
    void fetchOnce() {
        run.setId(42L);
        run.setTriggerType("MANUAL");
        run.setStatus("SUCCESS");
        run.setFilesIngested(3);
        run.setStartedAt(Instant.parse("2026-12-20T10:00:00Z"));
        when(pollRuns.findById(42L)).thenReturn(Optional.of(run));
    }

    @Test
    void shouldFetchNothing_forSomebodyWhoMayNotReadHospitalReports() throws Exception {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        try (PageServletFixture pages =
                     PageServletFixture.with(rights, HrmFetchController.class, () -> controller)) {
            assertThat(pages.send(pages.signedIn("POST", "/hospitalReportManager/FetchReports")).getStatus())
                    .isEqualTo(403);
            verifyNoInteractions(poller);

            when(rights.hasPrivilege(any(), eq("_hrm"), eq("r"), isNull())).thenReturn(true);
            when(poller.fetchReports(any())).thenReturn(run);
            assertThat(pages.send(pages.signedIn("POST", "/hospitalReportManager/FetchReports")).getRedirectedUrl())
                    .isEqualTo("/carlos/hospitalReportManager/ViewFetchReports?run=42");
        }
    }

    @ParameterizedTest
    @ValueSource(classes = {IllegalStateException.class, OutOfMemoryError.class})
    void shouldSayThatTheFetchFailed_whenItBreaksOff(Class<? extends Throwable> failure) {
        when(poller.fetchReports(user)).thenThrow(failure);

        assertThat(controller.fetch(user)).isEqualTo("redirect:/hospitalReportManager/ViewFetchReports?failed=true");
        assertThat(shown(null, true).outcome()).isEqualTo(Outcome.FAILED);
    }

    @ParameterizedTest
    @CsvSource({"SUCCESS, , FETCHED",
            "PARTIAL, ACK_DELETE_FAILED, FETCHED",
            "PARTIAL, PARTIAL_INGESTION_FAILURE, INCOMPLETE",
            "PARTIAL, LEASE_LOST, INCOMPLETE",
            "FAILED, CONNECTION_FAILED, FAILED",
            "SKIPPED_LOCKED, , BUSY",
            "DISABLED, ,"})
    void shouldTellHowTheFetchEnded_inTermsOfTheReports(String status, String error, Outcome outcome) {
        run.setStatus(status);
        run.setErrorCategory(error);

        assertThat(shown(42L, false).outcome()).isEqualTo(outcome);
        assertThat(shown(42L, false).newReports()).isEqualTo(3);
    }

    @Test
    void shouldTellNothing_aboutAPollThatCarlosStartedItself() {
        run.setTriggerType("SCHEDULED");

        assertThat(shown(42L, false).outcome()).isNull();
        assertThat(shown(42L, false).newReports()).isZero();
    }

    @Test
    void shouldTellWhenReportsAreFetched_byItselfAndByHand() {
        HrmSftpConfig stored = new HrmSftpConfig();
        stored.setEnabled(true);
        stored.setPollIntervalMinutes(45);
        when(settings.findSingleton()).thenReturn(Optional.of(stored));
        when(poller.nextFetchAt()).thenReturn(Optional.of(Instant.parse("2026-12-20T10:04:01Z")));

        HrmFetchReportsViewModel page = shown(null, false);

        assertThat(page.outcome()).isNull();
        assertThat(page.enabled()).isTrue();
        assertThat(page.intervalMinutes()).isEqualTo(45);
        assertThat(page.nextFetchAt()).as("rounded up to the minute").endsWith(":05");
    }

    private HrmFetchReportsViewModel shown(Long fetch, boolean failed) {
        ExtendedModelMap model = new ExtendedModelMap();
        assertThat(controller.show(fetch, failed, model)).isEqualTo("hospitalReportManager/fetchReports");
        return (HrmFetchReportsViewModel) model.get("hrmFetchReports");
    }
}
