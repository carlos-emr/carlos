/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.integration.hrm.web;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.providerOf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.integration.hrm.crypto.HrmConfigUpdateRequest;
import io.github.carlos_emr.carlos.integration.hrm.crypto.HrmCredentialVaultException;
import io.github.carlos_emr.carlos.integration.hrm.crypto.HrmCredentialVaultService;
import io.github.carlos_emr.carlos.integration.hrm.dao.HrmAlertEventDao;
import io.github.carlos_emr.carlos.integration.hrm.dao.HrmPollRunDao;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmAlertEvent;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmPollRun;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmPollRun.RunStatus;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmSftpConfig;
import io.github.carlos_emr.carlos.integration.hrm.service.HrmSftpPollingOrchestrator;
import io.github.carlos_emr.carlos.integration.hrm.web.HrmAdminConfigViewModel.AlertSummary;
import io.github.carlos_emr.carlos.integration.hrm.web.HrmAdminConfigViewModel.Outcome;
import io.github.carlos_emr.carlos.integration.hrm.web.HrmAdminConfigViewModel.PollRunSummary;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.ui.ExtendedModelMap;

/**
 * The page with the settings of the HRM connection, and what an administrator can do on it.
 *
 * @since 2026-12-29
 */
@Tag("unit")
@Tag("hrm")
@DisplayName("HRM settings")
class HrmConfigControllerUnitTest {

    private static final String PAGE = "hospitalReportManager/adminHrmConfig";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final HrmCredentialVaultService vault = mock(HrmCredentialVaultService.class);
    private final HrmSftpPollingOrchestrator poller = mock(HrmSftpPollingOrchestrator.class);
    private final HrmPollRunDao pollRuns = mock(HrmPollRunDao.class);
    private final HrmAlertEventDao alerts = mock(HrmAlertEventDao.class);
    private final HrmConfigController controller = new HrmConfigController(providerOf(vault), providerOf(poller),
            providerOf(new HrmAdminConfigViewModelAssembler(rights, providerOf(vault), pollRuns, alerts)));
    private final PageServletFixture pages =
            PageServletFixture.with(rights, HrmConfigController.class, () -> controller);
    private final LoggedInInfo user = new LoggedInInfo();
    private final ExtendedModelMap model = new ExtendedModelMap();

    @AfterEach
    void close() {
        pages.close();
    }

    @ParameterizedTest
    @ValueSource(strings = {"/admin/SaveHrmConfig", "/admin/TriggerHrmPoll", "/admin/TriggerHrmPollRetrySkipped",
            "/admin/AcknowledgeHrmAlert"})
    void shouldChangeNothing_forSomebodyWhoMayOnlyRead(String address) throws Exception {
        when(rights.hasPrivilege(any(), anyString(), eq("r"), isNull())).thenReturn(true);
        MockHttpServletRequest change = pages.signedIn("POST", address);
        change.addParameter("alertId", "9");

        assertThat(pages.send(change).getStatus()).isEqualTo(403);

        verifyNoInteractions(vault, poller);
    }

    @ParameterizedTest
    @CsvSource({"_hrm.administrator, w, true", "_admin.hrm, w, true", "_admin.hrm, r, false", "_hrm, w, false"})
    void shouldOfferChanges_onlyToThoseWhoMayMakeThem(String object, String level, boolean offered) {
        when(rights.hasPrivilege(user, object, level, null)).thenReturn(true);

        assertThat(shownWith(null, null, null).canWrite()).isEqualTo(offered);
    }

    @Test
    void shouldShowTheLastPollsAndTheOpenAlerts_withTimesInUtc() {
        HrmPollRun run = run(RunStatus.SUCCESS);
        HrmAlertEvent alert = new HrmAlertEvent();
        alert.setId(9L);
        alert.setMessage("FAKE outage");
        alert.setCreatedAt(Instant.parse("2026-12-20T10:05:00Z"));
        when(pollRuns.findRecent(20)).thenReturn(List.of(run));
        when(alerts.countUnacknowledged()).thenReturn(1L);
        when(alerts.findUnacknowledged(0, 50)).thenReturn(List.of(alert));

        HrmAdminConfigViewModel shown = shownWith(null, null, null);

        assertThat(shown.schemaReadable()).isTrue();
        assertThat(shown.recentRuns()).extracting(PollRunSummary::status, PollRunSummary::startedAtDisplay)
                .containsExactly(tuple("SUCCESS", "2026-12-20 10:00:00 UTC"));
        assertThat(shown.openAlerts()).extracting(AlertSummary::summary, AlertSummary::createdAtDisplay)
                .containsExactly(tuple("FAKE outage", "2026-12-20 10:05:00 UTC"));
    }

    @Test
    void shouldSayThatTheTablesCannotBeRead_insteadOfFailing() {
        when(vault.getStatus(user)).thenThrow(new IllegalStateException("FAKE no table"));

        assertThat(shownWith(null, null, null).schemaReadable()).isFalse();
    }

    @Test
    void shouldStoreTheSettings_asTheFormSendsThem() throws Exception {
        when(rights.hasPrivilege(any(), eq("_admin.hrm"), eq("w"), isNull())).thenReturn(true);
        MockHttpServletRequest form = pages.signedIn("POST", "/admin/SaveHrmConfig");
        form.addParameter("enabled", "true");
        form.addParameter("sftpHost", "sftp.fake.invalid");
        form.addParameter("sftpPort", "2222");
        form.addParameter("pollIntervalMinutes", "");
        form.addParameter("clearKnownHosts", "true");
        form.addParameter("sshPassphrase", " ");
        form.addParameter("aesDecryptionKeyHex", "");

        assertThat(pages.send(form).getRedirectedUrl()).isEqualTo("/carlos/admin/ViewHrmConfig?outcome=SAVED");

        ArgumentCaptor<HrmConfigUpdateRequest> settings = ArgumentCaptor.captor();
        verify(vault).saveConfig(any(), settings.capture());
        HrmConfigUpdateRequest stored = settings.getValue();
        assertThat(stored.isEnabled()).isTrue();
        assertThat(stored.getSftpHost()).isEqualTo("sftp.fake.invalid");
        assertThat(stored.getSftpPort()).isEqualTo(2222);
        assertThat(stored.getPollIntervalMinutes()).isEqualTo(HrmSftpConfig.DEFAULT_POLL_INTERVAL_MINUTES);
        assertThat(stored.isClearKnownHosts()).isTrue();
        assertThat(stored.isDeleteRemoteAfterCommit()).as("a box that is not ticked is not sent").isFalse();
        assertThat(stored.getSshPassphrase()).as("the stored one stays").isNull();
        assertThat(stored.getAesDecryptionKeyHex()).as("the stored one stays").isEmpty();
    }

    @Test
    void shouldShowTheReason_whenTheSettingsAreRefused() {
        when(vault.saveConfig(any(), any())).thenThrow(new HrmCredentialVaultException("AES key must be 32 hex chars"));

        assertThat(controller.save(new HrmConfigForm(false, null, null, null, null, null, null, null, false, null,
                false, null, null, null, null, false, null), user, model)).isEqualTo(PAGE);

        assertThat(shown().errors()).containsExactly("AES key must be 32 hex chars");
    }

    @Test
    void shouldPollAtOnce_andTellHowItEnded() throws Exception {
        when(rights.hasPrivilege(any(), eq("_admin.hrm"), anyString(), isNull())).thenReturn(true);
        when(poller.triggerManualPoll(any())).thenReturn(run(RunStatus.PARTIAL));

        String result = pages.send(pages.signedIn("POST", "/admin/TriggerHrmPoll")).getRedirectedUrl();

        assertThat(result).isEqualTo("/carlos/admin/ViewHrmConfig?outcome=POLL_COMPLETED&pollStatus=PARTIAL");
        MockHttpServletRequest next = pages.signedIn("GET", "/admin/ViewHrmConfig");
        next.addParameter("outcome", "POLL_COMPLETED");
        next.addParameter("pollStatus", "PARTIAL");
        assertThat(pages.send(next).getStatus()).isEqualTo(200);
        HrmAdminConfigViewModel page = (HrmAdminConfigViewModel) next.getAttribute("hrmAdminConfig");
        assertThat(page.outcome()).isEqualTo(Outcome.POLL_COMPLETED);
        assertThat(page.pollStatus()).isEqualTo(RunStatus.PARTIAL);
    }

    @Test
    void shouldRetryTheSkippedFiles_withoutAPollOfItsOwn() {
        when(poller.retrySkippedFiles(user)).thenReturn(run(RunStatus.SUCCESS));

        assertThat(controller.retrySkippedFiles(user))
                .isEqualTo("redirect:/admin/ViewHrmConfig?outcome=POLL_COMPLETED&pollStatus=SUCCESS");

        verify(poller, never()).triggerManualPoll(any());
    }

    @ParameterizedTest
    @CsvSource({"true, , outcome=ALERT_ACKED", "false, , outcome=ALERT_NOT_FOUND",
            "true, 3, outcome=ALERT_ACKED&alertsPage=3"})
    void shouldStayOnThePageOfAlerts_afterOneIsAcknowledged(boolean found, Long alertsPage, String result) {
        when(poller.acknowledgeAlert(user, 9L)).thenReturn(found);

        assertThat(controller.acknowledgeAlert(9L, alertsPage, user))
                .isEqualTo("redirect:/admin/ViewHrmConfig?" + result);
    }

    private HrmAdminConfigViewModel shownWith(Outcome outcome, RunStatus pollStatus, Long alertsPage) {
        assertThat(controller.show(outcome, pollStatus, alertsPage, user, model)).isEqualTo(PAGE);
        return shown();
    }

    private HrmAdminConfigViewModel shown() {
        return (HrmAdminConfigViewModel) model.get("hrmAdminConfig");
    }

    private static HrmPollRun run(RunStatus status) {
        HrmPollRun run = new HrmPollRun();
        run.setId(42L);
        run.setStatus(status.name());
        run.setStartedAt(Instant.parse("2026-12-20T10:00:00Z"));
        return run;
    }
}
