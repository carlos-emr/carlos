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

import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.billing.CA.dao.BillingDetailDao;
import io.github.carlos_emr.carlos.billing.CA.dao.BillingInrDao;
import io.github.carlos_emr.carlos.billing.CA.model.BillingDetail;
import io.github.carlos_emr.carlos.billing.CA.model.BillingInr;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingInrReportViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.InrBatchBillingService;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingInrReportViewModel;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.test.unit.RecordingTransactionManager;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard.Scope;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard.Verdict;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;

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
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link ViewInrBillingGenerationController} — the legacy non-OHIP
 * INR billing generator extracted from {@code inr/genINRbilling.jsp}.
 *
 * @since 2026-04-26
 */
@DisplayName("ViewInrBillingGenerationController")
@Tag("unit")
@Tag("billing")
class ViewInrBillingGenerationControllerUnitTest extends CarlosUnitTestBase {

    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private AutoCloseable mockitoCloseable;

    @Mock
    private SecurityInfoManager mockSecurityInfoManager;

    @Mock
    private LoggedInInfo mockLoggedInInfo;

    @Mock
    private BillingInrDao mockBillingInrDao;

    @Mock
    private BillingDao mockBillingDao;

    @Mock
    private BillingDetailDao mockBillingDetailDao;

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

    private ViewInrBillingGenerationController newAction() {
        return new ViewInrBillingGenerationController(mockBillingInrDao, mockBillingDao,
                mockBillingDetailDao, new InrBatchBillingService(mockBillingInrDao, mockAssembler, transactions));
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
    void shouldPersistBillingAndDetail_perInrBillingParam() throws Exception {
        BillingInr inr = makeInr();
        Demographic demo = makeDemo();
        when(mockBillingInrDao.findForUpdate(7)).thenReturn(inr);
        when(mockBillingInrDao.search_inrbilling_dt_billno(7))
                .thenReturn(Collections.<Object[]>singletonList(new Object[]{inr, demo}));
        when(mockBillingInrDao.find(7)).thenReturn(inr);
        persistAssignsBillId(9999);

        mockRequest.setParameter("inrbilling7", "on");
        mockRequest.setParameter("clinic_no", "12");
        mockRequest.setParameter("xml_location", "REF1");
        mockRequest.setParameter("curUser", "spoofed");
        mockRequest.setParameter("curDate", "2026-04-26");
        mockRequest.setParameter("xml_appointment_date", "2026-04-26");

        String result = newAction().execute(mockRequest, mockResponse);

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getContentAsString()).contains("self.close()");
        assertThat(mockResponse.getContentType()).contains("text/html");

        ArgumentCaptor<Billing> billingCap = ArgumentCaptor.forClass(Billing.class);
        verify(mockBillingDao).persist(billingCap.capture());
        Billing b = billingCap.getValue();
        assertThat(b.getDemographicNo()).isEqualTo(101);
        assertThat(b.getProviderNo()).isEqualTo("999998");
        assertThat(b.getClinicNo()).isEqualTo(12);
        assertThat(b.getCreator()).isEqualTo("999998");
        assertThat(b.getTotal()).isEqualTo("3370"); // decimal stripped
        assertThat(b.getStatus()).isEqualTo("O");

        ArgumentCaptor<BillingDetail> detailCap = ArgumentCaptor.forClass(BillingDetail.class);
        verify(mockBillingDetailDao).persist(detailCap.capture());
        BillingDetail d = detailCap.getValue();
        assertThat(d.getBillingNo()).isEqualTo(9999);
        assertThat(d.getServiceCode()).isEqualTo("A007");
        assertThat(d.getDiagnosticCode()).isEqualTo("401");
        assertThat(d.getBillingAmount()).isEqualTo("3370");

        verify(mockBillingInrDao).merge(any(BillingInr.class));
        assertThat(inr.getStatus()).isEqualTo("A");
        verify(mockBillingDao, never()).search_billing_no_by_appt(anyInt(), anyInt());
    }

    @Test
    void shouldBillTheHealthNumberAlone_whenTheCardHasNoVersion() throws Exception {
        BillingInr inr = lockedRow(7, "O", null);
        stubBillableRow(inr);
        Demographic imported = makeDemo();
        imported.setVer(null);
        when(mockBillingInrDao.search_inrbilling_dt_billno(7))
                .thenReturn(Collections.<Object[]>singletonList(new Object[]{inr, imported}));
        postBatchFor(7);

        newAction().execute(mockRequest, mockResponse);

        ArgumentCaptor<Billing> bill = ArgumentCaptor.forClass(Billing.class);
        verify(mockBillingDao).persist(bill.capture());
        assertThat(bill.getValue().getHin()).isEqualTo("9876543225");
    }

    @Test
    void shouldAttachTheDetailToTheNewBill_whenThePatientHasAnotherAppointmentZeroBill() throws Exception {
        stubBillableRow(lockedRow(7, "O", null));
        persistAssignsBillId(501);
        when(mockBillingDao.search_billing_no_by_appt(101, 0)).thenReturn(400);
        postBatchFor(7);

        newAction().execute(mockRequest, mockResponse);

        ArgumentCaptor<BillingDetail> detailCap = ArgumentCaptor.forClass(BillingDetail.class);
        verify(mockBillingDetailDao).persist(detailCap.capture());
        assertThat(detailCap.getValue().getBillingNo()).isEqualTo(501);
    }

    @Test
    void shouldThrowBillingValidationException_whenThePersistedBillHasNoId() throws Exception {
        stubBillableRow(lockedRow(7, "O", null));
        doNothing().when(mockBillingDao).persist(any(Billing.class));
        postBatchFor(7);

        assertThatThrownBy(() -> newAction().execute(mockRequest, mockResponse))
                .isInstanceOf(BillingValidationException.class)
                .hasMessageContaining("Unable to resolve generated INR billing number");

        verify(mockBillingDetailDao, never()).persist(any(BillingDetail.class));
        assertThat(transactions.rollbacks).isEqualTo(1);
    }

    @Test
    void shouldSkipMerge_whenInrIsDeleted() throws Exception {
        BillingInr inr = makeInr();
        inr.setStatus("D");
        Demographic demo = makeDemo();
        when(mockBillingInrDao.findForUpdate(7)).thenReturn(inr);
        when(mockBillingInrDao.search_inrbilling_dt_billno(7))
                .thenReturn(Collections.<Object[]>singletonList(new Object[]{inr, demo}));
        when(mockBillingInrDao.find(7)).thenReturn(inr);
        persistAssignsBillId(9999);

        mockRequest.setParameter("inrbilling7", "on");
        mockRequest.setParameter("clinic_no", "12");
        mockRequest.setParameter("curDate", "2026-04-26");
        mockRequest.setParameter("xml_appointment_date", "2026-04-26");

        newAction().execute(mockRequest, mockResponse);

        verify(mockBillingInrDao, never()).merge(any(BillingInr.class));
        assertThat(inr.getStatus()).isEqualTo("D");
    }

    @Test
    void shouldIgnoreNonInrParams_forIrrelevantInput() throws Exception {
        mockRequest.setParameter("clinic_no", "12");
        mockRequest.setParameter("not_inr_at_all", "x");

        String result = newAction().execute(mockRequest, mockResponse);

        assertThat(result).isEqualTo(PageSupport.NONE);
        verify(mockBillingDao, never()).persist(any());
        verify(mockBillingInrDao, never()).search_inrbilling_dt_billno(anyInt());
    }

    @Test
    void shouldIgnoreMalformedInrBillingParams_forInvalidParameterNames() throws Exception {
        mockRequest.setParameter("inrbilling", "on");
        mockRequest.setParameter("inrbillingABC", "on");

        String result = newAction().execute(mockRequest, mockResponse);

        assertThat(result).isEqualTo(PageSupport.NONE);
        verify(mockBillingDao, never()).persist(any());
        verify(mockBillingInrDao, never()).search_inrbilling_dt_billno(anyInt());
    }

    @Test
    void shouldThrowBillingValidationException_whenClinicNumberInvalid() {
        BillingInr inr = makeInr();
        when(mockBillingInrDao.findForUpdate(7)).thenReturn(inr);
        when(mockBillingInrDao.search_inrbilling_dt_billno(7))
                .thenReturn(Collections.singletonList(new Object[]{inr, makeDemo()}));
        mockRequest.setParameter("inrbilling7", "on");
        mockRequest.setParameter("clinic_no", "not-a-number");
        mockRequest.setParameter("xml_appointment_date", "2026-04-26");

        assertThatThrownBy(() -> newAction().execute(mockRequest, mockResponse))
                .isInstanceOf(BillingValidationException.class)
                .hasMessageContaining("clinic_no");

        verify(mockBillingDao, never()).persist(any());
        assertThat(transactions.commits).isZero();
    }

    @Test
    void shouldThrowSecurityException_whenSessionMissing() {
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(null);

        assertThatThrownBy(() -> DeclaredRights.check(newAction(), "execute", mockSecurityInfoManager, mockRequest))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_billing)");

        verify(mockBillingDao, never()).persist(any());
    }

    @Test
    void shouldThrowSecurityException_whenLackingBillingWritePrivilege() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(false);

        assertThatThrownBy(() -> DeclaredRights.check(newAction(), "execute", mockSecurityInfoManager, mockRequest))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_billing");

        verify(mockBillingDao, never()).persist(any());
    }

    @Test
    void shouldReturn405_whenNotPost() throws Exception {
        mockRequest.setMethod("GET");

        DeclaredMethods.refuse(newAction(), "execute", mockRequest, mockResponse);

        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(mockResponse.getHeader("Allow")).isEqualTo("POST");
        verify(mockBillingDao, never()).persist(any());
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
        mockRequest.setParameter("clinic_no", "12");
        mockRequest.setParameter("curUser", "carlosdoc");
        mockRequest.setParameter("curDate", "2026-04-26");
        mockRequest.setParameter("xml_appointment_date", "2026-04-26");
    }

    private void stubBillableRow(BillingInr inr) {
        when(mockBillingInrDao.findForUpdate(inr.getId())).thenReturn(inr);
        when(mockBillingInrDao.search_inrbilling_dt_billno(inr.getId()))
                .thenReturn(Collections.<Object[]>singletonList(new Object[]{inr, makeDemo()}));
        when(mockBillingInrDao.find(inr.getId().intValue())).thenReturn(inr);
        persistAssignsBillId(9999);
    }

    /** Like the IDENTITY column: persist gives the bill its generated id. */
    private void persistAssignsBillId(Integer id) {
        doAnswer(i -> {
            Object bill = i.getArgument(0);
            ReflectionTestUtils.setField(bill, "id", id);
            return null;
        }).when(mockBillingDao).persist(any(Billing.class));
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
    void shouldRefuseTheWholeBatch_whenARowWasBilledOnTheServiceDate() throws Exception {
        when(mockBillingInrDao.findForUpdate(7)).thenReturn(lockedRow(7, "A", "2026-04-26"));
        BillingInrReportViewModel page = stubRefusalPage();
        postBatchFor(7);

        String result = newAction().execute(mockRequest, mockResponse);

        assertThat(result).isEqualTo("refused");
        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
        assertThat(mockResponse.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(mockResponse.getContentAsString()).doesNotContain("self.close()");
        assertThat(mockRequest.getAttribute("reportInrModel")).isSameAs(page);
        assertThat(capturedRefusal()).isEqualTo(BILLED_ON_THIS_DATE);
        verify(mockBillingDao, never()).persist(any());
        verify(mockBillingDetailDao, never()).persist(any());
        verify(mockBillingInrDao, never()).search_inrbilling_dt_billno(anyInt());
        verify(mockBillingInrDao, never()).merge(any(BillingInr.class));
        assertThat(transactions.rollbacks).isEqualTo(1);
        assertThat(transactions.commits).isZero();
    }

    @Test
    void shouldBillNothing_whenOneOfSeveralRowsWasBilledOnTheServiceDate() throws Exception {
        BillingInr unbilled = lockedRow(3, "O", null);
        stubBillableRow(unbilled);
        when(mockBillingInrDao.findForUpdate(7)).thenReturn(lockedRow(7, "A", "2026-04-26"));
        stubRefusalPage();
        postBatchFor(3, 7);

        String result = newAction().execute(mockRequest, mockResponse);

        assertThat(result).isEqualTo("refused");
        assertThat(capturedRefusal()).startsWith("1 of the 2 selected INR rows");
        verify(mockBillingDao, never()).persist(any());
        verify(mockBillingDetailDao, never()).persist(any());
        verify(mockBillingInrDao, never()).merge(any(BillingInr.class));
        assertThat(unbilled.getStatus()).isEqualTo("O");
        assertThat(transactions.rollbacks).isEqualTo(1);
    }

    @Test
    void shouldBillTheRowAgain_whenItWasLastBilledOnAnEarlierDate() throws Exception {
        BillingInr inr = lockedRow(7, "A", "2026-03-26");
        stubBillableRow(inr);
        postBatchFor(7);

        String result = newAction().execute(mockRequest, mockResponse);

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getContentAsString()).contains("self.close()");
        verify(mockBillingDao, times(1)).persist(any(Billing.class));
        verify(mockBillingDetailDao, times(1)).persist(any(BillingDetail.class));
        assertThat(inr.getCreateDateTime()).isEqualTo(ConversionUtils.fromDateString("2026-04-26"));
        assertThat(transactions.commits).isEqualTo(1);
    }

    @Test
    void shouldLockTheRowsInAscendingOrder_whenSeveralRowsArePosted() throws Exception {
        stubBillableRow(lockedRow(12, "O", null));
        stubBillableRow(lockedRow(3, "O", null));
        postBatchFor(12, 3);

        newAction().execute(mockRequest, mockResponse);

        InOrder order = inOrder(mockBillingInrDao);
        order.verify(mockBillingInrDao).findForUpdate(3);
        order.verify(mockBillingInrDao).findForUpdate(12);
        order.verify(mockBillingInrDao).search_inrbilling_dt_billno(3);
        order.verify(mockBillingInrDao).search_inrbilling_dt_billno(12);
        verify(mockBillingDao, times(2)).persist(any(Billing.class));
        assertThat(transactions.begun).isEqualTo(1);
        assertThat(transactions.commits).isEqualTo(1);
    }

    @Test
    void shouldRollBackTheWholeBatchAndFreeTheToken_whenALaterRowFails() throws Exception {
        stubBillableRow(lockedRow(3, "O", null));
        stubBillableRow(lockedRow(7, "O", null));
        doNothing().doThrow(new IllegalStateException("synthetic detail failure"))
                .when(mockBillingDetailDao).persist(any(BillingDetail.class));
        postBatchFor(3, 7);

        assertThatThrownBy(() -> newAction().execute(mockRequest, mockResponse))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("synthetic detail failure");

        verify(mockBillingDao, times(2)).persist(any(Billing.class));
        assertThat(transactions.rollbacks).isEqualTo(1);
        assertThat(transactions.commits).isZero();
        assertThat(mockResponse.getContentAsString()).doesNotContain("self.close()");
        assertThat(FormSubmissionGuard.attempt(mockRequest.getSession(),
                mockRequest.getParameter(FormSubmissionGuard.PARAMETER), Scope.INR_BATCH, null, 0).verdict())
                .isEqualTo(Verdict.PROCEED);
    }

    @Test
    void shouldCloseTheWindowWithoutBilling_whenTheSameRenderingIsSubmittedTwice() throws Exception {
        stubBillableRow(lockedRow(7, "O", null));
        postBatchFor(7);
        assertThat(newAction().execute(mockRequest, mockResponse)).isEqualTo(PageSupport.NONE);

        MockHttpServletResponse secondResponse = new MockHttpServletResponse();
        String second = newAction().execute(mockRequest, secondResponse);

        assertThat(second).isEqualTo(PageSupport.NONE);
        assertThat(secondResponse.getContentAsString()).contains("self.close()");
        assertThat(secondResponse.getContentType()).contains("text/html");
        verify(mockBillingDao, times(1)).persist(any(Billing.class));
        verify(mockBillingInrDao, times(1)).findForUpdate(7);
        assertThat(transactions.begun).isEqualTo(1);
    }

    @Test
    void shouldRefuseAsStale_whenNoTokenIsPosted() throws Exception {
        postBatchFor(7);
        mockRequest.removeParameter(FormSubmissionGuard.PARAMETER);

        String result = newAction().execute(mockRequest, mockResponse);

        assertThat(result).isEqualTo(FormSubmissionGuard.REFUSED_RESULT);
        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
        assertThat(mockRequest.getAttribute("formSubmissionMessageKey")).isEqualTo("global.formSubmission.stale");
        verify(mockBillingInrDao, never()).search_inrbilling_dt_billno(anyInt());
        verifyNoInteractions(mockBillingInrDao, mockBillingDao, mockBillingDetailDao, mockAssembler);
        assertThat(transactions.begun).isZero();
    }

    @Test
    void shouldRefuseAsStale_whenTheTokenIsUnknown() throws Exception {
        postBatchFor(7);
        mockRequest.setParameter(FormSubmissionGuard.PARAMETER, "not-issued");

        String result = newAction().execute(mockRequest, mockResponse);

        assertThat(result).isEqualTo(FormSubmissionGuard.REFUSED_RESULT);
        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
        assertThat(mockRequest.getAttribute("formSubmissionMessageKey")).isEqualTo("global.formSubmission.stale");
        verify(mockBillingInrDao, never()).search_inrbilling_dt_billno(anyInt());
        verifyNoInteractions(mockBillingInrDao, mockBillingDao, mockBillingDetailDao, mockAssembler);
        assertThat(transactions.begun).isZero();
    }

    @Test
    void shouldRefuseAsUnconfirmed_whenTheFirstSubmissionRecordedNoOutcome() throws Exception {
        postBatchFor(7);
        // A first submission that started writing outside any transaction and recorded no result.
        try (FormSubmissionGuard.Claim first = FormSubmissionGuard.attempt(mockRequest.getSession(),
                mockRequest.getParameter(FormSubmissionGuard.PARAMETER), Scope.INR_BATCH, null, 0).claim()) {
            first.storageStarted();
        }

        String result = newAction().execute(mockRequest, mockResponse);

        assertThat(result).isEqualTo(FormSubmissionGuard.REFUSED_RESULT);
        assertThat(mockRequest.getAttribute("formSubmissionMessageKey"))
                .isEqualTo("global.formSubmission.unconfirmed");
        verifyNoInteractions(mockBillingInrDao, mockBillingDao, mockBillingDetailDao, mockAssembler);
    }

    @Test
    void shouldRefuseTheBatch_whenNoServiceDateIsPosted() throws Exception {
        stubRefusalPage();
        postBatchFor(7);
        mockRequest.removeParameter("xml_appointment_date");

        String result = newAction().execute(mockRequest, mockResponse);

        assertThat(result).isEqualTo("refused");
        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
        assertThat(capturedRefusal())
                .isEqualTo("Enter a service date before generating INR billing. Nothing was billed.");
        verify(mockBillingInrDao, never()).findForUpdate(anyInt());
        verify(mockBillingDao, never()).persist(any());
        assertThat(transactions.rollbacks).isEqualTo(1);
    }

    @Test
    void shouldLeaveTheTokenUnclaimed_whenTheRequestIsNotAPost() throws Exception {
        postBatchFor(7);
        mockRequest.setMethod("HEAD");

        DeclaredMethods.refuse(newAction(), "execute", mockRequest, mockResponse);

        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        verifyNoInteractions(mockBillingInrDao, mockBillingDao, mockBillingDetailDao, mockAssembler);
        assertThat(transactions.begun).isZero();
        assertThat(FormSubmissionGuard.attempt(mockRequest.getSession(),
                mockRequest.getParameter(FormSubmissionGuard.PARAMETER), Scope.INR_BATCH, null, 0).verdict())
                .isEqualTo(Verdict.PROCEED);
    }

    @Test
    void shouldEndWithoutAResult_whenTheCloseScriptCannotBeWritten() throws Exception {
        stubBillableRow(lockedRow(7, "O", null));
        postBatchFor(7);
        HttpServletResponse broken = mock(HttpServletResponse.class);
        when(broken.getWriter()).thenThrow(new java.io.IOException("synthetic client disconnect"));

        try (LogCapture logs = LogCapture.forLogger(ViewInrBillingGenerationController.class)) {
            assertThat(newAction().execute(mockRequest, broken)).isEqualTo(PageSupport.NONE);

            assertThat(logs.messages()).containsExactly("Failed to write window-close response");
        }
        verify(mockBillingDao, times(1)).persist(any(Billing.class));
        assertThat(transactions.commits).isEqualTo(1);
    }
}
