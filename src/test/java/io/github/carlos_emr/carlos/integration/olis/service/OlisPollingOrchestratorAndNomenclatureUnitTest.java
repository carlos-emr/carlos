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
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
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
import io.github.carlos_emr.carlos.integration.olis.parser.OlisHl7v251ResponseParser;
import io.github.carlos_emr.carlos.integration.olis.schedule.OlisPollingBootstrap;
import io.github.carlos_emr.carlos.integration.olis.schedule.OlisPollingScheduler;
import io.github.carlos_emr.carlos.integration.olis.soap.OlisSoapResponse;
import io.github.carlos_emr.carlos.integration.olis.soap.OlisSoapTransport;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdLaunchParameters;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;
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
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.xml.XmlBeanDefinitionReader;
import org.springframework.context.ApplicationContext;
import org.springframework.context.support.GenericApplicationContext;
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
    void shouldNotStartPollingWithTheApplication_whenTheReleaseDoesNotOfferIt() {
        OlisConfigDao configDao = mock(OlisConfigDao.class);
        OlisPollingOrchestrator orchestrator = mock(OlisPollingOrchestrator.class);
        try (GenericApplicationContext context = new GenericApplicationContext()) {
            new XmlBeanDefinitionReader(context).loadBeanDefinitions("classpath:applicationContextOlis.xml");
            context.registerBean("olisFeatureAvailability", OlisFeatureAvailability.class,
                    () -> new OlisFeatureAvailability(() -> "ON"));
            context.registerBean("olisConfigDao", OlisConfigDao.class, () -> configDao);
            context.registerBean("olisPollingOrchestrator", OlisPollingOrchestrator.class, () -> orchestrator,
                    definition -> definition.setLazyInit(true));
            context.registerBean("securityInfoManagerImpl", SecurityInfoManager.class,
                    () -> mock(SecurityInfoManager.class));
            context.registerBean("oneIdProfileRuntimeLoader", OneIdProfileRuntimeLoader.class,
                    () -> mock(OneIdProfileRuntimeLoader.class));

            context.refresh();

            assertThat(context.getBean(OlisPollingBootstrap.class).isRunning()).isFalse();
            assertThat(context.getBeanFactory().containsSingleton(OlisPollingBootstrap.SCHEDULER_BEAN_NAME)).isFalse();
            // The bean itself starts when it is created, so it has to ask as well.
            assertThat(context.getBean(OlisPollingScheduler.class).isRunning()).isFalse();
            assertThat(context.getBean(OlisCredentialVaultService.class)).isNotNull();
            verifyNoInteractions(configDao, orchestrator);
        }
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
        when(stateDao.findForUpdate(1L)).thenReturn(t1);
        when(stateDao.saveOrUpdate(any())).thenAnswer(inv -> inv.getArgument(0));

        when(lockDao.tryAcquireLease(any(), any(), any(), any(), any())).thenReturn(true);
        when(lockDao.renewLease(any(), any(), any(), any(), any())).thenReturn(true, false);

        when(gateway.executeSystemPollQuery(any(OlisHl7QueryRequest.class), eq("SYSTEM")))
                .thenReturn(new OlisSoapResponse(true, 200, "FAKE-SRV-1", "MSH|FAKE", null, null, 15L));

        OlisPollingOrchestrator orchestrator = new OlisPollingOrchestrator(
                onGuard, configDao, stateDao, lockDao, runDao, gateway, audit, sec,
                noOpTransactionManager(), Clock.fixed(FIXED_NOW, ZoneOffset.UTC),
                "node-test", 5,
                (payload, target, actor) -> new OlisPollIngestionCallback.IngestionPageSummary(2, 2, 0, null,
                        List.of(FIXED_NOW.minusSeconds(60), FIXED_NOW.minusSeconds(90)), List.of()));

        OlisPollRun run = orchestrator.runScheduledPoll();

        assertThat(run.getStatus()).isEqualTo(OlisPollRun.RunStatus.PARTIAL.name());
        assertThat(run.getTargetsPolled()).isEqualTo(1);
        assertThat(run.getReportsIngested()).isEqualTo(2);
        assertThat(t1.getLastPollTimestamp()).as("the newest report received").isEqualTo(FIXED_NOW.minusSeconds(60));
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
        when(stateDao.findForUpdate(10L)).thenReturn(t1);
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
        verify(audit).recordAlertOnce(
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

    /** The header lines of the two lists that Ontario Health publishes, shortened to columns that can be mixed up. */
    private static final String OFFICIAL_REQUEST_HEADER = "OLIS Test Request Code,External Test Request Code,"
            + "External Source,Test Request Name,Request Alternate Name 1,Test Request Category,Test Request sub-cat,"
            + "End Date,Workflow Status Indicator,Validation Status Indicator,Registration Status Indicator,Sort Key\n";
    private static final String OFFICIAL_RESULT_HEADER = "LOINC Code,External Code,LOINC Component Name,Units,"
            + "LOINC Fully Specified Name,Result Alternate Name 1,Result Alternate Name 2,Result Category,"
            + "LOINC Answer List,LOINC Status,Workflow Status Indicator,Validation Status Indicator,Sort Key\n";

    @Test
    void shouldReadOntarioHealthsTestRequestList_byItsColumnNames() {
        OlisRequestNomenclatureDao requestDao = mock(OlisRequestNomenclatureDao.class);

        OlisNomenclatureImportResult result = loader(requestDao, mock(OlisResultNomenclatureDao.class))
                .importRequestNomenclature(administrator(), utf8(OFFICIAL_REQUEST_HEADER
                        + "TR90001-1,c1,FAKE-SRC,\"FAKE Sodium, serum\",FAKE Na,CHEMISTRY,FAKE,,"
                        + "RELEASED,ACTIVE,STANDARD,010.020\n"
                        + "TR90002-9,,,FAKE Withdrawn test,,CHEMISTRY,,20200101,"
                        + "RETIRED WITHDRAWN,INACTIVE,STANDARD,010.030\n"
                        + "TR90003-7,,,FAKE Archived test,,CHEMISTRY,,20200101,"
                        + "Retired archived,Inactive,STANDARD,010.040\n"
                        + ",,,,,,,,,,,\n"), "FAKE-3.08");

        assertThat(result.rowsUpserted()).isEqualTo(3);
        assertThat(result.rowsSkipped()).isZero();
        ArgumentCaptor<OlisRequestNomenclature> stored = ArgumentCaptor.forClass(OlisRequestNomenclature.class);
        verify(requestDao, times(3)).upsert(stored.capture());
        assertThat(stored.getAllValues())
                .extracting(OlisRequestNomenclature::getCode, OlisRequestNomenclature::getName,
                        OlisRequestNomenclature::getCategory, OlisRequestNomenclature::getSortKey,
                        OlisRequestNomenclature::isActive)
                .containsExactly(
                        tuple("TR90001-1", "FAKE Sodium, serum", "CHEMISTRY", "010.020", true),
                        tuple("TR90002-9", "FAKE Withdrawn test", "CHEMISTRY", "010.030", false),
                        tuple("TR90003-7", "FAKE Archived test", "CHEMISTRY", "010.040", false));
    }

    @Test
    void shouldReadOntarioHealthsTestResultList_withLineBreaksInsideACell() {
        OlisResultNomenclatureDao resultDao = mock(OlisResultNomenclatureDao.class);

        OlisNomenclatureImportResult result = loader(mock(OlisRequestNomenclatureDao.class), resultDao)
                .importResultNomenclature(administrator(), utf8(OFFICIAL_RESULT_HEADER
                        + "90001-1,,FAKE Sodium,mmol/L,FAKE Sodium:SCnc:Pt,FAKE Sodium,,CHEMISTRY,"
                        + "\"FAKE low\nFAKE \"\"high\"\"\",,RELEASED,ACTIVE,020.010\n"
                        + "90002-9,,FAKE Old,,FAKE Old:ACnc:Pt,\"FAKE Old\nresult\",,SEROLOGY,"
                        + ",,RETIRED ARCHIVED,INACTIVE,020.020\n"),
                        "FAKE-3.08");

        assertThat(result.rowsSkipped()).isZero();
        ArgumentCaptor<OlisResultNomenclature> stored = ArgumentCaptor.forClass(OlisResultNomenclature.class);
        verify(resultDao, times(2)).upsert(stored.capture());
        assertThat(stored.getAllValues())
                .extracting(OlisResultNomenclature::getCode, OlisResultNomenclature::getName,
                        OlisResultNomenclature::getCategory, OlisResultNomenclature::getUnits,
                        OlisResultNomenclature::isActive)
                .containsExactly(
                        tuple("90001-1", "FAKE Sodium", "CHEMISTRY", "mmol/L", true),
                        tuple("90002-9", "FAKE Old result", "SEROLOGY", null, false));
    }

    @Test
    void shouldReadAListWithSemicolons_asExcelWritesItOnAFrenchCanadianComputer() {
        OlisRequestNomenclatureDao requestDao = mock(OlisRequestNomenclatureDao.class);

        OlisNomenclatureImportResult result = loader(requestDao, mock(OlisResultNomenclatureDao.class))
                .importRequestNomenclature(administrator(), utf8("\uFEFF" + OFFICIAL_REQUEST_HEADER.replace(',', ';')
                        + "TR90001-1;c1;FAKE-SRC;FAKE Sodium, serum;\"FAKE Na; s\";CHEMISTRY;FAKE;;"
                        + "RELEASED;ACTIVE;STANDARD;010.020\n"), "FAKE-3.08");

        assertThat(result.rowsSkipped()).isZero();
        ArgumentCaptor<OlisRequestNomenclature> stored = ArgumentCaptor.forClass(OlisRequestNomenclature.class);
        verify(requestDao).upsert(stored.capture());
        assertThat(stored.getValue())
                .extracting(OlisRequestNomenclature::getCode, OlisRequestNomenclature::getName,
                        OlisRequestNomenclature::getCategory, OlisRequestNomenclature::getSortKey)
                .containsExactly("TR90001-1", "FAKE Sodium, serum", "CHEMISTRY", "010.020");
    }

    static Stream<Arguments> filesThatAreNoTestRequestList() {
        return Stream.of(
                Arguments.of("prose", "FAKE letter, not a list\nFAKE second line, with a comma\n"),
                Arguments.of("no column names", "TR90001-1,FAKE Sodium\nTR90002-9,FAKE Potassium\n"),
                Arguments.of("other column names", "kode,naam\nTR90001-1,FAKE Sodium\n"),
                Arguments.of("the list of test results", OFFICIAL_RESULT_HEADER
                        + "90001-1,,FAKE Sodium,mmol/L,FAKE,FAKE Sodium,,CHEMISTRY,,,RELEASED,ACTIVE,020.010\n"),
                Arguments.of("column names only", "code,name\n"),
                Arguments.of("mostly rows without a name",
                        "code,name\nTR90001-1,FAKE Sodium\nTR90002-9,\nTR90003-7,\n"),
                Arguments.of("a quote that never ends", "code,name\nTR90001-1,FAKE Sodium\nTR90002-9,\"FAKE Potassium\n"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("filesThatAreNoTestRequestList")
    void shouldRefuseTheFileAndStoreNothing_whenItIsNoTestRequestList(String kind, String content) {
        OlisRequestNomenclatureDao requestDao = mock(OlisRequestNomenclatureDao.class);
        OlisNomenclatureLoaderService loader = loader(requestDao, mock(OlisResultNomenclatureDao.class));
        LoggedInInfo admin = administrator();

        assertThatThrownBy(() -> loader.importRequestNomenclature(admin, utf8(content), "FAKE-3.08"))
                .isInstanceOf(OlisValidationException.class);

        verifyNoInteractions(requestDao);
    }

    @Test
    void shouldCountTheRowsItLeavesOut_whenAFewAreUnusable() {
        OlisRequestNomenclatureDao requestDao = mock(OlisRequestNomenclatureDao.class);

        OlisNomenclatureImportResult result = loader(requestDao, mock(OlisResultNomenclatureDao.class))
                .importRequestNomenclature(administrator(), utf8("Code\tName\nTR90001-1\tFAKE Sodium\n"
                        + "TR90002-9\tFAKE Potassium\nFAKE footnote of the sheet\n"), "FAKE-3.08");

        assertThat(result.rowsProcessed()).isEqualTo(3);
        assertThat(result.rowsUpserted()).isEqualTo(2);
        assertThat(result.rowsSkipped()).isEqualTo(1);
        verify(requestDao, times(2)).upsert(any());
    }

    @Test
    void shouldReadAListOfTwelveMegabytes_asLargeAsOntarioHealthsTestResults() {
        StringBuilder list = new StringBuilder("LOINC Code,Result Alternate Name 1,LOINC Answer List\n");
        String wideCell = "F".repeat(1_900);
        for (int row = 1; row <= 6_400; row++) {
            list.append(row).append("-1,FAKE result ").append(row).append(',').append(wideCell).append('\n');
        }

        OlisNomenclatureImportResult result = loader(mock(OlisRequestNomenclatureDao.class),
                mock(OlisResultNomenclatureDao.class, withSettings().stubOnly()))
                .importResultNomenclature(administrator(), utf8(list.toString()), "FAKE-3.08");

        assertThat(result.rowsUpserted()).isEqualTo(6_400);
    }

    private static OlisNomenclatureLoaderService loader(
            OlisRequestNomenclatureDao requestDao, OlisResultNomenclatureDao resultDao) {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), eq("_admin.olis"), eq("w"), isNull())).thenReturn(true);
        return new OlisNomenclatureLoaderService(
                requestDao, resultDao, security, Clock.fixed(FIXED_NOW, ZoneOffset.UTC));
    }

    private static LoggedInInfo administrator() {
        LoggedInInfo administrator = mock(LoggedInInfo.class);
        when(administrator.getLoggedInProviderNo()).thenReturn("999998");
        return administrator;
    }

    private static byte[] utf8(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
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
        when(cms.switchPatient(scope, "FAKE-CMS-TOPIC-77", patientCtx, 42)).thenReturn(ack);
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

        OlisConsentOverrideLog decision = coordinator.recordPcoiDecision("999998", 42,
                PcoiConsentCodes.BlockType.TEST_REQUEST_320,
                PcoiConsentCodes.ConsentBasis.PATIENT_EXPRESS,
                "FAKE patient gave verbal consent for lab review",
                100L);
        OlisConsentOverrideCoordinator.PcoiSessionLaunchResult res = coordinator.initiateFhirPcoiOverride(
                scope, userCtx, patientCtx, decision, new OlisConfig(), OneIdLaunchParameters.EMPTY);

        assertThat(res.ready()).isTrue();
        assertThat(res.hubTopicHash()).hasSize(64).isNotEqualTo("FAKE-CMS-TOPIC-77");
        assertThat(decision.getCmsHubTopicHash()).isEqualTo(res.hubTopicHash());
        assertThat(res.frameOrigins()).containsExactly("https://pcoi.pst.ehealthontario.ca");
        verify(cms, never()).patientClose(any(), any(), any(), anyInt(), any());
        verify(cms, never()).closeOpenPatient(any(), any(), any());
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

    @Test
    void shouldIncludeTargetInOutageAlertMessage_whenTargetHasNeverSucceeded() {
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
        cfg.setOutageAlertThreshold(1);
        when(configDao.findSingleton()).thenReturn(Optional.of(cfg));
        when(configDao.findSingletonForUpdate()).thenReturn(Optional.of(cfg));
        when(configDao.saveOrUpdate(any())).thenAnswer(inv -> inv.getArgument(0));
        when(runDao.saveOrUpdate(any())).thenAnswer(inv -> inv.getArgument(0));
        when(runDao.countPartialPollsStartedAfter(isNull())).thenReturn(1L);

        OlisProviderPollState healthy = target(1L, OlisProviderPollState.SCOPE_PROVIDER_Z04, "MDL", "FAKE-MD-OK");
        OlisProviderPollState neverSucceeded = target(2L, OlisProviderPollState.SCOPE_PROVIDER_Z04, "MDL", "FAKE-MD-9");
        neverSucceeded.setLastUpdateDate(null);
        when(stateDao.findEnabledTargets()).thenReturn(List.of(healthy, neverSucceeded));
        when(stateDao.findForUpdate(1L)).thenReturn(healthy);
        when(stateDao.findForUpdate(2L)).thenReturn(neverSucceeded);
        when(stateDao.saveOrUpdate(any())).thenAnswer(inv -> inv.getArgument(0));

        when(lockDao.tryAcquireLease(any(), any(), any(), any(), any())).thenReturn(true);
        when(lockDao.renewLease(any(), any(), any(), any(), any())).thenReturn(true);

        when(gateway.executeSystemPollQuery(any(OlisHl7QueryRequest.class), eq("SYSTEM")))
                .thenReturn(new OlisSoapResponse(true, 200, "FAKE-SRV-OK", "MSH|FAKE", null, null, 10L))
                .thenThrow(new OlisTransportException("OLIS_ERROR", "FAKE_ERR", "FAKE target failure"));

        OlisPollingOrchestrator orchestrator = new OlisPollingOrchestrator(
                onGuard, configDao, stateDao, lockDao, runDao, gateway, audit, sec,
                noOpTransactionManager(), Clock.fixed(FIXED_NOW, ZoneOffset.UTC),
                "node-test", 5,
                (payload, target, actor) -> new OlisPollIngestionCallback.IngestionPageSummary(0, 0, 0, null,
                        List.of(), List.of()));

        orchestrator.runScheduledPoll();

        ArgumentCaptor<String> messageCaptor = ArgumentCaptor.forClass(String.class);
        verify(audit).recordAlertOnce(any(), eq(OlisAlertEvent.Severity.CRITICAL), messageCaptor.capture(), eq("SYSTEM"));
        assertThat(messageCaptor.getValue())
                .startsWith("OLIS polling of MDL FAKE-MD-9 has never succeeded");
    }

    private static OlisProviderPollState target(Long id, String scopeType, String licenseType, String licenseNum) {
        OlisProviderPollState s = new OlisProviderPollState();
        s.setId(id);
        s.setScopeType(scopeType);
        s.setLicenseType(licenseType);
        s.setLicenseNumber(licenseNum);
        s.setEnabled(true);
        s.setLastPollTimestamp(FIXED_NOW.minusSeconds(3600));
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
                mock(OlisSoapTransport.class), audit, mock(OlisConsentOverrideCoordinator.class), security,
                mock(ProviderDao.class), mock(OlisHl7v251ResponseParser.class), Clock.fixed(FIXED_NOW, ZoneOffset.UTC));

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
                mock(OlisSoapTransport.class), audit, mock(OlisConsentOverrideCoordinator.class), security,
                mock(ProviderDao.class), mock(OlisHl7v251ResponseParser.class), Clock.fixed(FIXED_NOW, ZoneOffset.UTC));

        OlisFhirQueryResult actual = gateway.executeFhirPatientQuery(request, login, criteria, null);

        assertThat(actual.transactionLogId()).isEqualTo(89L);
        assertThat(actual.consentDetection()).isEqualTo(block);
        assertThat(actual.outcome()).isEqualTo(outcome);
        assertThat(actual.diagnosticReports()).isEmpty();
        assertThat(response.transactionLogId()).isNull();
    }
}
