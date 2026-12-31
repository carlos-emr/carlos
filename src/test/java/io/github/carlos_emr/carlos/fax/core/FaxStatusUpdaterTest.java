/*
 * Copyright (c) 2026. CARLOS EMR contributors and others.
 *
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 */
package io.github.carlos_emr.carlos.fax.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.Collections;

import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteLink;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.dao.FaxClientLogDao;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.FaxClientLog;
import io.github.carlos_emr.carlos.encounter.data.EctProgramManager;
import io.github.carlos_emr.carlos.commn.dao.FaxConfigDao;
import io.github.carlos_emr.carlos.commn.dao.FaxJobDao;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.model.FaxConfig;
import io.github.carlos_emr.carlos.commn.model.FaxJob;
import io.github.carlos_emr.carlos.fax.provider.FaxProviderClient;
import io.github.carlos_emr.carlos.fax.provider.FaxProviderClientFactory;
import io.github.carlos_emr.carlos.fax.provider.FaxProviderException;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link FaxStatusUpdater#updateStatus()}.
 * Tests status polling, orphan detection, inactive account handling, and error resilience.
 *
 * @since 2026-02-13
 */
@Tag("unit")
@Tag("fax")
@DisplayName("FaxStatusUpdater Unit Tests")
class FaxStatusUpdaterTest extends CarlosUnitTestBase {

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"status-persist", "error-persist", "credential", "runtime"})
    @DisplayName("should bound backend diagnostic failures while retaining the polling sweep")
    void shouldKeepBackendDiagnosticsPrivate_whenStatusProcessingFails(String scenario) throws FaxProviderException {
        FaxJob fax = createFaxJob(40, FAX_LINE_H, FaxJob.STATUS.SENT, 4001L);
        FaxConfig config = createActiveFaxConfig(40, FAX_LINE_H);
        when(faxJobDao.getInprogressFaxesByJobId()).thenReturn(Collections.singletonList(fax));
        when(faxConfigDao.getConfigByNumber(FAX_LINE_H)).thenReturn(config);
        var failure = new IllegalArgumentException("PRIVATE_BACKEND_MESSAGE", new IllegalStateException("PRIVATE_BACKEND_CAUSE"));
        switch (scenario) {
            case "credential" -> when(faxProviderClientFactory.getClient(config)).thenThrow(
                    new IllegalStateException("PRIVATE_BACKEND_MESSAGE", failure));
            case "runtime" -> when(faxProviderClientFactory.getClient(config)).thenThrow(failure);
            case "status-persist", "error-persist" -> {
                when(faxProviderClientFactory.getClient(config)).thenReturn(faxProviderClient);
                if ("error-persist".equals(scenario)) {
                    when(faxProviderClient.fetchFaxStatus(config, fax)).thenThrow(
                            new FaxProviderException("PRIVATE_BACKEND_PROVIDER", failure, 503));
                } else {
                    FaxJob updated = new FaxJob();
                    updated.setStatus(FaxJob.STATUS.COMPLETE);
                    when(faxProviderClient.fetchFaxStatus(config, fax)).thenReturn(updated);
                }
                doThrow(failure).when(results).persist(fax);
            }
            default -> throw new AssertionError("Unexpected test scenario");
        }
        try (var logs = io.github.carlos_emr.carlos.test.logging.LogCapture.forLogger(FaxStatusUpdater.class)) {
            faxStatusUpdater.updateStatus();
            assertThat(logs.messages()).anyMatch(message -> message.contains("Exception"));
            assertThat(logs.messages().toString()).doesNotContain("PRIVATE_BACKEND");
            assertThat(logs.events()).isNotEmpty().allMatch(event -> event.getThrown() == null);
        }
        if (!"status-persist".equals(scenario)) {
            assertThat(fax.getStatus()).isEqualTo(FaxJob.STATUS.SENT);
        }
    }

    private static final String FAX_LINE_A = "6045551234";
    private static final String FAX_LINE_B = "6045559999";
    private static final String FAX_LINE_C = "6045550000";
    private static final String FAX_LINE_D = "6045551111";
    private static final String FAX_LINE_E = "6045552222";
    private static final String FAX_LINE_F = "6045553333";
    private static final String FAX_LINE_G = "6045554444";
    private static final String FAX_LINE_H = "6045555555";

    private FaxJobDao faxJobDao;
    private FaxConfigDao faxConfigDao;
    private FaxProviderClientFactory faxProviderClientFactory;
    private FaxProviderClient faxProviderClient;
    private FaxPollResultWriter results;
    private FaxStatusUpdater faxStatusUpdater;

    @BeforeEach
    void setUp() {
        faxJobDao = mock(FaxJobDao.class);
        faxConfigDao = mock(FaxConfigDao.class);
        faxProviderClientFactory = mock(FaxProviderClientFactory.class);
        faxProviderClient = mock(FaxProviderClient.class);
        results = mock(FaxPollResultWriter.class);
        faxStatusUpdater = new FaxStatusUpdater(faxJobDao, faxConfigDao, faxProviderClientFactory, results);
    }

    @Test
    @DisplayName("should skip status polling when the line belongs to another account")
    void shouldSkipStatusPolling_whenLineBelongsToAnotherAccount() {
        FaxJob job = createFaxJob(1, FAX_LINE_A, FaxJob.STATUS.SENT, 100L);
        job.setUser("654321");
        when(faxJobDao.getInprogressFaxesByJobId()).thenReturn(Collections.singletonList(job));
        when(faxConfigDao.getConfigByNumber(FAX_LINE_A)).thenReturn(createActiveFaxConfig(1, FAX_LINE_A));

        faxStatusUpdater.updateStatus();

        verifyNoInteractions(faxProviderClientFactory);
        verify(results, never()).persist(any());
        assertThat(job.getStatus()).isEqualTo(FaxJob.STATUS.SENT);
    }

    @Test
    @DisplayName("should update status and statusString from provider response")
    void shouldUpdateStatusAndStatusString_fromProviderResponse() throws FaxProviderException {
        // Given
        FaxJob inProgressFax = createFaxJob(1, FAX_LINE_A, FaxJob.STATUS.SENT, 100L);
        when(faxJobDao.getInprogressFaxesByJobId()).thenReturn(Collections.singletonList(inProgressFax));

        FaxConfig activeConfig = createActiveFaxConfig(1, FAX_LINE_A);
        when(faxConfigDao.getConfigByNumber(FAX_LINE_A)).thenReturn(activeConfig);
        when(faxProviderClientFactory.getClient(activeConfig)).thenReturn(faxProviderClient);

        FaxJob updatedFromProvider = new FaxJob();
        updatedFromProvider.setStatus(FaxJob.STATUS.COMPLETE);
        updatedFromProvider.setStatusString("Delivered to recipient");
        when(faxProviderClient.fetchFaxStatus(activeConfig, inProgressFax)).thenReturn(updatedFromProvider);

        // When
        faxStatusUpdater.updateStatus();

        // Then
        assertThat(inProgressFax.getStatus()).isEqualTo(FaxJob.STATUS.COMPLETE);
        assertThat(inProgressFax.getStatusString()).isEqualTo("Delivered to recipient");
        verify(results).persist(inProgressFax);
    }

    @Test
    @DisplayName("should keep the current status for re-poll when the provider status is unrecognized")
    void shouldKeepCurrentStatus_whenProviderStatusUnrecognized() throws FaxProviderException {
        // Given: the provider answers Success but with a missing/unrecognized SentStatus,
        // which the client maps to UNKNOWN
        FaxJob inProgressFax = createFaxJob(1, FAX_LINE_A, FaxJob.STATUS.SENT, 100L);
        when(faxJobDao.getInprogressFaxesByJobId()).thenReturn(Collections.singletonList(inProgressFax));

        FaxConfig activeConfig = createActiveFaxConfig(1, FAX_LINE_A);
        when(faxConfigDao.getConfigByNumber(FAX_LINE_A)).thenReturn(activeConfig);
        when(faxProviderClientFactory.getClient(activeConfig)).thenReturn(faxProviderClient);

        FaxJob unrecognized = new FaxJob();
        unrecognized.setStatus(FaxJob.STATUS.UNKNOWN);
        unrecognized.setStatusString("Unknown SRFax status");
        when(faxProviderClient.fetchFaxStatus(activeConfig, inProgressFax)).thenReturn(unrecognized);

        // When
        faxStatusUpdater.updateStatus();

        // Then: UNKNOWN is never persisted - it would permanently drop the job out of the
        // in-progress polling set (which selects only SENT/WAITING) after one malformed response
        assertThat(inProgressFax.getStatus()).isEqualTo(FaxJob.STATUS.SENT);
        verify(results, never()).persist(any(FaxJob.class));
    }

    @Test
    @DisplayName("should mark fax as ERROR when FaxConfig is deleted")
    void shouldMarkFaxAsError_whenFaxConfigIsDeleted() {
        // Given
        FaxJob orphanedFax = createFaxJob(2, FAX_LINE_B, FaxJob.STATUS.SENT, 200L);
        when(faxJobDao.getInprogressFaxesByJobId()).thenReturn(Collections.singletonList(orphanedFax));
        when(faxConfigDao.getConfigByNumber(FAX_LINE_B)).thenReturn(null);

        // When
        faxStatusUpdater.updateStatus();

        // Then
        assertThat(orphanedFax.getStatus()).isEqualTo(FaxJob.STATUS.ERROR);
        assertThat(orphanedFax.getStatusString())
                .isEqualTo("Fax account configuration was deleted - cannot check status");
        verify(results).persist(orphanedFax);
    }

    @Test
    @DisplayName("should skip status check when FaxConfig account is inactive")
    void shouldSkipStatusCheck_whenFaxConfigAccountIsInactive() throws FaxProviderException {
        // Given
        FaxJob faxWithInactiveAccount = createFaxJob(3, FAX_LINE_C, FaxJob.STATUS.WAITING, 300L);
        when(faxJobDao.getInprogressFaxesByJobId())
                .thenReturn(Collections.singletonList(faxWithInactiveAccount));

        FaxConfig inactiveConfig = new FaxConfig();
        inactiveConfig.setProviderType(FaxConfig.ProviderType.SRFAX);
        inactiveConfig.setId(3);
        inactiveConfig.setFaxNumber(FAX_LINE_C);
        inactiveConfig.setActive(false);
        when(faxConfigDao.getConfigByNumber(FAX_LINE_C)).thenReturn(inactiveConfig);

        // When
        faxStatusUpdater.updateStatus();

        // Then
        verify(faxProviderClientFactory, never()).getClient(any());
        verify(faxProviderClient, never()).fetchFaxStatus(any(), any());
        verify(results, never()).persist(any());
    }

    @Test
    @DisplayName("should handle empty fax list gracefully")
    void shouldHandleEmptyFaxList_gracefully() {
        // Given
        when(faxJobDao.getInprogressFaxesByJobId()).thenReturn(Collections.emptyList());

        // When
        faxStatusUpdater.updateStatus();

        // Then
        verify(faxConfigDao, never()).getConfigByNumber(any());
        verify(results, never()).persist(any());
    }

    @Test
    @DisplayName("should continue processing remaining faxes when one status check fails")
    void shouldContinueProcessingRemainingFaxes_whenOneStatusCheckFails() throws FaxProviderException {
        // Given
        FaxJob failingFax = createFaxJob(10, FAX_LINE_D, FaxJob.STATUS.SENT, 1001L);
        FaxJob succeedingFax = createFaxJob(11, FAX_LINE_E, FaxJob.STATUS.SENT, 1002L);
        when(faxJobDao.getInprogressFaxesByJobId())
                .thenReturn(Arrays.asList(failingFax, succeedingFax));

        FaxConfig config1 = createActiveFaxConfig(10, FAX_LINE_D);
        FaxConfig config2 = createActiveFaxConfig(11, FAX_LINE_E);
        when(faxConfigDao.getConfigByNumber(FAX_LINE_D)).thenReturn(config1);
        when(faxConfigDao.getConfigByNumber(FAX_LINE_E)).thenReturn(config2);

        FaxProviderClient client1 = mock(FaxProviderClient.class);
        FaxProviderClient client2 = mock(FaxProviderClient.class);
        when(faxProviderClientFactory.getClient(config1)).thenReturn(client1);
        when(faxProviderClientFactory.getClient(config2)).thenReturn(client2);

        when(client1.fetchFaxStatus(config1, failingFax))
                .thenThrow(new FaxProviderException("Provider API timeout"));

        FaxJob updatedSecondFax = new FaxJob();
        updatedSecondFax.setStatus(FaxJob.STATUS.COMPLETE);
        updatedSecondFax.setStatusString("Sent successfully");
        when(client2.fetchFaxStatus(config2, succeedingFax)).thenReturn(updatedSecondFax);

        // When
        faxStatusUpdater.updateStatus();

        // Then - first fax status enum unchanged but statusString replaced, second fax fully updated
        assertThat(failingFax.getStatus()).isEqualTo(FaxJob.STATUS.SENT);
        assertThat(failingFax.getStatusString())
                .isEqualTo("Status check failed. Delivery status has not been confirmed.");
        assertThat(succeedingFax.getStatus()).isEqualTo(FaxJob.STATUS.COMPLETE);
        assertThat(succeedingFax.getStatusString()).isEqualTo("Sent successfully");
        verify(results).persist(failingFax);
        verify(results).persist(succeedingFax);
    }

    @Test
    @DisplayName("should process multiple faxes from different accounts")
    void shouldProcessMultipleFaxes_fromDifferentAccounts() throws FaxProviderException {
        // Given
        FaxJob fax1 = createFaxJob(20, FAX_LINE_D, FaxJob.STATUS.SENT, 2001L);
        FaxJob fax2 = createFaxJob(21, FAX_LINE_E, FaxJob.STATUS.WAITING, 2002L);
        when(faxJobDao.getInprogressFaxesByJobId()).thenReturn(Arrays.asList(fax1, fax2));

        FaxConfig config1 = createActiveFaxConfig(20, FAX_LINE_D);
        FaxConfig config2 = createActiveFaxConfig(21, FAX_LINE_E);
        when(faxConfigDao.getConfigByNumber(FAX_LINE_D)).thenReturn(config1);
        when(faxConfigDao.getConfigByNumber(FAX_LINE_E)).thenReturn(config2);

        FaxProviderClient client1 = mock(FaxProviderClient.class);
        FaxProviderClient client2 = mock(FaxProviderClient.class);
        when(faxProviderClientFactory.getClient(config1)).thenReturn(client1);
        when(faxProviderClientFactory.getClient(config2)).thenReturn(client2);

        FaxJob updated1 = new FaxJob();
        updated1.setStatus(FaxJob.STATUS.COMPLETE);
        updated1.setStatusString("Delivered");
        when(client1.fetchFaxStatus(config1, fax1)).thenReturn(updated1);

        FaxJob updated2 = new FaxJob();
        updated2.setStatus(FaxJob.STATUS.ERROR);
        updated2.setStatusString("Invalid fax number");
        when(client2.fetchFaxStatus(config2, fax2)).thenReturn(updated2);

        // When
        faxStatusUpdater.updateStatus();

        // Then
        assertThat(fax1.getStatus()).isEqualTo(FaxJob.STATUS.COMPLETE);
        assertThat(fax1.getStatusString()).isEqualTo("Delivered");
        assertThat(fax2.getStatus()).isEqualTo(FaxJob.STATUS.ERROR);
        assertThat(fax2.getStatusString()).isEqualTo("Invalid fax number");
        verify(results).persist(fax1);
        verify(results).persist(fax2);
    }

    @Test
    @DisplayName("should continue processing when RuntimeException occurs for one fax")
    void shouldContinueProcessing_whenRuntimeExceptionOccursForOneFax() throws FaxProviderException {
        // Given
        FaxJob crashingFax = createFaxJob(30, FAX_LINE_F, FaxJob.STATUS.SENT, 3001L);
        FaxJob normalFax = createFaxJob(31, FAX_LINE_G, FaxJob.STATUS.SENT, 3002L);
        when(faxJobDao.getInprogressFaxesByJobId())
                .thenReturn(Arrays.asList(crashingFax, normalFax));

        when(faxConfigDao.getConfigByNumber(FAX_LINE_F))
                .thenThrow(new RuntimeException("Database connection lost"));

        FaxConfig config2 = createActiveFaxConfig(31, FAX_LINE_G);
        when(faxConfigDao.getConfigByNumber(FAX_LINE_G)).thenReturn(config2);
        when(faxProviderClientFactory.getClient(config2)).thenReturn(faxProviderClient);

        FaxJob updated = new FaxJob();
        updated.setStatus(FaxJob.STATUS.COMPLETE);
        updated.setStatusString("OK");
        when(faxProviderClient.fetchFaxStatus(config2, normalFax)).thenReturn(updated);

        // When
        faxStatusUpdater.updateStatus();

        // Then - second fax still processed despite first crashing
        assertThat(normalFax.getStatus()).isEqualTo(FaxJob.STATUS.COMPLETE);
        assertThat(normalFax.getStatusString()).isEqualTo("OK");
        verify(results).persist(normalFax);
    }

    @Test
    @DisplayName("should preserve fax status enum but replace statusString with failure info when provider exception occurs")
    void shouldPreserveFaxStatusButReplaceStatusString_whenProviderExceptionOccurs() throws FaxProviderException {
        // Given
        FaxJob fax = createFaxJob(40, FAX_LINE_H, FaxJob.STATUS.SENT, 4001L);
        fax.setStatusString("Queued for delivery");
        when(faxJobDao.getInprogressFaxesByJobId()).thenReturn(Collections.singletonList(fax));

        FaxConfig config = createActiveFaxConfig(40, FAX_LINE_H);
        when(faxConfigDao.getConfigByNumber(FAX_LINE_H)).thenReturn(config);
        when(faxProviderClientFactory.getClient(config)).thenReturn(faxProviderClient);
        when(faxProviderClient.fetchFaxStatus(config, fax))
                .thenThrow(new FaxProviderException("PRIVATE_STATUS_MESSAGE", new IllegalStateException("PRIVATE_STATUS_CAUSE")));

        // When: provider details must not enter persisted UI status or diagnostic logs.
        try (var logs = io.github.carlos_emr.carlos.test.logging.LogCapture.forLogger(FaxStatusUpdater.class)) {
            faxStatusUpdater.updateStatus();
            assertThat(logs.messages()).anyMatch(message -> message.contains("Failed to update fax status"));
            assertThat(logs.messages().toString()).doesNotContain("PRIVATE_STATUS");
            assertThat(logs.events()).allMatch(event -> event.getThrown() == null);
        }

        // Then - status enum unchanged, statusString replaced (not appended) to prevent unbounded growth
        assertThat(fax.getStatus()).isEqualTo(FaxJob.STATUS.SENT);
        assertThat(fax.getStatusString())
                .isEqualTo("Status check failed. Delivery status has not been confirmed.");
        verify(results).persist(fax);
    }

    @Test
    @DisplayName("should skip fax and continue processing when IllegalStateException occurs from credential decryption")
    void shouldSkipFaxAndContinue_whenIllegalStateExceptionOccurs() throws FaxProviderException {
        // Given: Two faxes - first account's credential decryption fails
        FaxJob decryptFailFax = createFaxJob(50, FAX_LINE_D, FaxJob.STATUS.SENT, 5001L);
        FaxJob normalFax = createFaxJob(51, FAX_LINE_E, FaxJob.STATUS.SENT, 5002L);
        when(faxJobDao.getInprogressFaxesByJobId())
                .thenReturn(Arrays.asList(decryptFailFax, normalFax));

        FaxConfig badConfig = createActiveFaxConfig(50, FAX_LINE_D);
        when(faxConfigDao.getConfigByNumber(FAX_LINE_D)).thenReturn(badConfig);
        // IllegalStateException from FaxConfig.getPasswd() → decryptField failure
        when(faxProviderClientFactory.getClient(badConfig))
                .thenThrow(new IllegalStateException("Failed to decrypt faxPasswd"));

        FaxConfig goodConfig = createActiveFaxConfig(51, FAX_LINE_E);
        when(faxConfigDao.getConfigByNumber(FAX_LINE_E)).thenReturn(goodConfig);
        when(faxProviderClientFactory.getClient(goodConfig)).thenReturn(faxProviderClient);

        FaxJob updated = new FaxJob();
        updated.setStatus(FaxJob.STATUS.COMPLETE);
        updated.setStatusString("Delivered");
        when(faxProviderClient.fetchFaxStatus(goodConfig, normalFax)).thenReturn(updated);

        // When
        faxStatusUpdater.updateStatus();

        // Then: Second fax processed successfully despite first fax's credential failure
        assertThat(normalFax.getStatus()).isEqualTo(FaxJob.STATUS.COMPLETE);
        assertThat(normalFax.getStatusString()).isEqualTo("Delivered");
        verify(results).persist(normalFax);
        // First fax status should remain unchanged (SENT) - no merge called
        assertThat(decryptFailFax.getStatus()).isEqualTo(FaxJob.STATUS.SENT);
    }

    @Test
    @DisplayName("should continue processing remaining faxes when merge throws RuntimeException")
    void shouldContinueProcessingRemainingFaxes_whenMergeThrowsRuntimeException() throws FaxProviderException {
        // Given: Two faxes - merge will fail for the first, succeed for the second
        FaxJob firstFax = createFaxJob(60, FAX_LINE_D, FaxJob.STATUS.SENT, 6001L);
        FaxJob secondFax = createFaxJob(61, FAX_LINE_E, FaxJob.STATUS.SENT, 6002L);
        when(faxJobDao.getInprogressFaxesByJobId())
                .thenReturn(Arrays.asList(firstFax, secondFax));

        FaxConfig config1 = createActiveFaxConfig(60, FAX_LINE_D);
        FaxConfig config2 = createActiveFaxConfig(61, FAX_LINE_E);
        when(faxConfigDao.getConfigByNumber(FAX_LINE_D)).thenReturn(config1);
        when(faxConfigDao.getConfigByNumber(FAX_LINE_E)).thenReturn(config2);

        FaxProviderClient client1 = mock(FaxProviderClient.class);
        FaxProviderClient client2 = mock(FaxProviderClient.class);
        when(faxProviderClientFactory.getClient(config1)).thenReturn(client1);
        when(faxProviderClientFactory.getClient(config2)).thenReturn(client2);

        FaxJob updated1 = new FaxJob();
        updated1.setStatus(FaxJob.STATUS.COMPLETE);
        updated1.setStatusString("Delivered");
        when(client1.fetchFaxStatus(config1, firstFax)).thenReturn(updated1);

        FaxJob updated2 = new FaxJob();
        updated2.setStatus(FaxJob.STATUS.COMPLETE);
        updated2.setStatusString("Delivered");
        when(client2.fetchFaxStatus(config2, secondFax)).thenReturn(updated2);

        // Make merge throw RuntimeException on first call, succeed on second
        doThrow(new RuntimeException("Database connection lost during merge"))
                .when(results).persist(firstFax);
        doNothing().when(results).persist(secondFax);

        // When
        faxStatusUpdater.updateStatus();

        // Then: Both faxes should have been polled for status from the provider
        verify(client1).fetchFaxStatus(config1, firstFax);
        verify(client2).fetchFaxStatus(config2, secondFax);

        // Then: merge was attempted for both faxes (first threw, second succeeded)
        verify(results).persist(firstFax);
        verify(results).persist(secondFax);

        // Then: Both faxes had their status updated from provider response
        // (even though first fax's merge failed, the in-memory object was updated)
        assertThat(firstFax.getStatus()).isEqualTo(FaxJob.STATUS.COMPLETE);
        assertThat(secondFax.getStatus()).isEqualTo(FaxJob.STATUS.COMPLETE);
        assertThat(secondFax.getStatusString()).isEqualTo("Delivered");
    }

    @Test
    void shouldChartDeliveryOnce_whenTransportConfirmsAfterQueueAndPollIsRepeated() throws FaxProviderException {
        var logs = mock(FaxClientLogDao.class);
        var forms = mock(EFormDataDao.class);
        var chart = mock(CaseManagementManager.class);
        var writer = new FaxPollResultWriter(faxJobDao, logs, forms, chart, mock(EctProgramManager.class), mock(SecRoleDao.class));
        var updater = new FaxStatusUpdater(faxJobDao, faxConfigDao, faxProviderClientFactory, writer);
        var job = createFaxJob(51, FAX_LINE_A, FaxJob.STATUS.SENT, 100L);
        job.setDirection(FaxJob.Direction.OUT);
        job.setDemographicNo(42);
        job.setRecipient("Clinic");
        job.setDestination("16045550101");
        job.setStamp(new java.util.Date());
        job.setOscarUser("999998");
        var audit = new FaxClientLog();
        audit.setTransactionType("EFORM");
        audit.setRequestId(7);
        audit.setProviderNo("999998");
        var form = new EFormData();
        form.setFormName("Referral");
        form.setDemographicId(42);
        when(forms.find(7)).thenReturn(form);
        when(logs.findClientLogbyFaxId(51)).thenReturn(audit);
        when(faxJobDao.findForUpdate(51)).thenReturn(job);
        when(chart.saveNoteSimpleReturnID(any())).thenReturn(73L);

        var config = createActiveFaxConfig(1, FAX_LINE_A);
        when(faxConfigDao.getConfigByNumber(FAX_LINE_A)).thenReturn(config);
        when(faxProviderClientFactory.getClient(config)).thenReturn(faxProviderClient);
        var pending = new FaxJob(job);
        pending.setId(51);
        when(faxJobDao.getInprogressFaxesByJobId()).thenReturn(Collections.singletonList(pending));
        var confirmed = new FaxJob(job);
        confirmed.setStatus(FaxJob.STATUS.COMPLETE);
        confirmed.setStatusString("Sent");
        when(faxProviderClient.fetchFaxStatus(config, pending)).thenReturn(pending, confirmed);

        updater.updateStatus();
        verifyNoInteractions(chart);
        updater.updateStatus();
        assertThat(job.getStatus()).isEqualTo(FaxJob.STATUS.COMPLETE);
        var note = org.mockito.ArgumentCaptor.forClass(CaseManagementNote.class);
        verify(chart).saveNoteSimpleReturnID(note.capture());
        assertThat(note.getValue().getDemographic_no()).isEqualTo("42");
        assertThat(note.getValue().getProviderNo()).isEqualTo("999998");
        assertThat(note.getValue().getNote()).contains("delivery confirmed", "Referral", "Clinic (16045550101)", "fax #51");
        verify(chart).saveNoteLink(org.mockito.ArgumentMatchers.argThat(link ->
                CaseManagementNoteLink.EFORMDATA.equals(link.getTableName())
                        && link.getTableId() == 7L && link.getNoteId() == 73L && "fax:51".equals(link.getOtherId())));

        // A late status from an overlapping poll cannot undo completion or file another note.
        pending.setStatus(FaxJob.STATUS.SENT);
        writer.persist(pending);
        pending.setStatus(FaxJob.STATUS.COMPLETE);
        writer.persist(pending);
        assertThat(job.getStatus()).isEqualTo(FaxJob.STATUS.COMPLETE);
        when(chart.getLatestLinkByTableId(CaseManagementNoteLink.EFORMDATA, 7L, "fax:51"))
                .thenReturn(new CaseManagementNoteLink());
        job.setStatus(FaxJob.STATUS.SENT);
        writer.persist(pending);
        verify(chart, times(1)).saveNoteSimpleReturnID(any());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"reassigned", "other-module", "different-job", "error"})
    void shouldSkipDeliveryNote_whenBindingOrDeliveryUnconfirmed(String scenario) {
        var logs = mock(FaxClientLogDao.class);
        var forms = mock(EFormDataDao.class);
        var chart = mock(CaseManagementManager.class);
        var writer = new FaxPollResultWriter(faxJobDao, logs, forms, chart, mock(EctProgramManager.class), mock(SecRoleDao.class));
        var job = createFaxJob(51, FAX_LINE_A, FaxJob.STATUS.SENT, 100L);
        job.setDirection(FaxJob.Direction.OUT);
        job.setDemographicNo(42);
        job.setDestination("16045550101");
        job.setStamp(new java.util.Date());
        job.setOscarUser("999998");
        when(faxJobDao.findForUpdate(51)).thenReturn(job);
        if (scenario.equals("reassigned") || scenario.equals("other-module")) {
            var audit = new FaxClientLog();
            audit.setTransactionType(scenario.equals("reassigned") ? "EFORM" : "DOCUMENT");
            audit.setRequestId(7);
            audit.setProviderNo("999998");
            when(logs.findClientLogbyFaxId(51)).thenReturn(audit);
        }
        if (scenario.equals("reassigned")) {
            var form = new EFormData();
            form.setDemographicId(43);
            form.setFormName("Referral");
            when(forms.find(7)).thenReturn(form);
        }
        writer.persist(createFaxJob(51, FAX_LINE_A, scenario.equals("error") ? FaxJob.STATUS.ERROR : FaxJob.STATUS.COMPLETE,
                scenario.equals("different-job") ? 101L : 100L));
        verifyNoInteractions(chart);
    }

    // -- helper methods --

    private FaxJob createFaxJob(Integer id, String faxLine, FaxJob.STATUS status, Long jobId) {
        FaxJob faxJob = new FaxJob();
        faxJob.setId(id);
        faxJob.setFax_line(faxLine);
        faxJob.setUser("123456");
        faxJob.setStatus(status);
        faxJob.setJobId(jobId);
        return faxJob;
    }

    private FaxConfig createActiveFaxConfig(Integer id, String faxNumber) {
        FaxConfig config = new FaxConfig();
        config.setProviderType(FaxConfig.ProviderType.SRFAX);
        config.setId(id);
        config.setFaxNumber(faxNumber);
        config.setFaxUser("123456");
        config.setActive(true);
        return config;
    }

    @Test
    void shouldLeaveDeliveryUnconfirmed_whenProviderIsRetired() {
        var job = createFaxJob(41, "4165550100", FaxJob.STATUS.SENT, 62L);
        var account = createActiveFaxConfig(2, "4165550100");
        account.setProviderType(FaxConfig.ProviderType.MIDDLEWARE);
        when(faxJobDao.getInprogressFaxesByJobId()).thenReturn(java.util.Collections.singletonList(job));
        when(faxConfigDao.getConfigByNumber("4165550100")).thenReturn(account);

        faxStatusUpdater.updateStatus();

        org.mockito.Mockito.verifyNoInteractions(faxProviderClientFactory);
        org.mockito.Mockito.verify(results, org.mockito.Mockito.never()).persist(job);
        org.assertj.core.api.Assertions.assertThat(job.getStatus()).isEqualTo(FaxJob.STATUS.SENT);
    }

    @Test
    void shouldKeepDeliveryUnconfirmed_whenLineBecomesAmbiguousAfterSweep() {
        var job = createFaxJob(42, "14165550100", FaxJob.STATUS.SENT, 63L);
        when(faxJobDao.getInprogressFaxesByJobId()).thenReturn(java.util.Collections.singletonList(job));
        when(faxConfigDao.findAll(null, null)).thenReturn(java.util.List.of(
                createActiveFaxConfig(1, "4165550100"), createActiveFaxConfig(2, "14165550100")));
        faxStatusUpdater.updateStatus();
        org.mockito.Mockito.verifyNoInteractions(faxProviderClientFactory);
        org.mockito.Mockito.verify(results, org.mockito.Mockito.never()).persist(job);
        org.assertj.core.api.Assertions.assertThat(job.getStatus()).isEqualTo(FaxJob.STATUS.SENT);
    }

    @Test
    void shouldRecheckBlockedLines_whenAnotherLineBecomesAmbiguousDuringSweep() {
        FaxJob orphan = createFaxJob(43, FAX_LINE_A, FaxJob.STATUS.SENT, 64L);
        FaxJob ambiguous = createFaxJob(44, FAX_LINE_B, FaxJob.STATUS.SENT, 65L);
        when(faxJobDao.getInprogressFaxesByJobId()).thenReturn(Arrays.asList(orphan, ambiguous));
        when(faxConfigDao.findAll(null, null)).thenReturn(Collections.emptyList())
                .thenReturn(Arrays.asList(createActiveFaxConfig(1, FAX_LINE_B), createActiveFaxConfig(2, FAX_LINE_B)));

        faxStatusUpdater.updateStatus();

        verify(results).persist(orphan);
        verify(results, never()).persist(ambiguous);
        assertThat(ambiguous.getStatus()).isEqualTo(FaxJob.STATUS.SENT);
    }

    @Test
    void shouldRecheckEachAccount_whenAnActiveLineIsSuspendedDuringSweep() throws FaxProviderException {
        FaxJob active1 = createFaxJob(70, FAX_LINE_A, FaxJob.STATUS.SENT, 7001L);
        FaxJob active2 = createFaxJob(71, FAX_LINE_A, FaxJob.STATUS.SENT, 7002L);
        FaxJob orphan1 = createFaxJob(72, FAX_LINE_B, FaxJob.STATUS.SENT, 7003L);
        FaxJob orphan2 = createFaxJob(73, FAX_LINE_B, FaxJob.STATUS.SENT, 7004L);
        when(faxJobDao.getInprogressFaxesByJobId()).thenReturn(Arrays.asList(active1, active2, orphan1, orphan2));

        FaxConfig activeConfig = createActiveFaxConfig(1, FAX_LINE_A);
        FaxConfig suspendedConfig = createActiveFaxConfig(1, FAX_LINE_A);
        suspendedConfig.setActive(false);
        when(faxConfigDao.getConfigByNumber(FAX_LINE_A)).thenReturn(activeConfig, suspendedConfig);
        when(faxConfigDao.getConfigByNumber(FAX_LINE_B)).thenReturn(null);
        when(faxConfigDao.findAll(null, null)).thenReturn(Collections.singletonList(activeConfig));
        when(faxProviderClientFactory.getClient(activeConfig)).thenReturn(faxProviderClient);

        FaxJob complete = new FaxJob();
        complete.setStatus(FaxJob.STATUS.COMPLETE);
        complete.setStatusString("Delivered");
        when(faxProviderClient.fetchFaxStatus(activeConfig, active1)).thenReturn(complete);

        faxStatusUpdater.updateStatus();

        verify(results).persist(active1);
        verify(faxProviderClient, never()).fetchFaxStatus(any(), org.mockito.ArgumentMatchers.eq(active2));
        verify(results, never()).persist(active2);
        verify(faxConfigDao, times(2)).getConfigByNumber(FAX_LINE_B);
        verify(faxConfigDao, times(2)).findAll(null, null);
    }

    @Test
    void shouldSaveChangedMessage_whenDeliveryStatusStaysTheSame() throws FaxProviderException {
        FaxJob job = createFaxJob(82, FAX_LINE_A, FaxJob.STATUS.SENT, 8003L);
        job.setStatusString("In queue");
        FaxConfig config = createActiveFaxConfig(1, FAX_LINE_A);
        when(faxJobDao.getInprogressFaxesByJobId()).thenReturn(Collections.singletonList(job));
        when(faxConfigDao.getConfigByNumber(FAX_LINE_A)).thenReturn(config);
        when(faxProviderClientFactory.getClient(config)).thenReturn(faxProviderClient);
        FaxJob updated = new FaxJob();
        updated.setStatus(FaxJob.STATUS.SENT);
        updated.setStatusString("Dialling");
        when(faxProviderClient.fetchFaxStatus(config, job)).thenReturn(updated);

        faxStatusUpdater.updateStatus();

        verify(results).persist(job);
        assertThat(job.getStatusString()).isEqualTo("Dialling");
    }

    @Test
    @DisplayName("should skip merge when provider status and error message are unchanged")
    void shouldSkipMerge_whenStatusOrErrorMessageIsUnchanged() throws FaxProviderException {
        FaxJob stillSent = createFaxJob(80, FAX_LINE_A, FaxJob.STATUS.SENT, 8001L);
        stillSent.setStatusString("In queue");
        FaxJob alreadyErrored = createFaxJob(81, FAX_LINE_A, FaxJob.STATUS.SENT, 8002L);
        alreadyErrored.setStatusString("Status check failed. Delivery status has not been confirmed.");

        when(faxJobDao.getInprogressFaxesByJobId()).thenReturn(Arrays.asList(stillSent, alreadyErrored));
        FaxConfig activeConfig = createActiveFaxConfig(1, FAX_LINE_A);
        when(faxConfigDao.getConfigByNumber(FAX_LINE_A)).thenReturn(activeConfig);
        when(faxProviderClientFactory.getClient(activeConfig)).thenReturn(faxProviderClient);

        FaxJob unchanged = new FaxJob();
        unchanged.setStatus(FaxJob.STATUS.SENT);
        unchanged.setStatusString("In queue");
        when(faxProviderClient.fetchFaxStatus(activeConfig, stillSent)).thenReturn(unchanged);
        when(faxProviderClient.fetchFaxStatus(activeConfig, alreadyErrored))
                .thenThrow(new FaxProviderException("Still down", 503));

        faxStatusUpdater.updateStatus();

        verify(results, never()).persist(any());
    }
}
