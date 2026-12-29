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
package io.github.carlos_emr.carlos.billings.ca.on.web;

import java.util.Collections;
import java.util.List;

import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.billing.CA.dao.BillingInrDao;
import io.github.carlos_emr.carlos.billing.CA.model.BillingInr;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingInrReportViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.dto.BillingClaimHeaderDto;
import io.github.carlos_emr.carlos.billings.ca.on.dto.BillingClaimItemDto;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingOnClaimPersister;
import io.github.carlos_emr.carlos.billings.ca.on.service.InrBatchBillingService;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingInrReportViewModel;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.test.unit.RecordingTransactionManager;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard.Scope;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard.Verdict;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link ViewOnInrBillingGenerationController} — the INR claim
 * generator extracted from the legacy
 * {@code billing/CA/ON/inr/onGenINRbilling.jsp}.
 *
 * <p>Covers the gate contract (null-session, missing-privilege, 405 on
 * non-POST), the per-{@code inrbilling<id>}-param iteration, and
 * delegation to {@link BillingOnClaimPersister} with a
 * correctly-shaped {@link BillingClaimHeaderDto}.</p>
 *
 * @since 2026-04-26
 */
@DisplayName("ViewOnInrBillingGenerationController")
@Tag("unit")
@Tag("billing")
class ViewOnInrBillingGenerationControllerUnitTest extends CarlosUnitTestBase {

    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private AutoCloseable mockitoCloseable;

    @Mock
    private SecurityInfoManager mockSecurityInfoManager;

    @Mock
    private LoggedInInfo mockLoggedInInfo;

    @Mock
    private BillingInrDao mockBillingInrDao;

    @Mock
    private BillingOnClaimPersister mockPersistenceService;

    @Mock
    private BillingInrReportViewModelAssembler mockAssembler;

    private RecordingTransactionManager transactions;

    private MockHttpServletRequest mockRequest;
    private MockHttpServletResponse mockResponse;

    @BeforeEach
    void setUp() {
        mockitoCloseable = MockitoAnnotations.openMocks(this);

        mockRequest = new MockHttpServletRequest();
        mockResponse = new MockHttpServletResponse();
        mockRequest.setMethod("POST");

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(mockLoggedInInfo);

        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(true);
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("999998");

        transactions = new RecordingTransactionManager();
        mockRequest.setParameter(FormSubmissionGuard.PARAMETER,
                FormSubmissionGuard.issue(mockRequest.getSession(), Scope.INR_BATCH, null));
    }

    @AfterEach
    void tearDown() throws Exception {
        if (loggedInInfoMock != null) loggedInInfoMock.close();
        if (mockitoCloseable != null) mockitoCloseable.close();
    }

    private ViewOnInrBillingGenerationController newAction() {
        return new ViewOnInrBillingGenerationController(
                mockBillingInrDao, mockPersistenceService,
                new InrBatchBillingService(mockBillingInrDao, mockAssembler, transactions));
    }

    private static BillingInr makeInr() {
        BillingInr inr = new BillingInr();
        inr.setId(7);
        inr.setDemographicNo(101);
        inr.setDemographicName("Doe, Jane");
        inr.setProviderNo("999998");
        inr.setProviderOhipNo("OHIP1");
        inr.setProviderRmaNo("RMA1");
        inr.setDiagnosticCode("401");
        inr.setServiceCode("A007");
        inr.setServiceDesc("Office visit");
        inr.setBillingAmount("33.70");
        inr.setBillingUnit("1");
        inr.setStatus("O");
        return inr;
    }

    private static Demographic makeDemo() {
        Demographic demo = new Demographic();
        demo.setDemographicNo(101);
        demo.setHin("9876543225");
        demo.setVer("AB");
        demo.setHcType("ON");
        demo.setSex("F");
        demo.setYearOfBirth("1985");
        demo.setMonthOfBirth("06");
        demo.setDateOfBirth("15");
        return demo;
    }

    @Test
    void shouldPersistClaim_perInrBillingParam() {
        BillingInr inr = makeInr();
        Demographic demo = makeDemo();
        when(mockBillingInrDao.findForUpdate(7)).thenReturn(inr);
        when(mockBillingInrDao.search_inrbilling_dt_billno(7))
                .thenReturn(Collections.<Object[]>singletonList(new Object[]{inr, demo}));
        when(mockBillingInrDao.find(7)).thenReturn(inr);
        when(mockPersistenceService.addOneClaimHeaderRecord(any(BillingClaimHeaderDto.class)))
                .thenReturn(555);

        mockRequest.setParameter("inrbilling7", "on");
        mockRequest.setParameter("clinic_no", "C1");
        mockRequest.setParameter("xml_location", "REF1");
        mockRequest.setParameter("curUser", "spoofed");
        mockRequest.setParameter("xml_appointment_date", "2026-04-26");

        String result = newAction().execute(mockRequest, mockResponse);

        assertThat(result).isEqualTo(PageSupport.SUCCESS);

        ArgumentCaptor<BillingClaimHeaderDto> headerCaptor =
                ArgumentCaptor.forClass(BillingClaimHeaderDto.class);
        verify(mockPersistenceService).addOneClaimHeaderRecord(headerCaptor.capture());
        BillingClaimHeaderDto h = headerCaptor.getValue();
        assertThat(h.demographicNo()).isEqualTo("101");
        assertThat(h.getProviderNo()).isEqualTo("999998");
        assertThat(h.providerOhipNo()).isEqualTo("OHIP1");
        assertThat(h.payProgram()).isEqualTo("HCP"); // hcType=ON
        assertThat(h.getProvince()).isEqualTo("ON");
        assertThat(h.billingDate()).isEqualTo("2026-04-26");
        assertThat(h.getTotal()).isEqualTo("33.70");
        assertThat(h.getCreator()).isEqualTo("999998");
        assertThat(h.getLocation()).isEqualTo("C1");
        assertThat(h.facilityNumber()).isEqualTo("REF1");

        @SuppressWarnings({"unchecked", "rawtypes"})
        ArgumentCaptor<List<BillingClaimItemDto>> itemsCaptor =
                (ArgumentCaptor<List<BillingClaimItemDto>>) (ArgumentCaptor) ArgumentCaptor.forClass(List.class);
        verify(mockPersistenceService).addItemRecord(itemsCaptor.capture(), eq(555));
        List<BillingClaimItemDto> items = itemsCaptor.getValue();
        assertThat(items).hasSize(1);
        assertThat(items.get(0).serviceCode()).isEqualTo("A007");
        assertThat(items.get(0).getDx()).isEqualTo("401");
        assertThat(items.get(0).getFee()).isEqualTo("33.70");

        verify(mockBillingInrDao).merge(any(BillingInr.class));
        assertThat(inr.getStatus()).isEqualTo("A");
    }

    @Test
    void shouldUseRMB_whenHcTypeIsNotON() {
        BillingInr inr = makeInr();
        Demographic demo = makeDemo();
        demo.setHcType("BC");
        when(mockBillingInrDao.findForUpdate(7)).thenReturn(inr);
        when(mockBillingInrDao.search_inrbilling_dt_billno(7))
                .thenReturn(Collections.<Object[]>singletonList(new Object[]{inr, demo}));
        when(mockBillingInrDao.find(7)).thenReturn(inr);
        when(mockPersistenceService.addOneClaimHeaderRecord(any(BillingClaimHeaderDto.class)))
                .thenReturn(555);

        mockRequest.setParameter("inrbilling7", "on");
        mockRequest.setParameter("xml_appointment_date", "2026-04-26");

        newAction().execute(mockRequest, mockResponse);

        ArgumentCaptor<BillingClaimHeaderDto> headerCaptor =
                ArgumentCaptor.forClass(BillingClaimHeaderDto.class);
        verify(mockPersistenceService).addOneClaimHeaderRecord(headerCaptor.capture());
        assertThat(headerCaptor.getValue().payProgram()).isEqualTo("RMB");
    }

    @Test
    void shouldSkipMerge_whenInrIsDeleted() {
        BillingInr inr = makeInr();
        inr.setStatus("D");
        Demographic demo = makeDemo();
        when(mockBillingInrDao.findForUpdate(7)).thenReturn(inr);
        when(mockBillingInrDao.search_inrbilling_dt_billno(7))
                .thenReturn(Collections.<Object[]>singletonList(new Object[]{inr, demo}));
        when(mockBillingInrDao.find(7)).thenReturn(inr);
        when(mockPersistenceService.addOneClaimHeaderRecord(any(BillingClaimHeaderDto.class)))
                .thenReturn(555);

        mockRequest.setParameter("inrbilling7", "on");
        mockRequest.setParameter("xml_appointment_date", "2026-04-26");

        newAction().execute(mockRequest, mockResponse);

        verify(mockBillingInrDao, never()).merge(any(BillingInr.class));
        assertThat(inr.getStatus()).isEqualTo("D");
    }

    @Test
    void shouldIgnoreNonInrParams_forIrrelevantInput() {
        mockRequest.setParameter("clinic_no", "C1");
        mockRequest.setParameter("not_inr_at_all", "x");
        mockRequest.setParameter("xml_appointment_date", "2026-04-26");

        String result = newAction().execute(mockRequest, mockResponse);

        assertThat(result).isEqualTo(PageSupport.SUCCESS);
        verify(mockPersistenceService, never()).addOneClaimHeaderRecord(any());
        verify(mockBillingInrDao, never()).search_inrbilling_dt_billno(anyInt());
    }

    @Test
    void shouldIgnoreMalformedInrBillingParams_forInvalidParameterNames() {
        mockRequest.setParameter("clinic_no", "C1");
        mockRequest.setParameter("inrbilling", "on");
        mockRequest.setParameter("inrbillingABC", "on");
        mockRequest.setParameter("xml_appointment_date", "2026-04-26");

        String result = newAction().execute(mockRequest, mockResponse);

        assertThat(result).isEqualTo(PageSupport.SUCCESS);
        verify(mockPersistenceService, never()).addOneClaimHeaderRecord(any());
        verify(mockBillingInrDao, never()).search_inrbilling_dt_billno(anyInt());
    }

    @Test
    void shouldThrowSecurityException_whenSessionMissing() {
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(null);

        assertThatThrownBy(() -> DeclaredRights.check(newAction(), "execute", mockSecurityInfoManager, mockRequest))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_billing)");

        verify(mockPersistenceService, never()).addOneClaimHeaderRecord(any());
    }

    @Test
    void shouldThrowSecurityException_whenLackingBillingWritePrivilege() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(false);

        assertThatThrownBy(() -> DeclaredRights.check(newAction(), "execute", mockSecurityInfoManager, mockRequest))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_billing");

        verify(mockPersistenceService, never()).addOneClaimHeaderRecord(any());
    }

    @Test
    void shouldReturn405_whenNotPost() throws Exception {
        mockRequest.setMethod("GET");

        DeclaredMethods.refuse(newAction(), "execute", mockRequest, mockResponse);

        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(mockResponse.getHeader("Allow")).isEqualTo("POST");
        verify(mockPersistenceService, never()).addOneClaimHeaderRecord(any());
    }

    // --- #7154 A8: one batch per rendering, and never the same row twice on one service date ---

    private static final String BILLED_ON_THIS_DATE = "1 of the 1 selected INR rows were already billed on this"
            + " service date. Nothing was billed. Select the rows still to"
            + " bill and generate again.";

    private static BillingInr lockedRow(int id, String status, String lastBilled) {
        BillingInr inr = makeInr();
        inr.setId(id);
        inr.setStatus(status);
        inr.setCreateDateTime(ConversionUtils.fromDateString(lastBilled));
        return inr;
    }

    private void postBatchFor(int... ids) {
        for (int id : ids) {
            mockRequest.setParameter("inrbilling" + id, "on");
        }
        mockRequest.setParameter("clinic_no", "C1");
        mockRequest.setParameter("xml_appointment_date", "2026-04-26");
    }

    private void stubBillableRow(BillingInr inr) {
        when(mockBillingInrDao.findForUpdate(inr.getId())).thenReturn(inr);
        when(mockBillingInrDao.search_inrbilling_dt_billno(inr.getId()))
                .thenReturn(Collections.<Object[]>singletonList(new Object[]{inr, makeDemo()}));
        when(mockBillingInrDao.find(inr.getId().intValue())).thenReturn(inr);
    }

    private BillingInrReportViewModel stubRefusalPage() {
        BillingInrReportViewModel page = BillingInrReportViewModel.builder().build();
        when(mockAssembler.assembleAfterRefusal(same(mockRequest), same(mockLoggedInInfo), any())).thenReturn(page);
        return page;
    }

    private String capturedRefusal() {
        ArgumentCaptor<String> message = ArgumentCaptor.forClass(String.class);
        verify(mockAssembler).assembleAfterRefusal(same(mockRequest), same(mockLoggedInInfo), message.capture());
        return message.getValue();
    }

    @Test
    void shouldRefuseTheWholeBatch_whenARowWasBilledOnTheServiceDate() {
        when(mockBillingInrDao.findForUpdate(7)).thenReturn(lockedRow(7, "A", "2026-04-26"));
        BillingInrReportViewModel page = stubRefusalPage();
        postBatchFor(7);

        String result = newAction().execute(mockRequest, mockResponse);

        assertThat(result).isEqualTo("refused");
        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
        assertThat(mockResponse.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(mockRequest.getAttribute("reportInrModel")).isSameAs(page);
        assertThat(capturedRefusal()).isEqualTo(BILLED_ON_THIS_DATE);
        verify(mockPersistenceService, never()).addOneClaimHeaderRecord(any());
        verify(mockPersistenceService, never()).addItemRecord(any(), anyInt());
        verify(mockBillingInrDao, never()).search_inrbilling_dt_billno(anyInt());
        verify(mockBillingInrDao, never()).merge(any(BillingInr.class));
        assertThat(transactions.rollbacks).isEqualTo(1);
        assertThat(transactions.commits).isZero();
    }

    @Test
    void shouldBillNothing_whenOneOfSeveralRowsWasBilledOnTheServiceDate() {
        BillingInr unbilled = lockedRow(3, "O", null);
        stubBillableRow(unbilled);
        when(mockBillingInrDao.findForUpdate(7)).thenReturn(lockedRow(7, "A", "2026-04-26"));
        stubRefusalPage();
        postBatchFor(3, 7);

        String result = newAction().execute(mockRequest, mockResponse);

        assertThat(result).isEqualTo("refused");
        assertThat(capturedRefusal()).startsWith("1 of the 2 selected INR rows");
        verify(mockPersistenceService, never()).addOneClaimHeaderRecord(any());
        verify(mockPersistenceService, never()).addItemRecord(any(), anyInt());
        verify(mockBillingInrDao, never()).merge(any(BillingInr.class));
        assertThat(unbilled.getStatus()).isEqualTo("O");
        assertThat(transactions.rollbacks).isEqualTo(1);
    }

    @Test
    void shouldBillTheRowAgain_whenItWasLastBilledOnAnEarlierDate() {
        BillingInr inr = lockedRow(7, "A", "2026-03-26");
        stubBillableRow(inr);
        when(mockPersistenceService.addOneClaimHeaderRecord(any(BillingClaimHeaderDto.class))).thenReturn(555);
        postBatchFor(7);

        String result = newAction().execute(mockRequest, mockResponse);

        assertThat(result).isEqualTo(PageSupport.SUCCESS);
        verify(mockPersistenceService, times(1)).addOneClaimHeaderRecord(any(BillingClaimHeaderDto.class));
        assertThat(inr.getCreateDateTime()).isEqualTo(ConversionUtils.fromDateString("2026-04-26"));
        assertThat(transactions.commits).isEqualTo(1);
    }

    @Test
    void shouldLockTheRowsInAscendingOrder_whenSeveralRowsArePosted() {
        stubBillableRow(lockedRow(12, "O", null));
        stubBillableRow(lockedRow(3, "O", null));
        when(mockPersistenceService.addOneClaimHeaderRecord(any(BillingClaimHeaderDto.class))).thenReturn(555);
        postBatchFor(12, 3);

        newAction().execute(mockRequest, mockResponse);

        InOrder order = inOrder(mockBillingInrDao, mockPersistenceService);
        order.verify(mockBillingInrDao).findForUpdate(3);
        order.verify(mockBillingInrDao).findForUpdate(12);
        order.verify(mockBillingInrDao).search_inrbilling_dt_billno(3);
        order.verify(mockBillingInrDao).search_inrbilling_dt_billno(12);
        verify(mockPersistenceService, times(2)).addOneClaimHeaderRecord(any(BillingClaimHeaderDto.class));
        assertThat(transactions.begun).isEqualTo(1);
        assertThat(transactions.commits).isEqualTo(1);
    }

    @Test
    void shouldRollBackTheWholeBatchAndFreeTheToken_whenALaterRowFails() {
        stubBillableRow(lockedRow(3, "O", null));
        stubBillableRow(lockedRow(7, "O", null));
        when(mockPersistenceService.addOneClaimHeaderRecord(any(BillingClaimHeaderDto.class)))
                .thenReturn(555)
                .thenThrow(new IllegalStateException("synthetic claim failure"));
        postBatchFor(3, 7);

        assertThatThrownBy(() -> newAction().execute(mockRequest, mockResponse))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("synthetic claim failure");

        assertThat(transactions.rollbacks).isEqualTo(1);
        assertThat(transactions.commits).isZero();
        assertThat(FormSubmissionGuard.attempt(mockRequest.getSession(),
                mockRequest.getParameter(FormSubmissionGuard.PARAMETER), Scope.INR_BATCH, null, 0).verdict())
                .isEqualTo(Verdict.PROCEED);
    }

    @Test
    void shouldReplayTheFirstResult_whenTheSameRenderingIsSubmittedTwice() {
        stubBillableRow(lockedRow(7, "O", null));
        when(mockPersistenceService.addOneClaimHeaderRecord(any(BillingClaimHeaderDto.class))).thenReturn(555);
        postBatchFor(7);

        assertThat(newAction().execute(mockRequest, mockResponse)).isEqualTo(PageSupport.SUCCESS);
        String second = newAction().execute(mockRequest, mockResponse);

        assertThat(second).isEqualTo(PageSupport.SUCCESS);
        verify(mockPersistenceService, times(1)).addOneClaimHeaderRecord(any(BillingClaimHeaderDto.class));
        verify(mockBillingInrDao, times(1)).findForUpdate(7);
        assertThat(transactions.begun).isEqualTo(1);
    }

    @Test
    void shouldRefuseAsStale_whenNoTokenIsPosted() {
        postBatchFor(7);
        mockRequest.removeParameter(FormSubmissionGuard.PARAMETER);

        String result = newAction().execute(mockRequest, mockResponse);

        assertThat(result).isEqualTo(FormSubmissionGuard.REFUSED_RESULT);
        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
        assertThat(mockRequest.getAttribute("formSubmissionMessageKey")).isEqualTo("global.formSubmission.stale");
        verify(mockBillingInrDao, never()).search_inrbilling_dt_billno(anyInt());
        verifyNoInteractions(mockBillingInrDao, mockPersistenceService, mockAssembler);
        assertThat(transactions.begun).isZero();
    }

    @Test
    void shouldRefuseAsStale_whenTheTokenIsUnknown() {
        postBatchFor(7);
        mockRequest.setParameter(FormSubmissionGuard.PARAMETER, "not-issued");

        String result = newAction().execute(mockRequest, mockResponse);

        assertThat(result).isEqualTo(FormSubmissionGuard.REFUSED_RESULT);
        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
        assertThat(mockRequest.getAttribute("formSubmissionMessageKey")).isEqualTo("global.formSubmission.stale");
        verify(mockBillingInrDao, never()).search_inrbilling_dt_billno(anyInt());
        verifyNoInteractions(mockBillingInrDao, mockPersistenceService, mockAssembler);
        assertThat(transactions.begun).isZero();
    }

    @Test
    void shouldRefuseAsUnconfirmed_whenTheFirstSubmissionRecordedNoOutcome() {
        postBatchFor(7);
        // A first submission that started writing outside any transaction and recorded no result.
        try (FormSubmissionGuard.Claim first = FormSubmissionGuard.attempt(mockRequest.getSession(),
                mockRequest.getParameter(FormSubmissionGuard.PARAMETER), Scope.INR_BATCH, null, 0).claim()) {
            first.storageStarted();
        }

        String result = newAction().execute(mockRequest, mockResponse);

        assertThat(result).isEqualTo(FormSubmissionGuard.REFUSED_RESULT);
        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
        assertThat(mockRequest.getAttribute("formSubmissionMessageKey"))
                .isEqualTo("global.formSubmission.unconfirmed");
        verifyNoInteractions(mockBillingInrDao, mockPersistenceService, mockAssembler);
    }

    @Test
    void shouldRefuseTheBatch_whenNoServiceDateIsPosted() {
        stubRefusalPage();
        postBatchFor(7);
        mockRequest.removeParameter("xml_appointment_date");

        String result = newAction().execute(mockRequest, mockResponse);

        assertThat(result).isEqualTo("refused");
        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
        assertThat(capturedRefusal())
                .isEqualTo("Enter a service date before generating INR billing. Nothing was billed.");
        verify(mockBillingInrDao, never()).findForUpdate(anyInt());
        verify(mockPersistenceService, never()).addOneClaimHeaderRecord(any());
        assertThat(transactions.rollbacks).isEqualTo(1);
    }

    @Test
    void shouldRefuseTheBatch_whenTheServiceDateCannotBeRead() {
        stubRefusalPage();
        postBatchFor(7);
        mockRequest.setParameter("xml_appointment_date", "not-a-date");

        String result = newAction().execute(mockRequest, mockResponse);

        assertThat(result).isEqualTo("refused");
        assertThat(capturedRefusal())
                .isEqualTo("Enter a service date before generating INR billing. Nothing was billed.");
        verify(mockPersistenceService, never()).addOneClaimHeaderRecord(any());
    }

    @Test
    void shouldLeaveTheTokenUnclaimed_whenTheRequestIsNotAPost() throws Exception {
        postBatchFor(7);
        mockRequest.setMethod("GET");

        DeclaredMethods.refuse(newAction(), "execute", mockRequest, mockResponse);

        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        verifyNoInteractions(mockBillingInrDao, mockPersistenceService, mockAssembler);
        assertThat(transactions.begun).isZero();
        assertThat(FormSubmissionGuard.attempt(mockRequest.getSession(),
                mockRequest.getParameter(FormSubmissionGuard.PARAMETER), Scope.INR_BATCH, null, 0).verdict())
                .isEqualTo(Verdict.PROCEED);
    }

    @Test
    void shouldFreeTheToken_whenTheBatchIsRefused() {
        when(mockBillingInrDao.findForUpdate(7)).thenReturn(lockedRow(7, "A", "2026-04-26"));
        stubRefusalPage();
        postBatchFor(7);

        newAction().execute(mockRequest, mockResponse);

        // Nothing was written, so the rendering may be submitted again once rows are deselected.
        assertThat(FormSubmissionGuard.attempt(mockRequest.getSession(),
                mockRequest.getParameter(FormSubmissionGuard.PARAMETER), Scope.INR_BATCH, null, 0).verdict())
                .isEqualTo(Verdict.PROCEED);
    }

    @Test
    void shouldRefuseTheBatch_whenASelectedRowCannotBeLocked() {
        when(mockBillingInrDao.findForUpdate(7)).thenReturn(null);
        postBatchFor(7);

        String result = newAction().execute(mockRequest, mockResponse);

        assertThat(result).isEqualTo("refused");
        assertThat(mockResponse.getStatus()).isEqualTo(409);
        verify(mockPersistenceService, never()).addOneClaimHeaderRecord(any());
        assertThat(transactions.commits).isZero();
    }
}
