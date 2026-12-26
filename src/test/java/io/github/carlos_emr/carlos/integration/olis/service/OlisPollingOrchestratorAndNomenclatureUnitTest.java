/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.olis.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.integration.cms.dto.CmsCallScope;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsEventResult;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsPatientContext;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsUserContext;
import io.github.carlos_emr.carlos.integration.cms.service.ContextManagementService;
import io.github.carlos_emr.carlos.integration.dhdr.dto.PcoiViewletLaunch;
import io.github.carlos_emr.carlos.integration.dhdr.service.PcoiViewletLaunchResolver;
import io.github.carlos_emr.carlos.integration.dhdr.service.PcoiViewletMessageParser;
import io.github.carlos_emr.carlos.integration.olis.config.OlisFeatureAvailability;
import io.github.carlos_emr.carlos.integration.olis.config.OlisTransportException;
import io.github.carlos_emr.carlos.integration.olis.config.OlisValidationException;
import io.github.carlos_emr.carlos.integration.olis.consent.OlisConsentOverrideCoordinator;
import io.github.carlos_emr.carlos.integration.olis.crypto.OlisCredentialVaultService;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisConfigDao;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisPollLockDao;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisPollRunDao;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisProviderPollStateDao;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisRequestNomenclatureDao;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisResultNomenclatureDao;
import io.github.carlos_emr.carlos.integration.olis.fhir.OlisFhirConsentDetector;
import io.github.carlos_emr.carlos.integration.olis.fhir.OlisFhirQueryClient;
import io.github.carlos_emr.carlos.integration.olis.fhir.OlisFhirQueryCriteria;
import io.github.carlos_emr.carlos.integration.olis.fhir.OlisFhirQueryResult;
import io.github.carlos_emr.carlos.integration.olis.hl7.OlisHl7QueryBuilder;
import io.github.carlos_emr.carlos.integration.olis.hl7.OlisHl7QueryRequest;
import io.github.carlos_emr.carlos.integration.olis.model.OlisAlertEvent;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConfig;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConsentOverrideLog;
import io.github.carlos_emr.carlos.integration.olis.model.OlisPollRun;
import io.github.carlos_emr.carlos.integration.olis.model.OlisProviderPollState;
import io.github.carlos_emr.carlos.integration.olis.model.OlisRequestNomenclature;
import io.github.carlos_emr.carlos.integration.olis.model.OlisResultNomenclature;
import io.github.carlos_emr.carlos.integration.olis.model.OlisTransactionLog;
import io.github.carlos_emr.carlos.integration.olis.nomenclature.OlisNomenclatureImportResult;
import io.github.carlos_emr.carlos.integration.olis.nomenclature.OlisNomenclatureLoaderService;
import io.github.carlos_emr.carlos.integration.olis.schedule.OlisPollingBootstrap;
import io.github.carlos_emr.carlos.integration.olis.soap.OlisSoapResponse;
import io.github.carlos_emr.carlos.integration.olis.soap.OlisSoapTransport;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdLaunchParameters;
import io.github.carlos_emr.carlos.integration.pcoi.PcoiConsentCodes;
import io.github.carlos_emr.carlos.integration.pcoi.PcoiFramePolicyResolver;
import io.github.carlos_emr.carlos.integration.pcoi.PcoiViewletSettings;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationContext;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;

/**
 * Unit tests for {@link OlisPollingOrchestrator}, {@link OlisPollingBootstrap},
 * {@link OlisNomenclatureLoaderService}, and {@link OlisConsentOverrideCoordinator}.
 *
 * @since 2026-12-20
 */
@Tag("unit")
@DisplayName("OLIS Polling Orchestrator, Nomenclature Loader & Consent Coordinator")
class OlisPollingOrchestratorAndNomenclatureUnitTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-12-20T18:00:00Z");

    @Test
    void shouldExecuteZeroDbQueriesAndNoThreads_whenBillRegionIsNotOntario() {
        OlisFeatureAvailability bcGuard = new OlisFeatureAvailability(() -> "BC");
        assertThat(bcGuard.isAvailable()).isFalse();

        OlisConfigDao configDao = mock(OlisConfigDao.class);
        OlisProviderPollStateDao stateDao = mock(OlisProviderPollStateDao.class);
        OlisPollLockDao lockDao = mock(OlisPollLockDao.class);
        OlisPollRunDao runDao = mock(OlisPollRunDao.class);
        OlisQueryGateway gateway = mock(OlisQueryGateway.class);
        OlisAuditLogService audit = mock(OlisAuditLogService.class);
        SecurityInfoManager sec = mock(SecurityInfoManager.class);

        OlisPollingOrchestrator orchestrator = new OlisPollingOrchestrator(
                bcGuard, configDao, stateDao, lockDao, runDao, gateway, audit, sec,
                noOpTransactionManager(), Clock.fixed(FIXED_NOW, ZoneOffset.UTC));

        assertThat(orchestrator.runScheduledPoll()).isNull();
        verifyNoInteractions(configDao, stateDao, lockDao, runDao, gateway, audit);

        OlisPollingBootstrap bootstrap = new OlisPollingBootstrap(bcGuard);
        ApplicationContext appCtx = mock(ApplicationContext.class);
        bootstrap.setApplicationContext(appCtx);
        bootstrap.start();
        assertThat(bootstrap.isRunning()).isFalse();
        verifyNoInteractions(appCtx);
    }

    @Test
    void shouldHaltRemainingTargetsAsPartialAndReleaseLease_whenLeaseRenewalFailsMidBatch() {
        OlisFeatureAvailability onGuard = new OlisFeatureAvailability(() -> "ON");
        OlisConfigDao configDao = mock(OlisConfigDao.class);
        OlisProviderPollStateDao stateDao = mock(OlisProviderPollStateDao.class);
        OlisPollLockDao lockDao = mock(OlisPollLockDao.class);
        OlisPollRunDao runDao = mock(OlisPollRunDao.class);
        OlisQueryGateway gateway = mock(OlisQueryGateway.class);
        OlisAuditLogService audit = mock(OlisAuditLogService.class);
        SecurityInfoManager sec = mock(SecurityInfoManager.class);

        OlisConfig cfg = new OlisConfig();
        cfg.setEnabled(true);
        cfg.setHl7SoapEnabled(true);
        cfg.setOutageAlertThreshold(3);
        when(configDao.findSingleton()).thenReturn(Optional.of(cfg));
        when(configDao.findSingletonForUpdate()).thenReturn(Optional.of(cfg));
        when(configDao.saveOrUpdate(any())).thenAnswer(inv -> inv.getArgument(0));
        when(runDao.saveOrUpdate(any())).thenAnswer(inv -> inv.getArgument(0));

        OlisProviderPollState t1 = target(1L, OlisProviderPollState.SCOPE_PROVIDER_Z04, "MDL", "FAKE-MD-1");
        OlisProviderPollState t2 = target(2L, OlisProviderPollState.SCOPE_FACILITY_Z06, "FAC", "FAKE-FAC-2");
        when(stateDao.findEnabledTargets()).thenReturn(List.of(t1, t2));
        when(stateDao.find(1L)).thenReturn(t1);
        when(stateDao.saveOrUpdate(any())).thenAnswer(inv -> inv.getArgument(0));

        when(lockDao.tryAcquireLease(any(), any(), any(), any(), any())).thenReturn(true);
        when(lockDao.renewLease(any(), any(), any(), any(), any())).thenReturn(true, false);

        when(gateway.executeSystemPollQuery(any(OlisHl7QueryRequest.class), eq("SYSTEM")))
                .thenReturn(new OlisSoapResponse(true, 200, "FAKE-SRV-1", "MSH|FAKE", null, null, 15L));

        OlisPollingOrchestrator orchestrator = new OlisPollingOrchestrator(
                onGuard, configDao, stateDao, lockDao, runDao, gateway, audit, sec,
                noOpTransactionManager(), Clock.fixed(FIXED_NOW, ZoneOffset.UTC),
                "node-test", 5,
                (payload, target, actor) -> new OlisPollIngestionCallback.IngestionPageSummary(2, 2, 0, null));

        OlisPollRun run = orchestrator.runScheduledPoll();

        assertThat(run.getStatus()).isEqualTo(OlisPollRun.RunStatus.PARTIAL.name());
        assertThat(run.getTargetsPolled()).isEqualTo(1);
        assertThat(run.getReportsIngested()).isEqualTo(2);
        assertThat(t1.getLastPollTimestamp()).isEqualTo(FIXED_NOW);
        verify(gateway, times(1)).executeSystemPollQuery(any(), eq("SYSTEM"));
        verify(lockDao, times(1)).releaseLease(any(), any(), any(), eq("SYSTEM"));
    }

    @Test
    void shouldFollowDscContinuationAndEmitOutageAlert_whenThresholdReached() {
        OlisFeatureAvailability onGuard = new OlisFeatureAvailability(() -> "ON");
        OlisConfigDao configDao = mock(OlisConfigDao.class);
        OlisProviderPollStateDao stateDao = mock(OlisProviderPollStateDao.class);
        OlisPollLockDao lockDao = mock(OlisPollLockDao.class);
        OlisPollRunDao runDao = mock(OlisPollRunDao.class);
        OlisQueryGateway gateway = mock(OlisQueryGateway.class);
        OlisAuditLogService audit = mock(OlisAuditLogService.class);
        SecurityInfoManager sec = mock(SecurityInfoManager.class);

        OlisConfig cfg = new OlisConfig();
        cfg.setEnabled(true);
        cfg.setHl7SoapEnabled(true);
        cfg.setOutageAlertThreshold(2);
        cfg.setConsecutiveFailureCount(1);
        when(configDao.findSingleton()).thenReturn(Optional.of(cfg));
        when(configDao.findSingletonForUpdate()).thenReturn(Optional.of(cfg));
        when(configDao.saveOrUpdate(any())).thenAnswer(inv -> inv.getArgument(0));
        when(runDao.saveOrUpdate(any())).thenAnswer(inv -> inv.getArgument(0));

        OlisProviderPollState t1 = target(10L, OlisProviderPollState.SCOPE_PROVIDER_Z04, "MDL", "FAKE-MD-10");
        when(stateDao.findEnabledTargets()).thenReturn(List.of(t1));
        when(stateDao.find(10L)).thenReturn(t1);
        when(stateDao.saveOrUpdate(any())).thenAnswer(inv -> inv.getArgument(0));
        when(lockDao.tryAcquireLease(any(), any(), any(), any(), any())).thenReturn(true);
        when(lockDao.renewLease(any(), any(), any(), any(), any())).thenReturn(true);

        when(gateway.executeSystemPollQuery(any(OlisHl7QueryRequest.class), eq("SYSTEM")))
                .thenThrow(new OlisTransportException("TLS_OR_SIGNATURE_ERROR", "WSS_ERR", "FAKE TLS error"));

        OlisPollingOrchestrator orchestrator = new OlisPollingOrchestrator(
                onGuard, configDao, stateDao, lockDao, runDao, gateway, audit, sec,
                noOpTransactionManager(), Clock.fixed(FIXED_NOW, ZoneOffset.UTC));

        OlisPollRun failedRun = orchestrator.runScheduledPoll();
        assertThat(failedRun.getStatus()).isEqualTo(OlisPollRun.RunStatus.FAILED.name());
        assertThat(cfg.getConsecutiveFailureCount()).isEqualTo(2);
        verify(audit).recordAlert(
                eq(OlisAlertEvent.AlertType.TLS_OR_SIGNATURE_ERROR),
                eq(OlisAlertEvent.Severity.CRITICAL),
                any(),
                eq("SYSTEM"));
    }

    @Test
    void shouldImportValidateAndLookupNomenclature_andNeutralizeSpreadsheetFormulas() {
        OlisRequestNomenclatureDao reqDao = mock(OlisRequestNomenclatureDao.class);
        OlisResultNomenclatureDao resDao = mock(OlisResultNomenclatureDao.class);
        SecurityInfoManager sec = mock(SecurityInfoManager.class);
        LoggedInInfo admin = mock(LoggedInInfo.class);
        when(admin.getLoggedInProviderNo()).thenReturn("999998");
        when(sec.hasPrivilege(admin, "_admin.olis", "w", null)).thenReturn(true);

        when(reqDao.upsert(any())).thenAnswer(inv -> inv.getArgument(0));
        when(resDao.upsert(any())).thenAnswer(inv -> inv.getArgument(0));

        OlisNomenclatureLoaderService loader = new OlisNomenclatureLoaderService(
                reqDao, resDao, sec, Clock.fixed(FIXED_NOW, ZoneOffset.UTC));

        byte[] tsv = ("code\tname\tcategory\tsort_key\tactive\n"
                + "FAKE-TR1\tFAKE Complete Blood Count\tHematology\t001\t1\n"
                + "FAKE-TR2\tFAKE Electrolytes\tChemistry\t002\t1\n").getBytes(StandardCharsets.UTF_8);

        OlisNomenclatureImportResult reqRes = loader.importRequestNomenclature(admin, tsv, "FAKE-2026.1");
        assertThat(reqRes.tableType()).isEqualTo("REQUEST");
        assertThat(reqRes.rowsUpserted()).isEqualTo(2);
        assertThat(reqRes.contentSha256()).hasSize(64);
        verify(reqDao, times(2)).upsert(any(OlisRequestNomenclature.class));

        byte[] resCsv = "code,name,category,units,active\n718-7,FAKE Hemoglobin,Hematology,g/L,true\n"
                .getBytes(StandardCharsets.UTF_8);
        OlisNomenclatureImportResult resImport = loader.importResultNomenclature(admin, resCsv, "FAKE-2026.1");
        assertThat(resImport.rowsUpserted()).isEqualTo(1);
        verify(resDao, times(1)).upsert(any(OlisResultNomenclature.class));

        OlisResultNomenclature stored = new OlisResultNomenclature();
        stored.setCode("718-7");
        stored.setName("FAKE Hemoglobin");
        stored.setActive(true);
        when(resDao.findByCode("718-7")).thenReturn(Optional.of(stored));
        assertThat(loader.findResultNameByCode("718-7")).contains("FAKE Hemoglobin");
        assertThat(loader.isValidResultCode("718-7")).isTrue();

        assertThat(OlisNomenclatureLoaderService.neutralizeSpreadsheetFormula("=CMD|' /C calc'!A0"))
                .startsWith("'=");
        assertThat(OlisNomenclatureLoaderService.neutralizeSpreadsheetFormula("Hemoglobin"))
                .isEqualTo("Hemoglobin");

        byte[] invalidUtf8 = new byte[]{(byte) 0xFF, (byte) 0xFE};
        assertThatThrownBy(() -> loader.importRequestNomenclature(admin, invalidUtf8, "FAKE-2026.1"))
                .isInstanceOf(OlisValidationException.class)
                .hasMessageContaining("UTF-8");

        when(sec.hasPrivilege(admin, "_admin.olis", "w", null)).thenReturn(false);
        assertThatThrownBy(() -> loader.importRequestNomenclature(admin, tsv, "FAKE-2026.1"))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_admin.olis)");
    }

    @Test
    void shouldCoordinateCmsAndSharedPcoiViewlet_andHashHubTopicInAuditLog() {
        ContextManagementService cms = mock(ContextManagementService.class);
        PcoiFramePolicyResolver framePolicy = mock(PcoiFramePolicyResolver.class);
        PcoiViewletLaunchResolver launchResolver = mock(PcoiViewletLaunchResolver.class);
        PcoiViewletMessageParser messageParser = new PcoiViewletMessageParser();
        OlisAuditLogService auditLog = mock(OlisAuditLogService.class);

        when(framePolicy.frameOrigins()).thenReturn(List.of("https://pcoi.pst.ehealthontario.ca"));
        CmsCallScope scope = mock(CmsCallScope.class);
        when(scope.providerNo()).thenReturn("999998");
        CmsUserContext userCtx = mock(CmsUserContext.class);
        CmsPatientContext patientCtx = mock(CmsPatientContext.class);

        CmsEventResult ack = CmsEventResult.notNeeded("OH.userLogin", "FAKE-CMS-TOPIC-77");
        when(cms.establishUserContext(scope, userCtx)).thenReturn(ack);
        when(cms.patientOpen(eq(scope), eq("FAKE-CMS-TOPIC-77"), eq(patientCtx), eq(42), any())).thenReturn(ack);
        when(cms.consentTargetChange(eq(scope), eq("FAKE-CMS-TOPIC-77"),
                eq(PcoiConsentCodes.OLIS_CONSENT_TARGET), eq(42))).thenReturn(ack);

        PcoiViewletLaunch launch = PcoiViewletLaunch.of(
                "https://pcoi.pst.ehealthontario.ca", "/viewlet",
                "https://pcoi.pst.ehealthontario.ca/viewlet?launch=FAKE-CMS-TOPIC-77");
        when(launchResolver.resolve(any(PcoiViewletSettings.class), any(OneIdLaunchParameters.class),
                eq("FAKE-CMS-TOPIC-77"))).thenReturn(launch);
        when(auditLog.recordConsentOverride(any(OlisConsentOverrideLog.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        OlisConsentOverrideCoordinator coordinator = new OlisConsentOverrideCoordinator(
                cms, framePolicy, launchResolver, messageParser, auditLog);

        OlisConsentOverrideCoordinator.PcoiSessionLaunchResult res = coordinator.initiateFhirPcoiOverride(
                scope, userCtx, patientCtx, 42,
                PcoiConsentCodes.BlockType.TEST_REQUEST_320,
                PcoiConsentCodes.ConsentBasis.PATIENT_EXPRESS,
                "FAKE patient gave verbal consent for lab review",
                new OlisConfig(),
                OneIdLaunchParameters.EMPTY,
                100L);

        assertThat(res.ready()).isTrue();
        assertThat(res.hubTopicHash()).hasSize(64).isNotEqualTo("FAKE-CMS-TOPIC-77");
        assertThat(res.auditRow().getCmsHubTopicHash()).isEqualTo(res.hubTopicHash());
        assertThat(res.frameOrigins()).containsExactly("https://pcoi.pst.ehealthontario.ca");
        verify(cms, never()).patientClose(any(), any(), any(), anyInt(), any());
    }

    @Test
    void shouldSilenceDisabledScheduledPoll_whileRecordingDisabledManualPoll() {
        OlisFeatureAvailability onGuard = new OlisFeatureAvailability(() -> "ON");
        OlisConfigDao configDao = mock(OlisConfigDao.class);
        OlisProviderPollStateDao stateDao = mock(OlisProviderPollStateDao.class);
        OlisPollLockDao lockDao = mock(OlisPollLockDao.class);
        OlisPollRunDao runDao = mock(OlisPollRunDao.class);
        OlisQueryGateway gateway = mock(OlisQueryGateway.class);
        OlisAuditLogService audit = mock(OlisAuditLogService.class);
        SecurityInfoManager sec = mock(SecurityInfoManager.class);

        OlisConfig disabledCfg = new OlisConfig();
        disabledCfg.setEnabled(false);
        disabledCfg.setHl7SoapEnabled(false);
        when(configDao.findSingleton()).thenReturn(Optional.of(disabledCfg));
        when(runDao.saveOrUpdate(any())).thenAnswer(inv -> inv.getArgument(0));

        OlisPollingOrchestrator orchestrator = new OlisPollingOrchestrator(
                onGuard, configDao, stateDao, lockDao, runDao, gateway, audit, sec,
                noOpTransactionManager(), Clock.fixed(FIXED_NOW, ZoneOffset.UTC));

        assertThat(orchestrator.runScheduledPoll()).isNull();
        verify(runDao, never()).saveOrUpdate(any());

        LoggedInInfo admin = mock(LoggedInInfo.class);
        when(admin.getLoggedInProviderNo()).thenReturn("999998");
        when(sec.hasPrivilege(admin, "_admin.olis", "w", null)).thenReturn(true);

        OlisPollRun manualRun = orchestrator.runManualPoll(admin);
        assertThat(manualRun).isNotNull();
        assertThat(manualRun.getStatus()).isEqualTo(OlisPollRun.RunStatus.DISABLED.name());
        assertThat(manualRun.getTriggerType()).isEqualTo(OlisPollRun.TriggerType.MANUAL.name());
        verify(runDao, times(1)).saveOrUpdate(any(OlisPollRun.class));
    }

    @Test
    void shouldHonorConfiguredPollInterval_whenResolvingDynamicSchedulerDelay() {
        OlisFeatureAvailability onGuard = new OlisFeatureAvailability(() -> "ON");
        OlisPollingOrchestrator orchestrator = mock(OlisPollingOrchestrator.class);
        OlisConfigDao configDao = mock(OlisConfigDao.class);

        OlisConfig cfg = new OlisConfig();
        cfg.setPollIntervalMinutes(45);
        when(configDao.findSingleton()).thenReturn(Optional.of(cfg));

        io.github.carlos_emr.carlos.integration.olis.schedule.OlisPollingScheduler scheduler =
                new io.github.carlos_emr.carlos.integration.olis.schedule.OlisPollingScheduler(
                        onGuard, orchestrator, configDao);
        assertThat(scheduler.resolvePollIntervalMillis()).isEqualTo(45L * 60_000L);
    }

    private static OlisProviderPollState target(Long id, String scopeType, String licenseType, String licenseNum) {
        OlisProviderPollState s = new OlisProviderPollState();
        s.setId(id);
        s.setScopeType(scopeType);
        s.setLicenseType(licenseType);
        s.setLicenseNumber(licenseNum);
        s.setEnabled(true);
        return s;
    }

    private static PlatformTransactionManager noOpTransactionManager() {
        return new PlatformTransactionManager() {
            @Override
            public TransactionStatus getTransaction(TransactionDefinition definition) {
                return new SimpleTransactionStatus();
            }

            @Override
            public void commit(TransactionStatus status) {
            }

            @Override
            public void rollback(TransactionStatus status) {
            }
        };
    }

    @Test
    void shouldRequireChartReadAndEnabledFhirBeforeSubmittingAQuery() {
        var configDao = mock(OlisConfigDao.class);
        var security = mock(SecurityInfoManager.class);
        var audit = mock(OlisAuditLogService.class);
        var client = mock(OlisFhirQueryClient.class);
        var login = mock(LoggedInInfo.class);
        var request = mock(HttpServletRequest.class);
        var criteria = mock(OlisFhirQueryCriteria.class);
        when(criteria.getDemographicNo()).thenReturn(555005);
        var gateway = new OlisQueryGateway(new OlisFeatureAvailability(() -> "ON"), configDao,
                mock(OlisCredentialVaultService.class), client, mock(OlisHl7QueryBuilder.class),
                mock(OlisSoapTransport.class), audit, mock(OlisConsentOverrideCoordinator.class), security);

        // Each right is needed: grant them one at a time and expect the next missing one to be named.
        for (String missing : List.of("_lab", "_olis", "_demographic")) {
            assertThatThrownBy(() -> gateway.executeFhirPatientQuery(request, login, criteria, null))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (" + missing + ")");
            when(security.hasPrivilege(login, missing, "r", "555005")).thenReturn(true);
        }
        assertThatThrownBy(() -> gateway.executeFhirPatientQuery(request, login, criteria, null))
                .isInstanceOf(SecurityException.class);
        verifyNoInteractions(configDao, client, audit);

        when(security.isAllowedAccessToPatientRecord(login, 555005)).thenReturn(true);
        OlisConfig disabled = new OlisConfig();
        disabled.setEnabled(true);
        disabled.setFhirEnabled(false);
        when(configDao.findSingleton()).thenReturn(Optional.of(disabled));
        assertThatThrownBy(() -> gateway.executeFhirPatientQuery(request, login, criteria, null))
                .isInstanceOfSatisfying(OlisTransportException.class,
                        error -> assertThat(error.getDiagnosticCode()).isEqualTo("FHIR_DISABLED"));
        verifyNoInteractions(client, audit);
    }

    @Test
    void shouldPreserveConsentBlocksAndAttachOnlyThePersistedTransactionId() {
        var configDao = mock(OlisConfigDao.class);
        var security = mock(SecurityInfoManager.class);
        var audit = mock(OlisAuditLogService.class);
        var client = mock(OlisFhirQueryClient.class);
        var login = mock(LoggedInInfo.class);
        var request = mock(HttpServletRequest.class);
        var criteria = mock(OlisFhirQueryCriteria.class);
        when(criteria.getDemographicNo()).thenReturn(555005);
        when(login.getLoggedInProviderNo()).thenReturn("999998");
        for (String right : List.of("_lab", "_olis", "_demographic")) {
            when(security.hasPrivilege(login, right, "r", "555005")).thenReturn(true);
        }
        when(security.isAllowedAccessToPatientRecord(login, 555005)).thenReturn(true);
        OlisConfig config = new OlisConfig();
        config.setEnabled(true);
        config.setFhirEnabled(true);
        config.setFhirServiceCode("OLIS");
        config.setFhirEndpointPath("/DiagnosticReport");
        when(configDao.findSingleton()).thenReturn(Optional.of(config));
        var block = new OlisFhirConsentDetector.ConsentDetectionResult(
                true, false, List.of("320"), List.of("Synthetic consent notice"));
        var outcome = OlisTransactionLog.Outcome.BLOCKED_320;
        var response = new OlisFhirQueryResult(outcome, 200, List.of(), List.of(), block,
                "FAKE-REQ", null, null, null, null, false, null, "320", 1, 0, 14L);
        when(client.executeQuery(request, login, criteria, "OLIS", "/DiagnosticReport", null)).thenReturn(response);
        var persisted = new OlisTransactionLog();
        persisted.setId(89L);
        when(audit.recordTransaction("999998", 555005, OlisTransactionLog.Transport.FHIR_R4,
                OlisQueryGateway.FHIR_QUERY_PROFILE, outcome, 200, "FAKE-REQ", null, null, null,
                "320", false, 0, 14L, null, "320")).thenReturn(persisted);
        var gateway = new OlisQueryGateway(new OlisFeatureAvailability(() -> "ON"), configDao,
                mock(OlisCredentialVaultService.class), client, mock(OlisHl7QueryBuilder.class),
                mock(OlisSoapTransport.class), audit, mock(OlisConsentOverrideCoordinator.class), security);

        OlisFhirQueryResult actual = gateway.executeFhirPatientQuery(request, login, criteria, null);

        assertThat(actual.transactionLogId()).isEqualTo(89L);
        assertThat(actual.consentDetection()).isEqualTo(block);
        assertThat(actual.outcome()).isEqualTo(outcome);
        assertThat(actual.diagnosticReports()).isEmpty();
        assertThat(response.transactionLogId()).isNull();
    }
}
