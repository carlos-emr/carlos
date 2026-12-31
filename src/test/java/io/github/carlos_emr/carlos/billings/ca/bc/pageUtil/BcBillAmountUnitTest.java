/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 *
 * This file is part of CARLOS EMR. See LICENSE for terms.
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingFormData;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingHistoryDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.service.BcFeeResolver;
import io.github.carlos_emr.carlos.billings.ca.bc.service.FeeRows;
import io.github.carlos_emr.carlos.billings.ca.bc.service.ServiceCodeAssociationService;
import io.github.carlos_emr.carlos.billings.ca.service.GstSettingsService;
import io.github.carlos_emr.carlos.commn.dao.AppointmentArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.BillingCdmServiceCodesDao;
import io.github.carlos_emr.carlos.commn.dao.BillingPaymentTypeDao;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.DiagnosticCodeDao;
import io.github.carlos_emr.carlos.commn.dao.DxresearchDAO;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** From the fee schedule over the bill form and its review into the stored bill. */
@DisplayName("What a stored bill of British Columbia costs")
@Tag("unit")
@Tag("billing")
class BcBillAmountUnitTest extends CarlosUnitTestBase {

    private final MockHttpSession session = new MockHttpSession();
    private final BillingmasterDAO claims = mock(BillingmasterDAO.class);

    @BeforeEach
    void openClinic() {
        SecurityInfoManager rights = createAndRegisterMock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), eq("_billing"), eq("w"), isNull())).thenReturn(true);
        registerMock(BillingServiceDao.class, FeeRows.schedule());
        registerMock(BillingmasterDAO.class, claims);
        registerMock(PlatformTransactionManager.class, new Transactions());
        when(createAndRegisterMock(GstSettingsService.class).getCurrentPercent()).thenReturn(new BigDecimal("5"));
        createAndRegisterMock(ServiceCodeAssociationService.class);
        createAndRegisterMock(DemographicCustDao.class);
        createAndRegisterMock(DxresearchDAO.class);
        createAndRegisterMock(DiagnosticCodeDao.class);
        createAndRegisterMock(BillingCdmServiceCodesDao.class);
        createAndRegisterMock(BillingPaymentTypeDao.class);
        createAndRegisterMock(ProviderDao.class);
        createAndRegisterMock(AppointmentArchiveDao.class);
        createAndRegisterMock(OscarAppointmentDao.class);
        Demographic patient = new Demographic();
        patient.setDemographicNo(101);
        patient.setLastName("FAKE-Lastname");
        patient.setFirstName("FAKE-First");
        patient.setHin("9000000001");
        patient.setHcType("BC");
        patient.setYearOfBirth("1980");
        patient.setMonthOfBirth("01");
        patient.setDateOfBirth("02");
        DemographicManager patients = createAndRegisterMock(DemographicManager.class);
        when(patients.getDemographic(any(), anyString())).thenReturn(patient);
        session.setAttribute("user", "999998");
        doAnswer(call -> {
            ReflectionTestUtils.setField(call.<Billing>getArgument(0), "id", 456);
            return null;
        }).when(claims).save(any(Billing.class));
        doAnswer(call -> {
            call.<Billingmaster>getArgument(0).setBillingmasterNo(789);
            return null;
        }).when(claims).save(any(Billingmaster.class));
    }

    /** The price as the form shows it, then the stored amount: tax on it, times the units. */
    @ParameterizedTest(name = "{0} {1} on {2}, {3} units: {4}, stored {5}")
    @CsvSource({"MSP,00100,2026-05-31,1,10.00,10.00", "MSP,00100,2026-06-01,1,12.00,12.00",
            "MSP,00100,2026-12-31,2,12.00,24.00", "MSP,00100,2024-01-01,1,10.00,10.00",
            "Pri,00100,2026-02-28,1,20.00,21.00", "Pri,00100,2026-12-01,1,25.00,26.25",
            "Pri,00100,2027-02-01,2,25.00,52.50", "Pri,00101,2026-12-01,1,15.00,15.00", "ICBC,00100,2026-12-01,1,12.00,12.00"})
    void shouldStoreThePriceOfTheForm_forTheTypeAndTheDayOfTheBill(String type, String code, String day, String units,
            String shown, String stored) throws Exception {
        BillingFormData page = new BillingFormData();
        BillingFormData.BillingService line = page.new BillingService(code, "FAKE", "0.00", "");
        page.setFeesOfBill(new BillingFormData.BillingService[] {line}, "Pri".equals(type),
                BcFeeResolver.dayOf(day));
        assertThat(line.getPrice()).isEqualTo(shown);

        String bill = review(type, code, day, units);
        save(bill);

        ArgumentCaptor<Billing> invoice = ArgumentCaptor.forClass(Billing.class);
        ArgumentCaptor<Billingmaster> claim = ArgumentCaptor.forClass(Billingmaster.class);
        verify(claims).save(invoice.capture());
        verify(claims).save(claim.capture());
        assertThat(claim.getValue().getBillingCode()).isEqualTo(code);
        assertThat(claim.getValue().getBillAmount()).isEqualTo(stored);
        assertThat(invoice.getValue().getTotal()).isEqualTo(stored);
    }

    /** Presses Continue on the bill form. */
    private String review(String type, String code, String day, String units) throws Exception {
        MockHttpServletRequest request = request();
        BillingSessionBean bill = new BillingSessionBean();
        bill.setPatientNo("101");
        bill.setApptNo("0");
        bill.setCreator("999998");
        bill.setBillRegion("BC");
        String key = BcBillStaging.open(request, bill);
        request.setParameter(BcBillStaging.KEY_PARAMETER, key);
        // The billing rules have their own tests.
        request.setParameter("ignoreWarn", "true");
        CreateBillingForm form = new CreateBillingForm();
        form.setXml_billtype(type);
        form.setXml_encounter("6");
        form.setXml_appointment_date(day);
        form.setXml_vdate(day);
        form.setXml_other1(code);
        form.setXml_other1_unit(units);
        form.setXml_provider("999998");
        form.setXml_location("00| FAKE");
        form.setXml_visittype("A| FAKE");
        form.setCorrespondenceCode("0");

        assertThat(newController(BillingCreateBillingController.class)
                .execute(request, new MockHttpServletResponse(), form, PageRequests.messages())).isEqualTo(PageSupport.SUCCESS);
        return key;
    }

    /** Presses "Save Bill" on the review. */
    private void save(String key) throws Exception {
        MockHttpServletRequest page = request();
        page.setParameter(BcBillStaging.KEY_PARAMETER, key);
        BcBillStaging.resume(page);
        MockHttpServletRequest request = request();
        request.setMethod("POST");
        request.setParameter(BcBillStaging.KEY_PARAMETER, key);
        request.setParameter(BcBillStaging.REVISION_PARAMETER, BcBillStaging.revision(page));
        request.setParameter(FormSubmissionGuard.PARAMETER,
                FormSubmissionGuard.issue(session, FormSubmissionGuard.Scope.BILLING_BC_SAVE, key));
        LoggedInInfo user = mock(LoggedInInfo.class);
        when(user.getLoggedInProviderNo()).thenReturn("999998");
        try (var signedIn = mockStatic(LoggedInInfo.class); var ignored = mockConstruction(BillingHistoryDAO.class)) {
            signedIn.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(jakarta.servlet.http.HttpServletRequest.class)))
                    .thenReturn(user);
            BillingSaveBillingForm form = new BillingSaveBillingForm();
            form.setSubmit("Save Bill");
            assertThat(newController(BillingSaveBillingController.class).execute(request, new MockHttpServletResponse(), form))
                    .isEqualTo(PageSupport.SUCCESS);
        }
    }

    private MockHttpServletRequest request() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setSession(session);
        return request;
    }

    private static final class Transactions extends AbstractPlatformTransactionManager {
        @Override
        protected Object doGetTransaction() {
            return new Object();
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {
            // Nothing is stored here.
        }

        @Override
        protected void doCommit(DefaultTransactionStatus status) {
            // Nothing is stored here.
        }

        @Override
        protected void doRollback(DefaultTransactionStatus status) {
            // Nothing is stored here.
        }
    }
}
