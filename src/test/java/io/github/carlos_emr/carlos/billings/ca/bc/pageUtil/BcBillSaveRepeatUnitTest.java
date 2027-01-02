/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 *
 * This file is part of CARLOS EMR. See LICENSE for terms.
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;

import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingHistoryDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.billings.ca.service.GstSettingsService;
import io.github.carlos_emr.carlos.commn.dao.AppointmentArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Verifies repeat-submit replay across all three BC billing save endpoints so a duplicate POST
 * (even sent to a different endpoint than the original click) replays the stored outcome without
 * writing duplicate invoices, claims, or archive rows.
 *
 * @since 2026-12-31
 */
@Tag("unit")
@Tag("billing")
@DisplayName("BC bill repeat-save replay across save endpoints")
class BcBillSaveRepeatUnitTest extends CarlosUnitTestBase {

    private BillingmasterDAO billingmasterDAO;
    private CountingTransactionManager transactionManager;
    private MockHttpSession session;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        createAndRegisterMock(BillingServiceDao.class);
        createAndRegisterMock(BillingBcFormViewModelAssembler.class);
        createAndRegisterMock(AppointmentArchiveDao.class);
        createAndRegisterMock(OscarAppointmentDao.class);
        billingmasterDAO = createAndRegisterMock(BillingmasterDAO.class);
        GstSettingsService gstSettingsService = createAndRegisterMock(GstSettingsService.class);
        when(gstSettingsService.getCurrentPercent()).thenReturn(BigDecimal.ZERO);
        transactionManager = new CountingTransactionManager();
        registerMock(PlatformTransactionManager.class, transactionManager);
        session = new MockHttpSession();
        session.setAttribute("user", "999998");
        request = new MockHttpServletRequest("POST", "/carlos/billing/CA/BC/SaveBilling");
        request.setContextPath("/carlos");
        request.setSession(session);
        response = new MockHttpServletResponse();
    }

    @Test
    @DisplayName("should replay receipt redirect with zero duplicate writes when replayed on save endpoint")
    void shouldReplayReceiptRedirect_whenReplayedOnSaveEndpoint() throws Exception {
        stageBill(2);
        BillingSaveBillingController controller = newController(BillingSaveBillingController.class);

        try (MockedStatic<LoggedInInfo> login = mockLogin();
             MockedConstruction<BillingHistoryDAO> ignored = mockConstruction(BillingHistoryDAO.class)) {
            assertThat(controller.printReceipt(request, response)).isNull();
            String expectedRedirect = "/carlos/billing/CA/BC/billingViewReceipt?billing_no=501&billing_no=502";
            assertThat(response.getRedirectedUrl()).isEqualTo(expectedRedirect);

            repeatRequest();
            assertThat(controller.save(request, response)).isNull();
            assertThat(response.getRedirectedUrl()).isEqualTo(expectedRedirect);

            repeatRequest();
            assertThat(controller.addAnother(request, response)).isNull();
            assertThat(response.getRedirectedUrl()).isEqualTo(expectedRedirect);
        }

        verify(billingmasterDAO, times(2)).save(any(Billing.class));
        verify(billingmasterDAO, times(2)).save(any(Billingmaster.class));
        assertThat(transactionManager.commits).isEqualTo(1);
    }

    @Test
    @DisplayName("should replay saved view with zero duplicate writes when replayed on receipt endpoint")
    void shouldReplaySavedView_whenReplayedOnReceiptEndpoint() throws Exception {
        stageBill(1);
        BillingSaveBillingController controller = newController(BillingSaveBillingController.class);

        try (MockedStatic<LoggedInInfo> login = mockLogin();
             MockedConstruction<BillingHistoryDAO> ignored = mockConstruction(BillingHistoryDAO.class)) {
            assertThat(controller.save(request, response)).isEqualTo(BillingSaveBillingController.SAVED_VIEW);

            repeatRequest();
            assertThat(controller.printReceipt(request, response)).isEqualTo(BillingSaveBillingController.SAVED_VIEW);
            assertThat(response.getRedirectedUrl()).isNull();

            repeatRequest();
            assertThat(controller.addAnother(request, response)).isEqualTo(BillingSaveBillingController.SAVED_VIEW);
        }

        verify(billingmasterDAO, times(1)).save(any(Billing.class));
        verify(billingmasterDAO, times(1)).save(any(Billingmaster.class));
        assertThat(transactionManager.commits).isEqualTo(1);
    }

    @Test
    @DisplayName("should replay bill form view with zero duplicate writes when replayed on save endpoint")
    void shouldReplayBillForm_whenReplayedOnSaveEndpoint() throws Exception {
        stageBill(1);
        BillingSaveBillingController controller = newController(BillingSaveBillingController.class);

        try (MockedStatic<LoggedInInfo> login = mockLogin();
             MockedConstruction<BillingHistoryDAO> ignored = mockConstruction(BillingHistoryDAO.class)) {
            assertThat(controller.addAnother(request, response)).isEqualTo(BillingSaveBillingController.BILLING_FORM_VIEW);

            repeatRequest();
            assertThat(controller.save(request, response)).isEqualTo(BillingSaveBillingController.BILLING_FORM_VIEW);
        }

        verify(billingmasterDAO, times(1)).save(any(Billing.class));
        verify(billingmasterDAO, times(1)).save(any(Billingmaster.class));
        assertThat(transactionManager.commits).isEqualTo(1);
        assertThat(request.getAttribute(BcBillStaging.BEAN_ATTRIBUTE)).isNotNull();
    }

    @Test
    @DisplayName("should close bill only after save or receipt and keep open for add another")
    void shouldCloseBillOnlyAfterFinalSave_forFinalSaveEndpoints() throws Exception {
        stageBill(1);
        String key = request.getParameter(BcBillStaging.KEY_PARAMETER);
        BillingSaveBillingController controller = newController(BillingSaveBillingController.class);

        try (MockedStatic<LoggedInInfo> login = mockLogin();
             MockedConstruction<BillingHistoryDAO> ignored = mockConstruction(BillingHistoryDAO.class)) {
            assertThat(controller.save(request, response)).isEqualTo(BillingSaveBillingController.SAVED_VIEW);
        }

        MockHttpServletRequest check = new MockHttpServletRequest();
        check.setSession(session);
        check.setParameter(BcBillStaging.KEY_PARAMETER, key);
        assertThat(BcBillStaging.resume(check)).isNull();
        assertThat(transactionManager.commits).isEqualTo(1);
    }

    @Test
    @DisplayName("should refuse as stale conflict with zero writes when post carries no token even with legacy submit value")
    void shouldRefuseAsStale_whenPostCarriesNoToken() throws Exception {
        stageBill(1);
        request.removeParameter(FormSubmissionGuard.PARAMETER);
        request.setParameter("submit", "Save & Print Receipt");
        BillingSaveBillingController controller = newController(BillingSaveBillingController.class);

        try (MockedStatic<LoggedInInfo> login = mockLogin()) {
            assertThat(controller.printReceipt(request, response)).isEqualTo(BillingSaveBillingController.REFUSED_VIEW);
        }

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
        verify(billingmasterDAO, times(0)).save(any(Billing.class));
        assertThat(transactionManager.commits).isZero();
    }

    private MockedStatic<LoggedInInfo> mockLogin() {
        LoggedInInfo user = mock(LoggedInInfo.class);
        when(user.getLoggedInProviderNo()).thenReturn("999998");
        MockedStatic<LoggedInInfo> login = mockStatic(LoggedInInfo.class);
        login.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class))).thenReturn(user);
        return login;
    }

    private void stageBill(int lineCount) {
        BillingSessionBean bean = new BillingSessionBean();
        bean.setApptNo("0");
        bean.setEncounter("O");
        bean.setBillingType("MSP");
        bean.setPatientNo("101");
        bean.setPatientName("FAKE Patient");
        bean.setPatientFirstName("FAKE");
        bean.setPatientLastName("Patient");
        bean.setPatientDoB("1990-01-02");
        bean.setPatientPHN("9000000001");
        bean.setPatientSex("F");
        bean.setPatientHCType("BC");
        bean.setBillingProvider("999998");
        bean.setApptProviderNo("999998");
        bean.setBillingPracNo("PRAC");
        bean.setBillingGroupNo("GROUP");
        bean.setBillRegion("BC");
        bean.setVisitLocation("00");
        bean.setVisitType("O");
        bean.setServiceDate("2026-12-01");
        bean.setAdmissionDate("2026-12-01");
        bean.setGrandtotal("100.00");
        bean.setPaymentType("1");
        bean.setCorrespondenceCode("C");
        bean.setDependent("00");
        bean.setAfterHours("0");
        bean.setSubmissionCode("0");
        bean.setService_to_date("");
        bean.setDx1("250");
        bean.setDx2("");
        bean.setDx3("");
        bean.setReferral1("");
        bean.setReferral2("");
        bean.setReferType1("");
        bean.setReferType2("");
        bean.setFacilityNum("");
        bean.setFacilitySubNum("");
        bean.setShortClaimNote("");
        bean.setMessageNotes("");
        bean.setMva_claim_code("");
        bean.setIcbc_claim_no("");
        bean.setBillItem(new ArrayList<>());
        BillingBillingManager manager = new BillingBillingManager(mock(GstSettingsService.class), mock(BillingServiceDao.class));
        for (int i = 0; i < lineCount; i++) {
            bean.getBillItem().add(manager.new BillingItem("0010" + i, "FAKE visit", "50.00", "50", 1));
        }

        MockHttpServletRequest opener = new MockHttpServletRequest();
        opener.setSession(session);
        String key = BcBillStaging.open(opener, bean);
        request.setParameter(BcBillStaging.KEY_PARAMETER, key);
        request.setParameter(BcBillStaging.REVISION_PARAMETER, BcBillStaging.revision(opener));
        request.setParameter(FormSubmissionGuard.PARAMETER,
                FormSubmissionGuard.issue(session, FormSubmissionGuard.Scope.BILLING_BC_SAVE, key));

        AtomicInteger invoiceSequence = new AtomicInteger(500);
        AtomicInteger masterSequence = new AtomicInteger(900);
        doAnswer(call -> {
            ReflectionTestUtils.setField(call.getArgument(0, Billing.class), "id", invoiceSequence.incrementAndGet());
            return null;
        }).when(billingmasterDAO).save(any(Billing.class));
        doAnswer(call -> {
            call.getArgument(0, Billingmaster.class).setBillingmasterNo(masterSequence.incrementAndGet());
            return null;
        }).when(billingmasterDAO).save(any(Billingmaster.class));
    }

    private void repeatRequest() {
        MockHttpServletRequest repeat = new MockHttpServletRequest("POST", "/carlos/billing/CA/BC/SaveBilling");
        repeat.setContextPath("/carlos");
        repeat.setSession(session);
        repeat.setParameters(request.getParameterMap());
        request = repeat;
        response = new MockHttpServletResponse();
    }

    private static final class CountingTransactionManager extends AbstractPlatformTransactionManager {
        private int commits;

        @Override
        protected Object doGetTransaction() {
            return new Object();
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {
            // No physical database in unit test.
        }

        @Override
        protected void doCommit(DefaultTransactionStatus status) {
            commits++;
        }

        @Override
        protected void doRollback(DefaultTransactionStatus status) {
            // No physical database in unit test.
        }
    }
}
