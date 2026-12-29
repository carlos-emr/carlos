/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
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
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.TeleplanFileWriter;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.TeleplanSubmission;
import io.github.carlos_emr.carlos.billings.ca.bc.service.TeleplanBatchPublisher;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillActivityDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.service.BcTeleplanAccessValidator;
import io.github.carlos_emr.carlos.billings.ca.bc.service.TeleplanExportErrors;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.providers.data.ProviderData;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletResponse;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Generate Teleplan File (issue #4439 D3): the Administration menu opens the page with a GET, and that GET wrote an
 * MSP batch of its own (the claims' billed status, the billactivity row, the Teleplan sequence and the files in
 * HOME_DIR). A GET without {@code providers} now only renders the page, a GET or HEAD naming {@code providers} is
 * refused with 405, and only the Create Report form's POST generates.
 *
 * @since 2026-10-22
 */
@DisplayName("BC Generate Teleplan File: only the posted form generates")
@Tag("unit")
@Tag("billing")
@Tag("security")
class GenerateTeleplanFileControllerUnitTest extends CarlosUnitTestBase {

    private static final String PRACTITIONER = "12345";
    private static final String OTHER_PRACTITIONER = "54321";
    private static final String CALLER = "999998";

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private SecurityInfoManager security;
    private BillingmasterDAO billingmasterDao;
    private DemographicManager demographicManager;
    private MockedStatic<CurrentRequest> servlet;
    private ProviderDataDao providerDataDao;
    private MockedConstruction<TeleplanFileWriter> writer;
    private MockedConstruction<BillActivityDAO> billActivity;
    private TeleplanSubmission submission;
    private boolean hasMoreInvoices;

    @BeforeEach
    void setUp() throws Exception {
        request = new MockHttpServletRequest();
        request.setRequestURI("/carlos/billing/CA/BC/GenerateTeleplanFile");
        response = new MockHttpServletResponse();
        LoggedInInfo info = mock(LoggedInInfo.class);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), info);
        security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(info, "_billing", "w", null)).thenReturn(true);
        when(security.hasPrivilege(info, "_billing", "r", null)).thenReturn(true);
        when(info.getLoggedInProviderNo()).thenReturn(CALLER);
        // A _billing-only caller's write scope is their own practitioner number, held by no other provider.
        var callerRecord = new io.github.carlos_emr.carlos.commn.model.ProviderData();
        callerRecord.set(CALLER);
        callerRecord.setOhipNo(PRACTITIONER);
        callerRecord.setProviderType("nurse");
        var doctor = new io.github.carlos_emr.carlos.commn.model.ProviderData();
        doctor.set("102");
        doctor.setOhipNo(OTHER_PRACTITIONER);
        doctor.setProviderType("doctor");
        providerDataDao = createAndRegisterMock(ProviderDataDao.class);
        when(providerDataDao.findByProviderNo(CALLER)).thenReturn(callerRecord);
        when(providerDataDao.findAllBilling("1")).thenReturn(List.of(callerRecord, doctor));
        var holder = new Provider();
        holder.setProviderNo(CALLER);
        when(createAndRegisterMock(ProviderDao.class).getBillableProvidersByOHIPNo(PRACTITIONER)).thenReturn(List.of(holder));
        var coordinator=createAndRegisterMock(io.github.carlos_emr.carlos.billings.ca.bc.service.TeleplanExportCoordinator.class);
        when(coordinator.generate(any())).thenAnswer(call -> ((java.util.concurrent.Callable<?>) call.getArgument(0)).call());
        var publisher = createAndRegisterMock(TeleplanBatchPublisher.class);
        org.mockito.Mockito.doAnswer(call -> {
            call.<java.util.function.Supplier<TeleplanBatchPublisher.Batch>>getArgument(1).get();
            return null;
        }).when(publisher).publish(nullable(String.class), any());
        billingmasterDao = createAndRegisterMock(BillingmasterDAO.class);
        demographicManager = createAndRegisterMock(DemographicManager.class);
        servlet = mockStatic(CurrentRequest.class);
        servlet.when(CurrentRequest::getRequest).thenReturn(request);
        servlet.when(CurrentRequest::getResponse).thenReturn(response);

        submission = mock(TeleplanSubmission.class);
        when(submission.getNumClaims()).thenReturn(1);
        when(submission.getCoveredPractitioners()).thenReturn(java.util.Set.of(PRACTITIONER));
        writer = mockConstruction(TeleplanFileWriter.class, (mock, context) -> {
            when(mock.getSubmission(any(), anyBoolean(), any(), any())).thenReturn(submission);
            when(mock.hasMoreInvoices()).thenReturn(hasMoreInvoices);
            when(mock.preview(any(), any(), any(), any(), any())).thenReturn(submission);
        });
        billActivity = mockConstruction(BillActivityDAO.class, (mock, context) -> {
            when(mock.getNextMonthlySequence("")).thenReturn("1");
            when(mock.getMonthCode()).thenReturn("J");
        });
    }

    @AfterEach
    void tearDown() {
        billActivity.close();
        writer.close();
        servlet.close();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "2026-11-01"})
    void shouldUseTheSameWriterWithoutCommitting_whenPreviewingBillingDates(String from) throws Exception {
        when(security.hasPrivilege(any(), eq("_admin.billing"), eq("w"), nullable(String.class))).thenReturn(true);
        request.addParameter("providers", PRACTITIONER);
        request.addParameter("xml_vdate", from);
        request.addParameter("xml_appointment_date", "2026-11-01");
        when(submission.getHtmlFile()).thenReturn("preview");
        assertThat(newController(SimulateTeleplanFileController.class).execute()).isEqualTo(PageSupport.SUCCESS);
        var providers = ArgumentCaptor.forClass(ProviderData[].class);
        var through = java.time.LocalDate.of(2026, 11, 1);
        verify(writer.constructed().getFirst()).preview(any(), providers.capture(), any(), eq(from.isEmpty() ? null : through), eq(through));
        assertThat(providers.getValue()).extracting(ProviderData::getOhip_no).containsExactly(PRACTITIONER);
        assertThat(request.getAttribute("TeleplanHtmlFile")).isEqualTo("preview");
        verify(submission, never()).prepareBatch(any(), any(), any(), any());
        assertThat(billActivity.constructed()).isEmpty();
    }

    @Test
    void shouldSupportAnOlderSimulationBookmark_withNoDates() throws Exception {
        when(security.hasPrivilege(any(), eq("_admin"), eq("w"), nullable(String.class))).thenReturn(true);
        assertThat(newController(SimulateTeleplanFileController.class).execute()).isEqualTo(PageSupport.SUCCESS);
        assertNothingRead();
        request.addParameter("providers", "all");
        assertThat(newController(SimulateTeleplanFileController.class).execute()).isEqualTo(PageSupport.SUCCESS);
        var providers = ArgumentCaptor.forClass(ProviderData[].class);
        verify(writer.constructed().getFirst()).preview(any(), providers.capture(), any(), eq(null), eq(null));
        assertThat(providers.getValue()).extracting(ProviderData::getOhip_no).containsExactly(PRACTITIONER, OTHER_PRACTITIONER);
    }

    @ParameterizedTest
    @ValueSource(strings = {"invalid", "2026-11-02"})
    void shouldRejectInvalidSimulationDates_beforeReadingClaims(String from) throws Exception {
        when(security.hasPrivilege(any(), eq("_admin.billing"), eq("w"), nullable(String.class))).thenReturn(true);
        request.addParameter("providers", PRACTITIONER);
        request.addParameter("xml_vdate", from);
        request.addParameter("curDate", "2026-11-01");
        assertThat(newController(SimulateTeleplanFileController.class).execute()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        assertNothingRead();
    }

    @Test
    void shouldRequireBillingRead_evenForABillingAdministratorPreviewingClaims() {
        when(security.hasPrivilege(any(), eq("_billing"), eq("r"), nullable(String.class))).thenReturn(false);
        when(security.hasPrivilege(any(), eq("_admin.billing"), eq("w"), nullable(String.class))).thenReturn(true);
        request.addParameter("providers", PRACTITIONER);
        assertThatThrownBy(() -> newController(SimulateTeleplanFileController.class).execute()).isInstanceOf(SecurityException.class);
        assertNothingRead();
    }

    @Test
    void shouldWaitForAProviderAndAllowAnOpenEndDate_whenPreviewingFromTheForm() throws Exception {
        when(security.hasPrivilege(any(), eq("_admin.billing"), eq("w"), nullable(String.class))).thenReturn(true);
        request.setParameter("providers", " ");
        request.setParameter("xml_vdate", "2026-11-01");
        assertThat(newController(SimulateTeleplanFileController.class).execute()).isEqualTo(PageSupport.SUCCESS);
        assertNothingRead();

        request.setParameter("providers", PRACTITIONER);
        assertThat(newController(SimulateTeleplanFileController.class).execute()).isEqualTo(PageSupport.SUCCESS);
        verify(writer.constructed().getFirst()).preview(any(), any(), any(), eq(java.time.LocalDate.of(2026, 11, 1)), eq(null));
        verify(submission, never()).prepareBatch(any(), any(), any(), any());
    }

    @Test
    void shouldKeepTheAdminGate_whenOpeningTheSimulationDirectly() {
        assertThatThrownBy(() -> newController(SimulateTeleplanFileController.class).execute()).isInstanceOf(SecurityException.class);
        assertNothingRead();
    }

    private String execute() throws Exception {
        return newController(GenerateTeleplanFileController.class).execute();
    }

    private void assertNothingRead() {
        verify(providerDataDao, never()).findAllBilling(anyString());
        assertThat(writer.constructed()).isEmpty();
        assertThat(billActivity.constructed()).isEmpty();
        verifyNoInteractions(billingmasterDao, demographicManager, submission);
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    void shouldRefuseWith405_whenGetOrHeadNamesProviders(String httpMethod) throws Exception {
        request.setMethod(httpMethod);
        request.addParameter("providers", PRACTITIONER);

        assertThat(execute()).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        assertNothingRead();
    }

    /** The menu item opens the page bare; the archive links name only a year. */
    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    void shouldOnlyRenderThePage_whenOpenedWithoutProviders(String httpMethod) throws Exception {
        request.setMethod(httpMethod);
        request.addParameter("year", "2025");

        assertThat(execute()).isEqualTo(PageSupport.SUCCESS);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        assertNothingRead();
    }

    @ParameterizedTest
    @ValueSource(strings = {"PUT", "DELETE"})
    void shouldRefuseWith405_forAnyOtherMethodButPost(String httpMethod) throws Exception {
        request.setMethod(httpMethod);
        request.addParameter("providers", PRACTITIONER);

        assertThat(execute()).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertNothingRead();
    }

    @Test
    void shouldGenerateTheBatch_whenTheFormPostsAProvider() throws Exception {
        request.setMethod("POST");
        request.addParameter("providers", PRACTITIONER);

        assertThat(execute()).isEqualTo(PageSupport.SUCCESS);

        var providers = ArgumentCaptor.forClass(ProviderData[].class);
        verify(writer.constructed().getFirst()).getSubmission(any(), eq(false), providers.capture(), nullable(String.class));
        assertThat(providers.getValue()).extracting(ProviderData::getOhip_no).containsExactly(PRACTITIONER);
        verify(submission).prepareBatch(startsWith("HJ"), eq("J"), eq("1"), nullable(String.class));
        assertThat(request.getAttribute("error")).isNull();
    }

    @Test
    void shouldTellTheOperatorToRepeatTheProvider_whenTheBatchHasMoreInvoices() throws Exception {
        request.setMethod("POST");
        request.addParameter("providers", PRACTITIONER);
        hasMoreInvoices = true;
        assertThat(execute()).isEqualTo(PageSupport.SUCCESS);
        assertThat(request.getAttribute("teleplanMoreInvoices")).isEqualTo(true);
        assertThat(request.getAttribute("error")).isNull();
    }

    @Test
    void shouldPreserveTheSequence_whenTheSelectionHasNoEligibleLines() throws Exception {
        request.setMethod("POST");
        request.addParameter("providers", PRACTITIONER);
        when(submission.getNumClaims()).thenReturn(0);

        assertThat(execute()).isEqualTo(PageSupport.SUCCESS);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(request.getAttribute("error")).isEqualTo("No eligible claims in the selected Teleplan batch");
        assertThat(billActivity.constructed()).isEmpty();
    }

    @Test
    void shouldExplainLockContention_withoutAttemptingGeneration() throws Exception {
        request.setMethod("POST"); request.addParameter("providers",PRACTITIONER);
        var coordinator=io.github.carlos_emr.carlos.utility.SpringUtils.getBean(
                io.github.carlos_emr.carlos.billings.ca.bc.service.TeleplanExportCoordinator.class);
        org.mockito.Mockito.doThrow(new IllegalStateException("Another Teleplan export is running; retry when it finishes"))
                .when(coordinator).generate(any());
        assertThat(execute()).isEqualTo(PageSupport.SUCCESS);
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(request.getAttribute("error")).isEqualTo("Another Teleplan export is running; retry when it finishes");
        assertThat(writer.constructed()).isEmpty(); verifyNoInteractions(submission);
    }

    @Test
    void shouldShowTheInvoiceToCorrect_whenOneClaimStopsTheBatch() throws Exception {
        request.setMethod("POST");
        request.addParameter("providers", PRACTITIONER);
        when(submission.prepareBatch(anyString(), anyString(), anyString(), nullable(String.class))).thenThrow(
                new TeleplanExportErrors.InvoiceFailure("41",
                        new IllegalArgumentException("Teleplan records require printable ASCII characters")));

        assertThat(execute()).isEqualTo(PageSupport.SUCCESS);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(request.getAttribute("error"))
                .isEqualTo("Invoice 41 \u2014 Teleplan records require printable ASCII characters");
    }

    @Test
    void shouldGenerateForEveryProvider_whenAllIsPosted() throws Exception {
        grantClinicWideBillingAdmin();
        // An unrestricted billing administrator may commit any practitioner's claims.
        when(submission.getCoveredPractitioners()).thenReturn(java.util.Set.of(PRACTITIONER, OTHER_PRACTITIONER));
        request.setMethod("POST");
        request.addParameter("providers", "all");

        execute();

        var providers = ArgumentCaptor.forClass(ProviderData[].class);
        verify(writer.constructed().getFirst()).getSubmission(any(), eq(false), providers.capture(), nullable(String.class));
        assertThat(providers.getValue()).extracting(ProviderData::getOhip_no).containsExactly(PRACTITIONER, OTHER_PRACTITIONER);
        verify(submission).prepareBatch(anyString(), anyString(), anyString(), nullable(String.class));
    }

    /** With no physician the lookup matched none, and the commit still wrote an empty batch. */
    @ParameterizedTest
    @ValueSource(strings = {"", "  "})
    void shouldWriteNothing_whenThePostNamesNoProvider(String providers) throws Exception {
        request.setMethod("POST");
        request.addParameter("providers", providers);

        assertThat(execute()).isEqualTo(PageSupport.SUCCESS);

        assertThat(request.getAttribute("error")).isNotNull();
        assertNothingRead();
    }

    @Test
    void shouldListTheArchiveWithoutGenerationChoices_forABillingReader() throws Exception {
        when(security.hasPrivilege(any(), eq("_billing"), eq("w"), nullable(String.class))).thenReturn(false);
        request.setMethod("GET");
        request.addParameter("year", "2025");
        assertThat(execute()).isEqualTo(PageSupport.SUCCESS);
        var scope = (BcTeleplanAccessValidator.Scope) request.getAttribute(
                ViewBillingTeleplanGroupReportController.GENERATE_SCOPE_ATTRIBUTE);
        assertThat(scope.permitsOhipNo(PRACTITIONER)).isFalse();
        assertThat(request.getAttribute(ViewBillingTeleplanGroupReportController.CAN_GENERATE_ALL_ATTRIBUTE)).isEqualTo(false);
        assertNothingRead();
    }

    @Test
    void shouldRefuse_withoutBillingWrite() {
        when(security.hasPrivilege(any(), eq("_billing"), eq("w"), nullable(String.class))).thenReturn(false);
        request.setMethod("POST");
        request.addParameter("providers", PRACTITIONER);

        assertThatThrownBy(this::execute).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_billing)");
        assertNothingRead();
    }

    /** "All providers" would mark every physician's claims billed; only an unrestricted billing admin may. */
    @Test
    void shouldRefuseClinicWideGeneration_withoutBillingAdmin() {
        request.setMethod("POST");
        request.addParameter("providers", "all");

        assertThatThrownBy(this::execute).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_admin.billing)");
        assertNothingRead();
    }

    @Test
    void shouldRefuseAnotherPractitionersSelection_withoutBillingAdmin() {
        request.setMethod("POST");
        request.addParameter("providers", OTHER_PRACTITIONER);

        assertThatThrownBy(this::execute).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_admin.billing)");
        assertNothingRead();
    }

    /** A corrected invoice can carry another practitioner's claim line under the caller's own selection. */
    @Test
    void shouldRefuseBeforeCommitting_whenAnOutOfScopePractitionerContributes() throws Exception {
        request.setMethod("POST");
        request.addParameter("providers", PRACTITIONER);
        when(submission.getCoveredPractitioners()).thenReturn(java.util.Set.of(PRACTITIONER, OTHER_PRACTITIONER));

        assertThatThrownBy(this::execute).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_admin.billing)");
        verify(submission, never()).prepareBatch(anyString(), anyString(), anyString(), nullable(String.class));
        assertThat(billActivity.constructed()).isEmpty();
    }

    /** A claim line with no practitioner cannot be attributed, so only an unrestricted scope may commit it. */
    @Test
    void shouldRefuseBeforeCommitting_whenAContributingPractitionerIsBlank() throws Exception {
        request.setMethod("POST");
        request.addParameter("providers", PRACTITIONER);
        var covered = new java.util.LinkedHashSet<String>();
        covered.add(PRACTITIONER);
        covered.add(null);
        when(submission.getCoveredPractitioners()).thenReturn(covered);

        assertThatThrownBy(this::execute).isInstanceOf(SecurityException.class);
        verify(submission, never()).prepareBatch(anyString(), anyString(), anyString(), nullable(String.class));
    }

    private void grantClinicWideBillingAdmin() {
        when(security.hasPrivilege(any(), eq("_admin.billing"), eq("w"), nullable(String.class))).thenReturn(true);
    }

    /**
     * Opening the page tells it what to offer: a billing writer scoped to its own practitioner number is not offered
     * All Providers, nor any other practitioner, nor a batch file outside its scope.
     */
    @Test
    void shouldPublishTheCallersOwnScope_whenThePageOpensForABillingWriter() throws Exception {
        request.setMethod("GET");

        assertThat(execute()).isEqualTo(PageSupport.SUCCESS);

        assertThat(request.getAttribute(ViewBillingTeleplanGroupReportController.CAN_GENERATE_ALL_ATTRIBUTE))
                .isEqualTo(Boolean.FALSE);
        var generate = (BcTeleplanAccessValidator.Scope)
                request.getAttribute(ViewBillingTeleplanGroupReportController.GENERATE_SCOPE_ATTRIBUTE);
        assertThat(generate.unrestricted()).isFalse();
        assertThat(generate.permitsOhipNo(PRACTITIONER)).isTrue();
        assertThat(generate.permitsOhipNo(OTHER_PRACTITIONER)).isFalse();
        assertThat(request.getAttribute(ViewBillingTeleplanGroupReportController.SCOPE_ATTRIBUTE)).isNotNull();
        assertNothingRead();
    }

    @Test
    void shouldOfferAllProviders_whenThePageOpensForAClinicWideBillingAdministrator() throws Exception {
        grantClinicWideBillingAdmin();
        request.setMethod("GET");

        assertThat(execute()).isEqualTo(PageSupport.SUCCESS);

        assertThat(request.getAttribute(ViewBillingTeleplanGroupReportController.CAN_GENERATE_ALL_ATTRIBUTE))
                .isEqualTo(Boolean.TRUE);
    }

    /** The page offers only what publishPageScopes allows, and nothing when it allows nothing. */
    @Test
    void shouldOfferOnlyScopedChoices_onTheGenerationPage() throws IOException {
        String page = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/billing/CA/BC/TeleplanSubmission.jsp"),
                StandardCharsets.UTF_8);
        assertThat(page)
                .contains("<% if (canGenerateAll) { %>\n            <option value=\"all\">All Providers</option>")
                .contains("if (!generateScope.permitsOhipNo(provider.getOhip_no())) {")
                .contains("<c:when test=\"${billAct.status == 'A' && sendableMsp.contains(billAct.ohipfilename)}\">")
                .contains("<c:when test=\"${downloadableMsp.contains(billAct.ohipfilename)}\">")
                .contains("<c:when test=\"${downloadableHtml.contains(billAct.htmlfilename)}\">")
                .contains("readScope = noScope;")
                .contains("generateScope = noScope;");
    }

    /** Each archive year reopens this page for that year; they opened the simulation, which has no Activity List. */
    @Test
    void shouldOpenEachArchiveYear_onTheGenerationPage() throws IOException {
        String page = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/billing/CA/BC/TeleplanSubmission.jsp"),
                StandardCharsets.UTF_8);
        assertThat(page)
                .contains("/billing/CA/BC/GenerateTeleplanFile?year=<carlos:encode value='<%= year %>' context=\"uriComponent\"/>")
                .doesNotContain("SimulateTeleplanFile")
                .contains("<form action=\"${pageContext.request.contextPath}/billing/CA/BC/GenerateTeleplanFile\" method=\"post\"");
    }
}
