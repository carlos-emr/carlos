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
package io.github.carlos_emr.carlos.integration.hrm.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.app.HttpMethodGuardFilter;
import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMCategoryDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmFacilitySubClassRuleRepository;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMCategory;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HrmFacilitySubClassRule;
import io.github.carlos_emr.carlos.integration.hrm.crypto.HrmConfigUpdateRequest;
import io.github.carlos_emr.carlos.integration.hrm.crypto.HrmCredentialVaultException;
import io.github.carlos_emr.carlos.integration.hrm.crypto.HrmCredentialVaultService;
import io.github.carlos_emr.carlos.integration.hrm.crypto.HrmVaultStatus;
import io.github.carlos_emr.carlos.integration.hrm.dao.HrmAlertEventDao;
import io.github.carlos_emr.carlos.integration.hrm.dao.HrmPollRunDao;
import io.github.carlos_emr.carlos.integration.hrm.dao.HrmSftpConfigDao;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmAlertEvent;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmPollRun;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmSftpConfig;
import io.github.carlos_emr.carlos.integration.hrm.service.HrmFeatureAvailability;
import io.github.carlos_emr.carlos.integration.hrm.service.HrmSftpPollingOrchestrator;
import io.github.carlos_emr.carlos.integration.hrm.web.HrmFetchReportsViewModel.Outcome;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.FilterChain;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockFilterConfig;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.providerOf;

/**
 * BDD unit tests for the OntarioMD HRM v4.3 administration and fetch actions enforcing HTTP method
 * discipline (POST-only 405 on mutators + {@link HttpMethodGuardFilter}), RBAC
 * ({@code _hrm.administrator} / {@code _admin.hrm}), Ontario-only gating, non-secret ViewModels,
 * and PRG redirects.
 *
 * @since 2026-12-20
 */
@Tag("unit")
@DisplayName("HRM Administration actions BDD unit tests")
class HrmAdminWebActionsUnitTest extends CarlosUnitTestBase {

    private SecurityInfoManager securityInfoManager;
    private HrmFeatureAvailability ontarioAvailable;
    private HrmFeatureAvailability nonOntario;
    private HrmCredentialVaultService vaultService;
    private HrmSftpPollingOrchestrator orchestrator;
    private HrmPollRunDao pollRunDao;
    private HrmAlertEventDao alertEventDao;
    private HrmSftpConfigDao configDao;
    private HRMCategoryDao categoryDao;
    private HrmFacilitySubClassRuleRepository subClassRuleRepository;
    private OscarLogDao oscarLogDao;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private LoggedInInfo loggedInInfo;

    @BeforeEach
    void setUp() {
        securityInfoManager = mock(SecurityInfoManager.class);
        ontarioAvailable = mock(HrmFeatureAvailability.class);
        nonOntario = mock(HrmFeatureAvailability.class);
        when(ontarioAvailable.isOntarioDeployment()).thenReturn(true);
        when(nonOntario.isOntarioDeployment()).thenReturn(false);

        vaultService = mock(HrmCredentialVaultService.class);
        orchestrator = mock(HrmSftpPollingOrchestrator.class);
        pollRunDao = mock(HrmPollRunDao.class);
        alertEventDao = mock(HrmAlertEventDao.class);
        configDao = mock(HrmSftpConfigDao.class);
        categoryDao = mock(HRMCategoryDao.class);
        subClassRuleRepository = mock(HrmFacilitySubClassRuleRepository.class);
        oscarLogDao = mock(OscarLogDao.class);
        registerMock(OscarLogDao.class, oscarLogDao);

        request = new MockHttpServletRequest();
        request.setContextPath("/carlos");
        response = new MockHttpServletResponse();
        loggedInInfo = new LoggedInInfo();
        Provider p = new Provider();
        p.setProviderNo("999900");
        loggedInInfo.setLoggedInProvider(p);
        request.getSession(true).setAttribute(LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY", loggedInInfo);
    }

    @Test
    void shouldRejectGetWith405_onAllHrmMutatorActionsAndFilter() throws Exception {
        request.setMethod("GET");

        DeclaredMethods.refuse(saveConfig(), "execute", request, response);
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");

        resetResponse();
        DeclaredMethods.refuse(new TriggerHrmPollController(securityInfoManager, ontarioAvailable, providerOf(orchestrator)), "execute", request, response);
        assertThat(response.getStatus()).isEqualTo(405);

        resetResponse();
        DeclaredMethods.refuse(new AcknowledgeHrmAlertController(securityInfoManager, ontarioAvailable, providerOf(orchestrator)), "execute", request, response);
        assertThat(response.getStatus()).isEqualTo(405);

        resetResponse();
        DeclaredMethods.refuse(new SaveHrmCategoryController(securityInfoManager, ontarioAvailable, categoryDao, subClassRuleRepository, categoryModels()), "execute", request, response);
        assertThat(response.getStatus()).isEqualTo(405);

        resetResponse();
        DeclaredMethods.refuse(new SaveHrmSubClassMappingController(securityInfoManager, ontarioAvailable, categoryDao, subClassRuleRepository, categoryModels()), "execute", request, response);
        assertThat(response.getStatus()).isEqualTo(405);

        resetResponse();
        DeclaredMethods.refuse(new DeleteHrmSubClassMappingController(securityInfoManager, ontarioAvailable, subClassRuleRepository), "execute", request, response);
        assertThat(response.getStatus()).isEqualTo(405);

        resetResponse();
        DeclaredMethods.refuse(new FetchHrmReportsController(ontarioAvailable, providerOf(orchestrator)), "execute", request, response);
        assertThat(response.getStatus()).isEqualTo(405);

        // Verify HttpMethodGuardFilter also blocks GET on TriggerHrmPoll and AcknowledgeHrmAlert
        HttpMethodGuardFilter filter = new HttpMethodGuardFilter();
        filter.init(new MockFilterConfig());
        for (String uri : List.of("/carlos/admin/TriggerHrmPoll", "/carlos/admin/AcknowledgeHrmAlert",
                "/carlos/admin/SaveHrmConfig", "/carlos/admin/DeleteHrmSubClassMapping",
                "/carlos/hospitalReportManager/FetchReports")) {
            MockHttpServletRequest fReq = new MockHttpServletRequest("GET", uri);
            fReq.setContextPath("/carlos");
            MockHttpServletResponse fResp = new MockHttpServletResponse();
            FilterChain chain = mock(FilterChain.class);
            filter.doFilter(fReq, fResp, chain);
            assertThat(fResp.getStatus()).as("Filter must reject GET %s", uri).isEqualTo(405);
            verify(chain, never()).doFilter(any(), any());
        }
    }

    @Test
    void shouldEnforceAdminPrivilegeAndOntarioGating_onViewHrmConfig() throws Exception {
        request.setMethod("GET");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm.administrator", "r", null)).thenReturn(false);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin.hrm", "r", null)).thenReturn(false);

        ViewHrmConfigController denied = viewConfig(ontarioAvailable);
        assertThatThrownBy(() -> denied.execute(request, response))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_hrm.administrator)");

        // Non-Ontario install -> 404 without querying vault
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm.administrator", "r", null)).thenReturn(true);
        ViewHrmConfigController bcAction = viewConfig(nonOntario);
        assertThat(bcAction.execute(request, response)).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(404);
        verify(vaultService, never()).getStatus(any());

        // Ontario install -> assembles non-secret model and ignores arbitrary outcome parameter
        resetResponse();
        request.setParameter("outcome", "<script>alert(1)</script>");
        when(vaultService.getStatus(loggedInInfo)).thenReturn(sampleVaultStatus());
        HrmPollRun run = new HrmPollRun();
        run.setId(42L);
        run.setTriggerType("SCHEDULED");
        run.setStatus("SUCCESS");
        run.setStartedAt(Instant.parse("2026-12-20T10:00:00Z"));
        when(pollRunDao.findRecent(20)).thenReturn(List.of(run));
        HrmAlertEvent alert = new HrmAlertEvent();
        alert.setId(9L);
        alert.setAlertType("SFTP_OUTAGE");
        alert.setSeverity("CRITICAL");
        alert.setMessage("FAKE-Outage alert");
        alert.setCreatedAt(Instant.parse("2026-12-20T10:05:00Z"));
        when(alertEventDao.countUnacknowledged()).thenReturn(1L);
        when(alertEventDao.findUnacknowledged(0, 50)).thenReturn(List.of(alert));

        ViewHrmConfigController onAction = viewConfig(ontarioAvailable);
        assertThat(onAction.execute(request, response)).isEqualTo(PageSupport.SUCCESS);
        HrmAdminConfigViewModel model = (HrmAdminConfigViewModel) request.getAttribute(ViewHrmConfigController.VIEW_MODEL_ATTR);
        assertThat(model).isNotNull();
        assertThat(model.outcomeCode()).isEmpty();
        assertThat(model.recentRuns()).hasSize(1);
        assertThat(model.openAlerts()).hasSize(1);
        assertThat(model.openAlerts().get(0).summary()).isEqualTo("FAKE-Outage alert");
    }

    @Test
    void shouldSaveConfigTriggerPollAndAcknowledgeAlert_with303RedirectsAndNoSecretEcho() throws Exception {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin.hrm", "w", null)).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin.hrm", "r", null)).thenReturn(true);

        // Save config leaving secrets blank -> vault retains existing encrypted secrets
        request.setMethod("POST");
        request.setParameter("enabled", "true");
        request.setParameter("sftpHost", "sftp.fake-hrm.example");
        request.setParameter("sftpPort", "22");
        request.setParameter("sftpUsername", "FAKE-USER");
        request.setParameter("remoteDirectory", "Test");
        request.setParameter("pollIntervalMinutes", "30");
        request.setParameter("demoMatchingMode", "TWO_WAY");
        request.setParameter("deleteRemoteAfterCommit", "true");

        SaveHrmConfigController saveAction = saveConfig();
        assertThat(saveAction.execute(request, response)).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(303);
        assertThat(response.getHeader("Location")).isEqualTo("/carlos/admin/ViewHrmConfig?outcome=SAVED");

        ArgumentCaptor<HrmConfigUpdateRequest> captor = ArgumentCaptor.forClass(HrmConfigUpdateRequest.class);
        verify(vaultService).saveConfig(eq(loggedInInfo), captor.capture());
        assertThat(captor.getValue().getDemoMatchingMode()).isEqualTo("TWO_WAY");
        assertThat(captor.getValue().getSshPrivateKeyPem()).isNull();
        assertThat(captor.getValue().getAesDecryptionKeyHex()).isNull();

        // Vault validation error -> INPUT without echoing secrets
        resetResponse();
        when(vaultService.saveConfig(eq(loggedInInfo), any()))
                .thenThrow(new HrmCredentialVaultException("AES key must be 32 hex chars"));
        when(vaultService.getStatus(loggedInInfo)).thenReturn(sampleVaultStatus());
        assertThat(saveAction.execute(request, response)).isEqualTo(PageSupport.INPUT);
        HrmAdminConfigViewModel errModel = (HrmAdminConfigViewModel) request.getAttribute(ViewHrmConfigController.VIEW_MODEL_ATTR);
        assertThat(errModel.errors()).containsExactly("AES key must be 32 hex chars");

        // Trigger manual poll
        resetResponse();
        HrmPollRun pollRun = new HrmPollRun();
        pollRun.setStatus("SUCCESS");
        when(orchestrator.triggerManualPoll(loggedInInfo)).thenReturn(pollRun);
        assertThat(new TriggerHrmPollController(securityInfoManager, ontarioAvailable, providerOf(orchestrator)).execute(request, response))
                .isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(303);
        assertThat(response.getHeader("Location"))
                .isEqualTo("/carlos/admin/ViewHrmConfig?outcome=POLL_COMPLETED&pollStatus=SUCCESS");

        // Acknowledge alert
        resetResponse();
        request.setParameter("alertId", "9");
        when(orchestrator.acknowledgeAlert(loggedInInfo, 9L)).thenReturn(true);
        assertThat(new AcknowledgeHrmAlertController(securityInfoManager, ontarioAvailable, providerOf(orchestrator)).execute(request, response))
                .isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(303);
        assertThat(response.getHeader("Location")).isEqualTo("/carlos/admin/ViewHrmConfig?outcome=ALERT_ACKED");

        // The administrator stays on the page of alerts he is working through
        resetResponse();
        request.setParameter("alertsPage", "3");
        new AcknowledgeHrmAlertController(securityInfoManager, ontarioAvailable, providerOf(orchestrator)).execute(request, response);
        assertThat(response.getHeader("Location"))
                .isEqualTo("/carlos/admin/ViewHrmConfig?outcome=ALERT_ACKED&alertsPage=3");
    }

    @Test
    void shouldCountOpenAlerts_forHrmAdministratorsOnly() {
        when(alertEventDao.countUnacknowledged()).thenReturn(7L);

        assertThat(openAlertCount(ontarioAvailable)).as("no HRM administrator").isNull();
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin.hrm", "r", null)).thenReturn(true);
        assertThat(openAlertCount(nonOntario)).as("another province").isNull();
        verify(alertEventDao, never()).countUnacknowledged();
        assertThat(openAlertCount(ontarioAvailable)).isEqualTo(7L);

        when(alertEventDao.countUnacknowledged()).thenThrow(new IllegalStateException("FAKE no table"));
        assertThat(openAlertCount(ontarioAvailable)).as("the page opens all the same").isNull();
    }

    private Object openAlertCount(HrmFeatureAvailability availability) {
        MockHttpServletRequest page = new MockHttpServletRequest();
        new HrmPageNoticeLoader(securityInfoManager, availability, alertEventDao, configDao)
                .loadOpenAlerts(page, loggedInInfo);
        return page.getAttribute(HrmPageNoticeLoader.COUNT_ATTR);
    }

    @Test
    void shouldOfferTheFetch_toReadersOfHospitalReportsOnly() {
        HrmSftpConfig config = new HrmSftpConfig();
        config.setEnabled(true);
        when(configDao.findSingleton()).thenReturn(Optional.of(config));

        assertThat(fetchOffered(ontarioAvailable)).as("no right to hospital reports").isNull();
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "r", null)).thenReturn(true);
        assertThat(fetchOffered(nonOntario)).as("another province").isNull();
        assertThat(fetchOffered(ontarioAvailable)).isEqualTo(true);

        config.setEnabled(false);
        assertThat(fetchOffered(ontarioAvailable)).as("no reports through HRM").isEqualTo(false);
        when(configDao.findSingleton()).thenThrow(new IllegalStateException("FAKE no table"));
        assertThat(fetchOffered(ontarioAvailable)).as("the page opens all the same").isNull();
    }

    private Object fetchOffered(HrmFeatureAvailability availability) {
        MockHttpServletRequest page = new MockHttpServletRequest();
        new HrmPageNoticeLoader(securityInfoManager, availability, alertEventDao, configDao)
                .loadFetchLink(page, loggedInInfo);
        return page.getAttribute(HrmPageNoticeLoader.FETCH_ATTR);
    }

    @Test
    void shouldLeadAProviderToTheResult_afterFetchingReports() throws Exception {
        request.setMethod("POST");
        assertThatThrownBy(() -> fetchReports(ontarioAvailable))
                .isInstanceOf(SecurityException.class).hasMessage("missing required sec object (_hrm)");

        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "r", null)).thenReturn(true);
        fetchReports(nonOntario);
        assertThat(response.getStatus()).isEqualTo(404);
        verify(orchestrator, never()).fetchReports(any());

        when(orchestrator.fetchReports(loggedInInfo)).thenReturn(manualRun("SUCCESS"));
        assertThat(fetchReports(ontarioAvailable))
                .isEqualTo("/carlos/hospitalReportManager/ViewFetchReports?run=42");

        when(orchestrator.fetchReports(loggedInInfo)).thenThrow(new IllegalStateException("FAKE detail"));
        assertThat(fetchReports(ontarioAvailable))
                .isEqualTo("/carlos/hospitalReportManager/ViewFetchReports?failed=true");
    }

    private String fetchReports(HrmFeatureAvailability availability) throws Exception {
        resetResponse();
        assertThat(PageRequests.answer(new FetchHrmReportsController(availability, providerOf(orchestrator)), "execute", securityInfoManager, request, response))
                .isEqualTo(PageSupport.NONE);
        return response.getHeader("Location");
    }

    @Test
    void shouldTellHowTheFetchEnded_toAProvider() throws Exception {
        request.setMethod("GET");
        assertThatThrownBy(this::fetchPage)
                .isInstanceOf(SecurityException.class).hasMessage("missing required sec object (_hrm)");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "r", null)).thenReturn(true);
        when(orchestrator.nextFetchAt()).thenReturn(Optional.of(Instant.parse("2026-12-20T10:04:01Z")));

        assertThat(fetchPage().outcome()).as("nothing fetched yet").isNull();
        assertThat(fetchPage().nextFetchAt()).as("rounded up").endsWith(":05");
        assertThat(outcomeOf("SUCCESS", null)).isEqualTo(Outcome.FETCHED);
        assertThat(outcomeOf("PARTIAL", "ACK_DELETE_FAILED")).isEqualTo(Outcome.FETCHED);
        assertThat(outcomeOf("PARTIAL", "PARTIAL_INGESTION_FAILURE")).isEqualTo(Outcome.INCOMPLETE);
        assertThat(outcomeOf("PARTIAL", "LEASE_LOST")).isEqualTo(Outcome.INCOMPLETE);
        assertThat(outcomeOf("FAILED", "CONNECTION_FAILED")).isEqualTo(Outcome.FAILED);
        assertThat(outcomeOf("SKIPPED_LOCKED", null)).isEqualTo(Outcome.BUSY);
        assertThat(outcomeOf("DISABLED", null)).isNull();

        request.setParameter("failed", "true");
        assertThat(fetchPage().outcome()).isEqualTo(Outcome.FAILED);
    }

    @Test
    void shouldKeepScheduledPolls_fromThePageForProviders() throws Exception {
        request.setMethod("GET");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "r", null)).thenReturn(true);
        HrmPollRun scheduled = manualRun("SUCCESS");
        scheduled.setTriggerType("SCHEDULED");
        when(pollRunDao.findById(42L)).thenReturn(Optional.of(scheduled));
        request.setParameter("run", "42");

        assertThat(fetchPage().outcome()).isNull();
    }

    private Outcome outcomeOf(String status, String errorCategory) throws Exception {
        HrmPollRun run = manualRun(status);
        run.setErrorCategory(errorCategory);
        when(pollRunDao.findById(42L)).thenReturn(Optional.of(run));
        request.setParameter("run", "42");
        return fetchPage().outcome();
    }

    private HrmFetchReportsViewModel fetchPage() throws Exception {
        assertThat(PageRequests.answer(new ViewFetchHrmReportsController(
                ontarioAvailable, providerOf(orchestrator), providerOf(pollRunDao), providerOf(configDao)), "execute", securityInfoManager, request, response))
                .isEqualTo(PageSupport.SUCCESS);
        return (HrmFetchReportsViewModel) request.getAttribute(ViewFetchHrmReportsController.VIEW_MODEL_ATTR);
    }

    private static HrmPollRun manualRun(String status) {
        HrmPollRun run = new HrmPollRun();
        run.setId(42L);
        run.setTriggerType("MANUAL");
        run.setStatus(status);
        run.setStartedAt(Instant.parse("2026-12-20T10:00:00Z"));
        return run;
    }

    @Test
    void shouldRetrySkippedFiles_whenThePollRequestAsksForIt() throws Exception {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin.hrm", "w", null)).thenReturn(true);
        request.setMethod("POST");
        request.setParameter("retrySkipped", "true");
        HrmPollRun pollRun = new HrmPollRun();
        pollRun.setStatus("PARTIAL");
        when(orchestrator.retrySkippedFiles(loggedInInfo)).thenReturn(pollRun);

        assertThat(new TriggerHrmPollController(securityInfoManager, ontarioAvailable, providerOf(orchestrator)).execute(request, response))
                .isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(303);
        assertThat(response.getHeader("Location"))
                .isEqualTo("/carlos/admin/ViewHrmConfig?outcome=POLL_COMPLETED&pollStatus=PARTIAL");
        verify(orchestrator, never()).triggerManualPoll(any());
    }

    @Test
    void shouldManageCategoriesAndFacilitySubClassMappings_withValidationAndAudit() throws Exception {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm.administrator", "r", null)).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm.administrator", "w", null)).thenReturn(true);

        HRMCategory cat = new HRMCategory();
        cat.setId(11);
        cat.setCategoryName("FAKE-Cardiology");
        cat.setSubClassNameMnemonic("CARD");
        when(categoryDao.listAllOrdered()).thenReturn(List.of(cat));
        when(categoryDao.find(11)).thenReturn(cat);

        HrmFacilitySubClassRule rule = new HrmFacilitySubClassRule();
        rule.setId(21);
        rule.setSendingFacilityId("*");
        rule.setClassName("Cardio Respiratory Report");
        rule.setSubClassName("ECG");
        rule.setHrmCategory(cat);
        when(subClassRuleRepository.findAllOrdered()).thenReturn(List.of(rule));

        // View categories
        request.setMethod("GET");
        ViewHrmCategoriesController viewAction = new ViewHrmCategoriesController(
                securityInfoManager, ontarioAvailable, categoryModels());
        assertThat(viewAction.execute(request, response)).isEqualTo(PageSupport.SUCCESS);
        HrmAdminCategoriesViewModel catVm =
                (HrmAdminCategoriesViewModel) request.getAttribute(ViewHrmCategoriesController.VIEW_MODEL_ATTR);
        assertThat(catVm.categories()).hasSize(1);
        assertThat(catVm.subClassRules()).hasSize(1);

        // Save category
        resetResponse();
        request.setMethod("POST");
        request.setParameter("categoryName", "FAKE-Imaging");
        request.setParameter("subClassNameMnemonic", "DI");
        assertThat(new SaveHrmCategoryController(securityInfoManager, ontarioAvailable, categoryDao, subClassRuleRepository, categoryModels()).execute(request, response))
                .isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(303);
        verify(categoryDao).persist(any(HRMCategory.class));

        // Save subclass mapping
        resetResponse();
        request.setParameter("className", "Diagnostic Imaging Report");
        request.setParameter("subClassName", "CT");
        request.setParameter("sendingFacilityId", "FAKE-HOSP");
        request.setParameter("hrmCategoryId", "11");
        assertThat(new SaveHrmSubClassMappingController(
                securityInfoManager, ontarioAvailable, categoryDao, subClassRuleRepository, categoryModels()).execute(request, response))
                .isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(303);
        verify(subClassRuleRepository).persist(any(HrmFacilitySubClassRule.class));

        // Delete subclass mapping
        resetResponse();
        request.setParameter("mappingId", "21");
        when(subClassRuleRepository.remove(Integer.valueOf(21))).thenReturn(true);
        assertThat(new DeleteHrmSubClassMappingController(
                securityInfoManager, ontarioAvailable, subClassRuleRepository).execute(request, response))
                .isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(303);
        assertThat(response.getHeader("Location")).isEqualTo("/carlos/admin/ViewHrmCategories?outcome=MAPPING_DELETED");
    }

    private ViewHrmConfigController viewConfig(HrmFeatureAvailability availability) {
        return new ViewHrmConfigController(securityInfoManager, availability, providerOf(configModels()));
    }

    private SaveHrmConfigController saveConfig() {
        return new SaveHrmConfigController(
                securityInfoManager, ontarioAvailable, providerOf(vaultService), providerOf(configModels()));
    }

    private HrmAdminConfigViewModelAssembler configModels() {
        return new HrmAdminConfigViewModelAssembler(providerOf(vaultService), pollRunDao, alertEventDao);
    }

    private HrmAdminCategoriesViewModelAssembler categoryModels() {
        return new HrmAdminCategoriesViewModelAssembler(categoryDao, subClassRuleRepository);
    }

    private void resetResponse() {
        response = new MockHttpServletResponse();
    }

    private static HrmVaultStatus sampleVaultStatus() {
        return new HrmVaultStatus(
                true, "sftp.fake-hrm.example", 22, "FAKE-USER", "Test",
                30, 26214400, true, 3, 0, null, null, null, "FOUR_WAY",
                "SHA256:FAKE", true, true, "abcd1234", false, true, "ef567890", 0,
                false, false, false);
    }
}
