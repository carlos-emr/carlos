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

import java.math.BigDecimal;
import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageRoutes;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormFields;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.MSPReconcile;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.MSPBillingNote;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingHistoryDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingNote;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.billings.ca.service.GstSettingsService;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.commn.model.BillingService;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.BillingNoteDao;
import io.github.carlos_emr.carlos.billings.ca.service.LegacyBillingCorrectionVersion;
import io.github.carlos_emr.carlos.entities.WCB;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.BillRecipientsDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.BillingHistoryDao;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.DiagnosticCodeDao;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.RefusalNotice;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Routing and the POST-only save contract of the BC invoice list / adjust bill route (#4343).
 *
 * <p>Every link reaches {@code billing/CA/BC/reprocessBill} by GET, so GET must open a page and
 * never save: Bill Status without a bill, the adjust bill page with {@code billingmaster_no}.
 * A GET or HEAD that carries a save parameter is refused before anything is read or written.
 * A POST from the adjust bill page saves the posted fields through the action's own setters;
 * this used to read a {@code form} field that nothing filled.</p>
 *
 * @since 2026-10-07
 */
@DisplayName("BillingReProcessBillController (BC invoice list and adjust bill)")
@Tag("unit")
@Tag("billing")
@Tag("security")
class BillingReProcessBillControllerUnitTest extends CarlosUnitTestBase {

    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private MockedStatic<CarlosProperties> propertiesMock;
    private AutoCloseable mockitoCloseable;

    @Mock private SecurityInfoManager mockSecurityInfoManager;
    @Mock private BillingDao mockBillingDao;
    @Mock private BillingmasterDAO mockBillingmasterDao;
    @Mock private BillRecipientsDao mockBillRecipientsDao;
    @Mock private BillingHistoryDao mockBillingHistoryDao;
    @Mock private LoggedInInfo mockLoggedInInfo;
    @Mock private PlatformTransactionManager transactions;
    private final Billingmaster claim = new Billingmaster();
    private final Billing invoice = new Billing();
    private final Demographic patient = new Demographic();
    private final WCB workSafeForm = new WCB();

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    /** The form of the controller that was made last. */
    private BillingReProcessBillForm lastForm;

    @BeforeEach
    void setUp() {
        mockitoCloseable = MockitoAnnotations.openMocks(this);
        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();
        request.getSession().setAttribute("user", "999998");

        registerMock(SecurityInfoManager.class, mockSecurityInfoManager);
        registerMock(BillingDao.class, mockBillingDao);
        createAndRegisterMock(BillingNoteDao.class);
        registerMock(BillingmasterDAO.class, mockBillingmasterDao);
        registerMock(PlatformTransactionManager.class, transactions);
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        // The action's MSPReconcile field builds these at construction.
        registerMock(BillRecipientsDao.class, mockBillRecipientsDao);
        registerMock(BillingHistoryDao.class, mockBillingHistoryDao);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(mockLoggedInInfo);
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(true);

        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_billing", "w", "1")).thenReturn(true);
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(mockLoggedInInfo, 1)).thenReturn(true);
        CarlosProperties properties = org.mockito.Mockito.mock(CarlosProperties.class);
        when(properties.getProperty("billregion", "")).thenReturn("BC");
        when(properties.getProperty("billregion")).thenReturn("BC");
        when(properties.getProperty("dataCenterId")).thenReturn("12345");
        propertiesMock = mockStatic(CarlosProperties.class);
        propertiesMock.when(CarlosProperties::getInstance).thenReturn(properties);
    }

    @AfterEach
    void tearDown() throws Exception {
        if (propertiesMock != null) propertiesMock.close();
        if (loggedInInfoMock != null) loggedInInfoMock.close();
        if (mockitoCloseable != null) mockitoCloseable.close();
    }

    @Test
    void shouldKeepTheEightDigitDate_whenReadingAnOriginalClaim() {
        BillingReProcessBillController action = newController(BillingReProcessBillController.class);
        String originalNumber = action.constructOriginalMSPNumber("12345", "0000123", "20261105");
        assertThat(action.getDebitRequestSeqNum(originalNumber)).isEqualTo("0000123");
        assertThat(action.getDebitRequestDate(originalNumber)).isEqualTo("20261105");
        assertThat(action.getDebitRequestDate(originalNumber.substring(0, 12))).isEmpty();
        assertThat(action.getDebitRequestDate(null)).isEmpty();
    }

    @Test
    @DisplayName("should open Bill Status from a menu or invoice-list link that names no bill")
    void shouldOpenBillStatus_whenNoBillIsNamed() throws Exception {
        request.setMethod("GET");
        request.addParameter("lastName", "FAKE-BILL");

        assertThat(newController(BillingReProcessBillController.class).execute(request, response, new BillingReProcessBillForm())).isEqualTo(BillingReProcessBillController.LIST);
        verifyNoInteractions(mockBillingmasterDao, mockBillingDao, mockBillingHistoryDao);
    }

    @Test
    @DisplayName("should open the adjust bill page, without saving, from an Edit link")
    void shouldOpenAdjustBillPage_forEditLinkWithBillingmasterNo() throws Exception {
        request.setMethod("GET");
        request.addParameter("billingmaster_no", "41");
        Billing invoice = new Billing();
        invoice.setDemographicNo(1);
        when(mockBillingmasterDao.invoiceNumberForClaim(41)).thenReturn(7);
        when(mockBillingDao.find(7)).thenReturn(invoice);

        var controller = newController(BillingReProcessBillController.class);
        assertThat(controller.execute(request, response, new BillingReProcessBillForm())).isEqualTo(PageSupport.SUCCESS);
        assertThat(request.getAttribute("billingmaster_no")).isEqualTo("41");
        verifyNoInteractions(mockBillingHistoryDao);
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(mockLoggedInInfo, 1)).thenReturn(false);
        assertThatThrownBy(() -> controller.execute(request, response, new BillingReProcessBillForm()))
                .isInstanceOf(SecurityException.class);
    }

    @ParameterizedTest(name = "billingmaster_no=[{0}]")
    @ValueSource(strings = {"", " 41", "41x", "../41", "9999999999"})
    @DisplayName("should open Bill Status, not a broken adjust page, for a blank or malformed bill number")
    void shouldOpenBillStatus_forBlankOrMalformedBillingmasterNo(String value) throws Exception {
        request.setMethod("GET");
        request.addParameter("billingmaster_no", value);

        assertThat(newController(BillingReProcessBillController.class).execute(request, response, new BillingReProcessBillForm())).isEqualTo(BillingReProcessBillController.LIST);
        verifyNoInteractions(mockBillingmasterDao, mockBillingDao, mockBillingHistoryDao);
    }

    @ParameterizedTest(name = "{0} with {1}")
    @CsvSource({"GET, billCheck, 1_41", "HEAD, billCheck, 1_41", "GET, billingmasterNo, 41", "HEAD, billingmasterNo, 41"})
    @DisplayName("should refuse a GET or HEAD that carries a save parameter, before reading or writing a bill")
    void shouldRejectGetOrHead_whenSaveParameterPresent(String method, String parameter, String value) throws Exception {
        request.setMethod(method);
        request.addParameter(parameter, value);

        assertThat(newController(BillingReProcessBillController.class).execute(request, response, new BillingReProcessBillForm())).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(mockBillingmasterDao, mockBillingDao, mockBillingHistoryDao);
    }

    @ParameterizedTest(name = "{0} with {1}")
    @CsvSource({"POST, billingmasterNo, 41", "GET, billingmaster_no, 41", "GET, lastName, FAKE-BILL"})
    @DisplayName("should require billing write rights before opening or saving anything")
    void shouldThrowSecurityException_whenBillingWritePrivilegeMissing(String method, String parameter, String value) {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(false);
        request.setMethod(method);
        request.addParameter(parameter, value);

        assertThatThrownBy(() -> DeclaredRights.check(newController(BillingReProcessBillController.class), "execute", mockSecurityInfoManager, request))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_billing)");
        verifyNoInteractions(mockBillingmasterDao, mockBillingDao, mockBillingHistoryDao);
    }

    @Test
    @DisplayName("should save every field the adjust bill page posts, including the providerNo select")
    void shouldCopyEveryBoundField_intoSubmittedForm() throws Exception {
        request.setMethod("POST");
        BillingReProcessBillController action = newController(BillingReProcessBillController.class);
        BillingReProcessBillForm form = new BillingReProcessBillForm();
        List<Method> getters = new ArrayList<>();
        for (Method getter : BillingReProcessBill2Form.class.getMethods()) {
            if (getter.getName().startsWith("get") && getter.getParameterCount() == 0
                    && getter.getReturnType() == String.class) {
                getters.add(getter);
            }
        }
        // The save takes the patient and the invoice from the stored bill, not from the page.
        List<String> fromStoredBill = List.of("DemoNo", "BillNumber");
        for (Method getter : getters) {
            String property = getter.getName().substring(3);
            // The page posts each field under the name of its property.
            request.setParameter(Character.toLowerCase(property.charAt(0)) + property.substring(1), "FAKE-" + property);
        }
        assertThat(FormFields.fill(form, request, Locale.ENGLISH)).as("refused values").isEmpty();

        BillingReProcessBill2Form submitted = action.submittedForm(form);

        assertThat(getters).hasSizeGreaterThan(40);
        for (Method getter : getters) {
            String property = getter.getName().substring(3);
            Object expected = fromStoredBill.contains(property) ? null : "FAKE-" + property;
            assertThat(getter.invoke(submitted)).as(getter.getName()).isEqualTo(expected);
        }
    }

    @Test
    @DisplayName("should save under the stored bill's own patient and invoice, whatever the page's hidden fields say")
    void shouldUseStoredPatientAndInvoice_whenHiddenFieldsDiffer() {
        Billingmaster stored = new Billingmaster();
        stored.setBillingmasterNo(41);
        stored.setBillingNo(7);
        Billing bill = new Billing();
        bill.setDemographicNo(1);
        when(mockBillingmasterDao.invoiceNumberForClaim(41)).thenReturn(7);
        when(mockBillingDao.findForUpdate(7)).thenReturn(bill);
        when(mockBillingmasterDao.lockForRemittance(41)).thenReturn(stored);
        BillingReProcessBillController action = newController(BillingReProcessBillController.class);
        BillingReProcessBillForm form = new BillingReProcessBillForm();
        form.setBillingmasterNo("41");
        form.setDemoNo("2");
        form.setBillNumber("999");

        BillingReProcessBillController.StoredBill target = action.storedBill(action.submittedForm(form).getBillingmasterNo(), mockLoggedInInfo);

        assertThat(target.billingmaster()).isSameAs(stored);
        assertThat(target.demographicNo()).isEqualTo("1");
        assertThat(target.billNumber()).isEqualTo("7");
        var order = Mockito.inOrder(mockBillingDao, mockBillingmasterDao);
        order.verify(mockBillingDao).findForUpdate(7);
        order.verify(mockBillingmasterDao).lockForRemittance(41);
    }

    @Test
    void shouldRefuseStaleEdit_whenInvoiceOrClaimDisappearsOrMovesBeforeLock() {
        when(mockBillingmasterDao.invoiceNumberForClaim(41)).thenReturn(7);
        var action = newController(BillingReProcessBillController.class);
        assertThat(action.storedBill("41", mockLoggedInInfo)).isNull();
        when(mockBillingDao.findForUpdate(7)).thenReturn(invoice);
        assertThat(action.storedBill("41", mockLoggedInInfo)).isNull();
        claim.setBillingNo(8);
        when(mockBillingmasterDao.lockForRemittance(41)).thenReturn(claim);
        assertThat(action.storedBill("41", mockLoggedInInfo)).isNull();
    }

    private String submitCurrent(BillingReProcessBillController action) throws Exception {
        request.setParameter("correctionVersion", LegacyBillingCorrectionVersion.bcAdjustment(invoice, claim, "", ""));
        return action.execute(request, response, lastForm);
    }

    @ParameterizedTest
    @ValueSource(strings = {"absent", "invoice", "claim", "note"})
    void shouldRejectStaleCorrection_beforeEditingLockedRows(String changed) throws Exception {
        var action = edit("O");
        if (!"absent".equals(changed)) {
            String note = "note".equals(changed) ? "previous" : "";
            request.setParameter("correctionVersion", LegacyBillingCorrectionVersion.bcAdjustment(invoice, claim, "", note));
        }
        if ("invoice".equals(changed)) invoice.setStatus("S");
        if ("claim".equals(changed)) claim.setBillAmount("88.00");
        assertThat(action.execute(request, response, lastForm)).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
        assertThat(claim.getBillingstatus()).isEqualTo("R");
        verify(transactions).commit(argThat(TransactionStatus::isRollbackOnly));
        verifyNoInteractions(mockBillingHistoryDao);
    }

    private BillingReProcessBillController edit(String status) {
        request.setMethod("POST");
        request.addParameter("billingmasterNo", "41");
        claim.setBillingmasterNo(41);
        claim.setBillingNo(7);
        claim.setBillingstatus("R");
        claim.setPayeeNo("81234");
        claim.setPractitionerNo("91234");
        invoice.setDemographicNo(1);
        invoice.setProviderNo("BC54");
        invoice.setBillingtype("MSP");
        when(mockBillingmasterDao.invoiceNumberForClaim(41)).thenReturn(7);
        when(mockBillingDao.findForUpdate(7)).thenReturn(invoice);
        when(mockBillingmasterDao.lockForRemittance(41)).thenReturn(claim);
        // The form and the chart number of the claim, for the cases that make it a WorkSafeBC one.
        workSafeForm.setStatus("B");
        workSafeForm.setW_feeitem("12345");
        when(mockBillingmasterDao.lockWcbCorrectionFormId(41)).thenReturn(72);
        when(mockBillingmasterDao.lockTeleplanForm(7, 72)).thenReturn(workSafeForm);
        createAndRegisterMock(DemographicCustDao.class);
        createAndRegisterMock(DiagnosticCodeDao.class);
        patient.setFirstName("FAKE");
        patient.setLastName("TEST");
        patient.setHcType("BC");
        patient.setHin("9411800006");
        patient.setYearOfBirth("2000");
        patient.setMonthOfBirth("01");
        patient.setDateOfBirth("01");
        when(createAndRegisterMock(DemographicManager.class).getDemographic(mockLoggedInInfo, "1")).thenReturn(patient);
        var action = newController(BillingReProcessBillController.class);
        lastForm = new BillingReProcessBillForm();
        lastForm.setBillingmasterNo("41");
        lastForm.setLocationVisit("00");
        lastForm.setStatus(status);
        lastForm.setServiceDate("2026-10-15");
        lastForm.setSubmissionCode("C");
        lastForm.setCorrespondenceCode("0");
        lastForm.setService_code("12345");
        lastForm.setBillingAmount("12.50");
        return action;
    }

    @ParameterizedTest
    @CsvSource({"O,BC54,MSP,6", "W,'',WCB,6", "A,,Pri,9", "S,BC55,MSP,6", "I,BC55,MSP,6"})
    void shouldApplyEditsToLockedRows_whenSavingAClaim(String status, String physician, String type, int payment)
            throws Exception {
        var action = edit(status);
        lastForm.setProviderNo(physician);
        var provider = new Provider();
        provider.setBillingNo("84444");
        provider.setOhipNo("94444");
        when(createAndRegisterMock(ProviderDao.class).getProvider("BC55")).thenReturn(provider);
        if ("I".equals(status)) lastForm.setSubmit(BillingReProcessBillController.SUBMIT_REPROCESS_AND_RESUBMIT);
        try (var histories = Mockito.mockConstruction(BillingHistoryDAO.class)) {
            assertThat(submitCurrent(action)).isEqualTo(PageSupport.SUCCESS);
            verify(histories.constructed().getFirst()).createBillingHistoryArchive("41");
        }
        assertThat(claim.getBillingstatus()).isEqualTo("I".equals(status) ? "O" : status);
        assertThat(claim.getPaymentMethod()).isEqualTo(payment);
        assertThat(claim.getPayeeNo()).isEqualTo("BC55".equals(physician) ? "84444" : "81234");
        assertThat(invoice.getBillingtype()).isEqualTo(type);
        if ("I".equals(status)) {
            assertThat(invoice.getStatus()).isEqualTo("O");
            assertThat(request.getAttribute("close")).isEqualTo("true");
        }
        verify(transactions).commit(any());
        verify(mockBillingmasterDao, never()).update(any(Billingmaster.class));
        verify(mockBillingmasterDao, never()).update(any(Billing.class));
    }

    @ParameterizedTest
    @CsvSource({"T,'',0,'','',''", "T,61235,B,'',T,''", "B,61235,T,61236,B,T"})
    void shouldStoreNoReferralType_withoutAPractitionerNumber(String type1, String number1, String type2, String number2,
            String stored1, String stored2) throws Exception {
        var action = edit("O");
        lastForm.setReferalPracCD1(type1);
        lastForm.setReferalPrac1(number1);
        lastForm.setReferalPracCD2(type2);
        lastForm.setReferalPrac2(number2);
        try (var histories = Mockito.mockConstruction(BillingHistoryDAO.class)) {
            assertThat(submitCurrent(action)).isEqualTo(PageSupport.SUCCESS);
        }
        assertThat(claim.getReferralFlag1()).isEqualTo(stored1);
        assertThat(claim.getReferralFlag2()).isEqualTo(stored2);
        assertThat(claim.getReferralNo1()).isEqualTo(number1);
    }

    @ParameterizedTest
    @CsvSource({",12345", "' ',12345", "12345,", "12345,' '"})
    void shouldRejectIncompletePhysician_beforeEditingTheLockedBill(String payee, String practitioner) throws Exception {
        var action = edit("O");
        lastForm.setProviderNo("BC55");
        var provider = new Provider();
        provider.setBillingNo(payee);
        provider.setOhipNo(practitioner);
        when(createAndRegisterMock(ProviderDao.class).getProvider("BC55")).thenReturn(provider);

        assertThat(submitCurrent(action)).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(claim.getBillingstatus()).isEqualTo("R");
        assertThat(invoice.getProviderNo()).isEqualTo("BC54");
        verifyNoInteractions(mockBillingHistoryDao);
    }

    @ParameterizedTest
    @CsvSource({"10.00,2026-10-15,true,10.50", "10.00,2026-10-15,false,10.00", "' 10.00 ',2026-10-15,true,10.50",
            "10.00,,false,10.00", ",2026-10-15,false,12.50", "10.00,2026-09-30,true,8.00"})
    void shouldKeepThePrivateFeeAndTaxRules_whenSwitchingTheLockedInvoiceToPrivate(
            String fee, String date, boolean taxable, String amount) throws Exception {
        when(createAndRegisterMock(GstSettingsService.class).getCurrentPercent()).thenReturn(new BigDecimal("5"));
        var action = edit("P");
        lastForm.setServiceDate(date);
        var fees = createAndRegisterMock(BillingServiceDao.class);
        var earlier = privateFee("8.00", false, "2025-01-01");
        when(fees.findByServiceCode("A12345"))
                .thenReturn(fee == null ? List.of() : List.of(privateFee(fee, taxable, "2026-10-01"), earlier));
        try (var histories = Mockito.mockConstruction(BillingHistoryDAO.class)) {
            assertThat(submitCurrent(action)).isEqualTo(PageSupport.SUCCESS);
            verify(histories.constructed().getFirst()).createBillingHistoryArchive("41");
        }
        assertThat(invoice.getBillingtype()).isEqualTo("Pri");
        assertThat(claim.getBillAmount()).isEqualTo(amount);
        assertThat(claim.getPaymentMethod()).isEqualTo(9);
    }

    private static BillingService privateFee(String amount, boolean taxable, String from) {
        BillingService fee = new BillingService();
        fee.setValue(amount);
        fee.setGstFlag(taxable);
        fee.setBillingserviceDate(java.sql.Date.valueOf(from));
        return fee;
    }

    @Test
    void shouldCommitTheEditedLine_whenSavingFromBillStatus() throws Exception {
        var action = spy(edit("O"));
        request.removeParameter("billingmasterNo");
        request.setParameter("billCheck", "7_41");
        doReturn(action.submittedForm(lastForm)).when(action)
                .massEditForm(eq(request), any());
        try (var histories = Mockito.mockConstruction(BillingHistoryDAO.class)) {
            assertThat(submitCurrent(action)).isEqualTo("save");
            verify(histories.constructed().getFirst()).createBillingHistoryArchive("41");
        }
        verify(transactions).commit(any());
        assertThat(invoice.getStatus()).isEqualTo("O");
    }

    @ParameterizedTest
    @CsvSource({"0,12.5", "1,-12.5"})
    void shouldSettleTheLockedClaim_whenAnAdjustmentBalancesTheBill(String direction, double expected) throws Exception {
        var action = edit("");
        lastForm.setAdjAmount("12.50");
        lastForm.setAdjType(direction);
        action.msp = spy(action.msp);
        doReturn(0.0).when(action.msp).getAmountOwing("41", "12.50", "MSP");
        when(mockBillingDao.findByBillingMasterNo(41)).thenReturn(List.<Object[]>of(new Object[]{claim, invoice}));
        try (var histories = Mockito.mockConstruction(BillingHistoryDAO.class)) {
            assertThat(submitCurrent(action)).isEqualTo(PageSupport.SUCCESS);
            verify(histories.constructed().getFirst()).createBillingHistoryArchive("41", expected, MSPReconcile.PAYTYPE_IA);
        }
        assertThat(claim.getBillingstatus()).isEqualTo(MSPReconcile.SETTLED);
        verify(mockBillingmasterDao, never()).update(any(Billingmaster.class));
    }

    @ParameterizedTest
    @CsvSource({"R,MSP,Settle Bill,S", "R,MSP,Revert to PWE,E", "R,MSP,Resubmit Bill,O",
            "W,WCB,Resubmit Bill,W", "'',ICBC,Resubmit Bill,O", "O,MSP,Resubmit Bill,O"})
    void shouldApplyTheSelectedOperation_whenReprocessingDifferentClaimTypes(
            String status, String type, String submit, String expected) throws Exception {
        var action = edit(status);
        invoice.setBillingtype(type);
        lastForm.setSubmit(submit);
        lastForm.setAdjAmount("");
        try (var histories = Mockito.mockConstruction(BillingHistoryDAO.class)) {
            assertThat(submitCurrent(action)).isEqualTo(PageSupport.SUCCESS);
            verify(histories.constructed().getFirst()).createBillingHistoryArchive("41");
        }
        assertThat(claim.getBillingstatus()).isEqualTo(expected);
    }

    /**
     * The Teleplan file takes a waiting ICBC claim under the status of a waiting MSP claim (O). A claim that has
     * the ICBC status of older versions (I) is in no file, so nothing may store it and only a user may end it.
     */
    @ParameterizedTest(name = "claim status [{0}], change type [{1}], button [{2}]")
    @CsvSource({"R,'',Resubmit Bill,O,O,ICBC", "R,'',Reprocess and Resubmit Bill,O,O,ICBC",
            "R,'',Reprocess Bill,R,B,ICBC", "O,'',Reprocess Bill,O,B,ICBC", "B,'',Reprocess Bill,B,B,ICBC",
            "I,'',Reprocess Bill,I,B,ICBC", "I,'',Resubmit Bill,O,O,ICBC", "R,I,Reprocess Bill,O,O,ICBC",
            "R,X,Resubmit Bill,O,O,ICBC", "R,X,Reprocess Bill,X,B,ICBC", "I,'',Settle Bill,S,B,ICBC",
            // Only the type that the user picks makes it another insurer's claim.
            "R,O,Resubmit Bill,O,O,MSP", "I,O,Reprocess Bill,O,O,MSP", "R,W,Resubmit Bill,W,W,WCB"})
    void shouldKeepAnIcbcClaimInTheTeleplanFile_whenItIsCorrectedOrResubmitted(String stored, String changeType,
            String button, String claimStatus, String invoiceStatus, String billingType) throws Exception {
        var action = edit(changeType);
        claim.setBillingstatus(stored);
        invoice.setBillingtype("ICBC");
        invoice.setStatus("B");
        lastForm.setIcbcClaim("LU005213");
        lastForm.setSubmit(button);
        try (var _ = Mockito.mockConstruction(BillingHistoryDAO.class)) {
            assertThat(submitCurrent(action)).isEqualTo(PageSupport.SUCCESS);
        }
        assertThat(claim.getBillingstatus()).isEqualTo(claimStatus);
        assertThat(invoice.getStatus()).isEqualTo(invoiceStatus);
        assertThat(invoice.getBillingtype()).isEqualTo(billingType);
        assertThat(claim.getIcbcClaimNo()).isEqualTo("LU005213");
    }

    /** P60 takes Y or N. A claim keeps its code when the page posts none, or a text that is neither. */
    @ParameterizedTest(name = "stored [{0}], posted [{1}]")
    @CsvSource(nullValues = "NULL", value = {"N,Y,Y", "Y,N,N", "NULL,Y,Y", "0,N,N", "Y,NULL,Y", "Y,'',Y", "Y,X,Y",
            "N,y,N", "Y,'N ',Y", "0,NULL,0"})
    void shouldStoreTheMvaChoice_forYesOrNoOnly(String stored, String posted, String expected) throws Exception {
        var action = edit("");
        claim.setMvaClaimCode(stored);
        lastForm.setMvaClaim(posted);
        try (var _ = Mockito.mockConstruction(BillingHistoryDAO.class)) {
            assertThat(submitCurrent(action)).isEqualTo(PageSupport.SUCCESS);
        }
        assertThat(claim.getMvaClaimCode()).isEqualTo(expected);
    }

    @ParameterizedTest(name = "stored [{0}]")
    @CsvSource(nullValues = "NULL", value = {"Y,Y", "N,N", "0,0", "NULL,''"})
    void shouldKeepTheMvaCode_whenBillStatusResubmitsTheClaim(String stored, String expected) throws Exception {
        editFromBillStatus("R");
        claim.setMvaClaimCode(stored);
        try (var _ = Mockito.mockConstruction(BillingHistoryDAO.class);
             var _ = Mockito.mockConstruction(MSPBillingNote.class);
             var _ = Mockito.mockConstruction(BillingNote.class)) {
            assertThat(newController(BillingReProcessBillController.class).execute(request, response, new BillingReProcessBillForm())).isEqualTo("save");
        }
        assertThat(claim.getBillingstatus()).isEqualTo("O");
        assertThat(claim.getMvaClaimCode()).isEqualTo(expected);
    }

    /** Only a claim that goes out again opens its form, and only the type that the user picks changes the insurer. */
    @ParameterizedTest(name = "claim status [{0}], change type [{1}], button [{2}]")
    @CsvSource({"R,'',Reprocess Bill,R,B,WCB,B", "B,'',Reprocess Bill,B,B,WCB,B", "R,'',Settle Bill,S,B,WCB,B",
            "O,'',Settle Bill,S,B,WCB,B", "S,'',Revert to PWE,E,B,WCB,B", "R,X,Reprocess Bill,X,B,WCB,B",
            "R,'',Resubmit Bill,O,O,WCB,O", "R,'',Reprocess and Resubmit Bill,O,O,WCB,O", "R,X,Resubmit Bill,O,O,WCB,O",
            "O,'',Reprocess Bill,O,B,WCB,O", "R,W,Resubmit Bill,W,W,WCB,O", "R,O,Resubmit Bill,O,O,MSP,B",
            "R,O,Reprocess Bill,O,O,MSP,B"})
    void shouldLeaveTheClaimWithWorkSafe_whenItIsCorrectedOrResubmitted(String stored, String changeType, String button,
            String claimStatus, String invoiceStatus, String billingType, String formStatus) throws Exception {
        var action = edit(changeType);
        claim.setBillingstatus(stored);
        invoice.setBillingtype("WCB");
        invoice.setStatus("B");
        lastForm.setSubmit(button);
        try (var _ = Mockito.mockConstruction(BillingHistoryDAO.class)) {
            assertThat(submitCurrent(action)).isEqualTo(PageSupport.SUCCESS);
        }
        assertThat(claim.getBillingstatus()).isEqualTo(claimStatus);
        assertThat(invoice.getStatus()).isEqualTo(invoiceStatus);
        assertThat(invoice.getBillingtype()).isEqualTo(billingType);
        assertThat(workSafeForm.getStatus()).isEqualTo(formStatus);
        verify(transactions).commit(argThat(transaction -> !transaction.isRollbackOnly()));
    }

    /** A waiting claim counts too: a corrected service code that its form does not have would stop the next file. */
    @ParameterizedTest(name = "claim status [{0}], change type [{1}], button [{2}]")
    @CsvSource({"R,'',Resubmit Bill", "O,'',Reprocess Bill", "R,W,Reprocess Bill"})
    void shouldStoreNothing_whenTheWorkSafeFormIsForAnotherServiceCode(String stored, String changeType, String button)
            throws Exception {
        var action = edit(changeType);
        claim.setBillingstatus(stored);
        invoice.setBillingtype("WCB");
        lastForm.setSubmit(button);
        lastForm.setService_code("12346");
        try (var history = Mockito.mockConstruction(BillingHistoryDAO.class)) {
            assertThat(submitCurrent(action)).isEqualTo(PageSupport.NONE);
            assertThat(history.constructed()).isEmpty();
        }
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        assertThat(request.getAttribute(RefusalNotice.KEY_ATTRIBUTE)).isEqualTo("billing.billingCorrection.alert.wcbForm");
        assertThat(workSafeForm.getStatus()).isEqualTo("B");
        verify(transactions).commit(argThat(TransactionStatus::isRollbackOnly));
    }

    /** P102 of a WorkSafeBC record is the BC health number of the chart, and no record is for a dependent. */
    @ParameterizedTest(name = "chart number [{0}], dependent [{1}], change type [{2}], button [{3}]")
    @CsvSource(nullValues = "NULL", value = {"NULL,00,'',Resubmit Bill", "9411800007,00,'',Resubmit Bill",
            "9411800006,66,'',Resubmit Bill", "123456789,00,W,Reprocess Bill"})
    void shouldStoreNothing_whenTheWorkSafeRecordCannotNameTheWorker(String number, String dependent, String changeType,
            String button) throws Exception {
        var action = edit(changeType);
        invoice.setBillingtype("WCB");
        patient.setHin(number);
        lastForm.setDependentNo(dependent);
        lastForm.setSubmit(button);
        try (var history = Mockito.mockConstruction(BillingHistoryDAO.class)) {
            assertThat(submitCurrent(action)).isEqualTo(PageSupport.NONE);
            assertThat(history.constructed()).isEmpty();
        }
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        assertThat(request.getAttribute(RefusalNotice.KEY_ATTRIBUTE))
                .isEqualTo("billing.billingCorrection.alert.wcbHealthNumber");
        verify(transactions).commit(argThat(TransactionStatus::isRollbackOnly));
    }

    /** A claim that is only settled or corrected after its payment goes to nobody. Its form keeps what was sent. */
    @ParameterizedTest(name = "claim status [{0}], button [{1}]")
    @CsvSource({"R,Settle Bill", "S,Reprocess Bill"})
    void shouldLeaveTheNumberOnTheForm_whenTheClaimIsNotSentAgain(String stored, String button) throws Exception {
        var action = edit("");
        claim.setBillingstatus(stored);
        invoice.setBillingtype("WCB");
        workSafeForm.setW_phn("9012372173");
        lastForm.setSubmit(button);
        try (var _ = Mockito.mockConstruction(BillingHistoryDAO.class)) {
            assertThat(submitCurrent(action)).isEqualTo(PageSupport.SUCCESS);
        }
        assertThat(workSafeForm.getW_phn()).isEqualTo("9012372173");
    }

    @ParameterizedTest(name = "claim status [{0}]")
    @ValueSource(strings = {"R", "I"})
    void shouldPutTheIcbcClaimInTheNextTeleplanFile_whenBillStatusResubmitsIt(String stored) throws Exception {
        editFromBillStatus(stored);
        try (var _ = Mockito.mockConstruction(BillingHistoryDAO.class);
             var _ = Mockito.mockConstruction(MSPBillingNote.class);
             var _ = Mockito.mockConstruction(BillingNote.class)) {
            assertThat(newController(BillingReProcessBillController.class).execute(request, response, new BillingReProcessBillForm())).isEqualTo("save");
        }
        assertThat(request.getAttribute(BillingReProcessBillController.NOT_SAVED)).isEqualTo(Map.of());
        assertThat(claim.getBillingstatus()).isEqualTo("O");
        assertThat(claim.getPaymentMethod()).isEqualTo(6);
        assertThat(invoice.getStatus()).isEqualTo("O");
        assertThat(invoice.getBillingtype()).isEqualTo("ICBC");
    }

    @Test
    void shouldCheckTheDayAndHealthNumber_whenBillStatusResubmitsAnIcbcClaim() throws Exception {
        editFromBillStatus("R");
        try (var history = Mockito.mockConstruction(BillingHistoryDAO.class);
             var _ = Mockito.mockConstruction(MSPBillingNote.class);
             var _ = Mockito.mockConstruction(BillingNote.class)) {
            claim.setServiceDate("20260230");
            assertThat(newController(BillingReProcessBillController.class).execute(request, response, new BillingReProcessBillForm())).isEqualTo("save");
            assertThat(request.getAttribute(BillingReProcessBillController.NOT_SAVED))
                    .isEqualTo(Map.of("7", "billing.billingCorrection.alert.validServiceDate"));

            claim.setServiceDate("20261015");
            patient.setHcType("AB");
            patient.setHin(null);
            assertThat(newController(BillingReProcessBillController.class).execute(request, response, new BillingReProcessBillForm())).isEqualTo("save");
            assertThat(request.getAttribute(BillingReProcessBillController.NOT_SAVED))
                    .isEqualTo(Map.of("7", "error.refusal.healthNumberMissing"));
            history.constructed().forEach(archive -> verify(archive, never()).createBillingHistoryArchive("41"));
        }
        assertThat(claim.getBillingstatus()).isEqualTo("R");
        assertThat(invoice.getStatus()).isEqualTo("B");
    }

    /** An ICBC claim of invoice 7, ticked on Bill Status for Reprocess And Resubmit. */
    private void editFromBillStatus(String stored) {
        edit("");
        claim.setBillingstatus(stored);
        claim.setClarificationCode("00");
        claim.setBillAmount("12.50");
        claim.setServiceDate("20261015");
        invoice.setBillingtype("ICBC");
        invoice.setStatus("B");
        request.removeParameter("billingmasterNo");
        request.setParameter("billCheck", "7_41");
        request.setParameter("submitOperation", BillingReProcessBillController.SUBMIT_REPROCESS_AND_RESUBMIT);
    }

    @ParameterizedTest
    @ValueSource(strings = {"P", "A"})
    void shouldKeepSubmittedFees_whenTheLineWasAlreadyPrivate(String previous) throws Exception {
        var action = edit("P");
        claim.setBillingstatus(previous);
        var service = createAndRegisterMock(BillingServiceDao.class);
        try (var histories = Mockito.mockConstruction(BillingHistoryDAO.class)) {
            assertThat(submitCurrent(action)).isEqualTo(PageSupport.SUCCESS);
            verify(histories.constructed().getFirst()).createBillingHistoryArchive("41");
        }
        verifyNoInteractions(service);
        assertThat(claim.getBillAmount()).isEqualTo("12.50");
        assertThat(claim.getBillingCode()).isEqualTo("12345");
    }

    @Test
    void shouldArchiveTheOriginalReferenceAndBothNotes_whenEditingAnOutOfProvinceDebit() throws Exception {
        var action = edit("R");
        patient.setHcType("AB");
        patient.setHin("12345");
        patient.setVer("XY");
        lastForm.setSubmissionCode("E");
        lastForm.setDebitRequestSeqNum("0000123");
        lastForm.setDebitRequestDate(" 20261105 ");
        lastForm.setCorrespondenceCode("B");
        lastForm.setNotes("Test correspondence");
        lastForm.setMessageNotes("Test message");
        request.setParameter("WCBid", "72");
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("BC54");
        try (var histories = Mockito.mockConstruction(BillingHistoryDAO.class);
             var letters = Mockito.mockConstruction(MSPBillingNote.class);
             var messages = Mockito.mockConstruction(BillingNote.class)) {
            assertThat(submitCurrent(action)).isEqualTo(PageSupport.SUCCESS);
            verify(histories.constructed().getFirst()).createBillingHistoryArchive("41");
            verify(letters.constructed().getFirst()).addNote("41", "BC54", "Test correspondence");
            verify(messages.constructed().getFirst()).addNote("41", "BC54", "Test message");
        }
        assertThat(claim.getPhn()).isEqualTo("0000000000");
        assertThat(claim.getNameVerify()).isEqualTo("0000");
        assertThat(claim.getOinInsurerCode()).isEqualTo("AB");
        assertThat(claim.getOinRegistrationNo()).isEqualTo("12345XY");
        assertThat(claim.getOinBirthdate()).isEqualTo("20000101");
        assertThat(claim.getOriginalClaim()).isEqualTo("12345000012320261105");
        assertThat(claim.getWcbId()).isEqualTo(72);
    }

    /** A claim that names no insurer is a BC claim, which needs the patient's own number (Teleplan P14, P100). */
    @ParameterizedTest(name = "card type [{0}]")
    @NullSource
    @ValueSource(strings = {"", " ", "BC"})
    void shouldKeepTheHealthNumber_whenTheChartNamesNoOtherInsurer(String cardType) throws Exception {
        var action = edit("O");
        patient.setHcType(cardType);
        patient.setHin("9411800006");
        lastForm.setInsurerCode("");
        try (var _ = Mockito.mockConstruction(BillingHistoryDAO.class)) {
            assertThat(submitCurrent(action)).isEqualTo(PageSupport.SUCCESS);
        }
        assertThat(claim.getPhn()).isEqualTo("9411800006");
        assertThat(claim.getNameVerify()).isEqualTo("F TE");
        assertThat(claim.getOinInsurerCode()).isEmpty();
        assertThat(claim.getOinRegistrationNo()).isEmpty();
        verify(transactions).commit(any());
    }

    @ParameterizedTest(name = "[{0}]")
    @ValueSource(strings = {"2026/1/5", "2026-1-5", "2026.1.5", " 2026-01-05 ", "2026/01/05", "20260105"})
    void shouldStoreTheStandardDate_whenTheDateIsTypedInAnotherForm(String typed) throws Exception {
        var action = edit("O");
        claim.setServiceDate("20251231");
        lastForm.setServiceDate(typed);
        try (var _ = Mockito.mockConstruction(BillingHistoryDAO.class)) {
            assertThat(submitCurrent(action)).isEqualTo(PageSupport.SUCCESS);
        }
        assertThat(claim.getServiceDate()).isEqualTo("20260105");
        assertThat(invoice.getBillingDate()).isEqualTo("2026-01-05");
    }

    @ParameterizedTest(name = "[{0}]")
    @ValueSource(strings = {"2026/2/30", "20260230", "2026-02-30", "260105", "26/1/5", "1/5/2026", "2026-1", "", "today"})
    void shouldRefuseTheEdit_whenTheTypedDateNamesNoCertainDay(String typed) throws Exception {
        var action = edit("O");
        claim.setServiceDate("20251231");
        java.util.Date billed = java.sql.Date.valueOf("2025-12-31");
        invoice.setBillingDate(billed);
        lastForm.setServiceDate(typed);
        try (var history = Mockito.mockConstruction(BillingHistoryDAO.class)) {
            assertThat(submitCurrent(action)).isEqualTo(PageSupport.NONE);
            assertThat(history.constructed()).isEmpty();
        }
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        assertThat(response.getErrorMessage()).contains("billing date");
        assertThat(request.getAttribute(RefusalNotice.KEY_ATTRIBUTE))
                .isEqualTo("billing.billingCorrection.alert.validServiceDate");
        assertThat(claim.getServiceDate()).isEqualTo("20251231");
        assertThat(claim.getBillingstatus()).isEqualTo("R");
        assertThat(claim.getBillingCode()).isNotEqualTo("12345");
        assertThat(invoice.getBillingDate()).isEqualTo(billed);
    }

    /**
     * Settling or correcting an old bill must not fail over a date nobody touched, nor move it to another day.
     * The column cut a typed 2026/1/15 to 2026/1/1, so that text does not name the day for certain.
     */
    @ParameterizedTest(name = "[{0}]")
    @CsvSource(nullValues = "NULL", value = {"260105,260105", "20260230,20260230", "00000000,00000000", "'',''", "20251231,NULL",
            "2026/1/1,2026/1/1", "2026.1.3,2026.1.3", "2026/01/,2026/01/"})
    void shouldLeaveTheStoredDate_whenItWasNotChanged(String stored, String posted) throws Exception {
        var action = edit("S");
        claim.setServiceDate(stored);
        java.util.Date billed = java.sql.Date.valueOf("2025-12-31");
        invoice.setBillingDate(billed);
        lastForm.setServiceDate(posted);
        try (var _ = Mockito.mockConstruction(BillingHistoryDAO.class)) {
            assertThat(submitCurrent(action)).isEqualTo(PageSupport.SUCCESS);
        }
        assertThat(claim.getServiceDate()).isEqualTo(stored);
        assertThat(invoice.getBillingDate()).isEqualTo(billed);
        assertThat(claim.getBillingstatus()).isEqualTo("S");
    }

    /** Teleplan takes P30 as it is stored, so a claim that goes out again needs a certain day. */
    @ParameterizedTest(name = "[{0}], claim status [{1}], button [{2}], change type [{3}]")
    @CsvSource({"20260230,R,Resubmit Bill,R", "2026/1/1,E,Reprocess and Resubmit Bill,E", "2026/01/,R,'',O",
            "260105,O,Reprocess Bill,''", "'',R,Resubmit Bill,W", "00000000,S,Resubmit Bill,S"})
    void shouldRefuseTheClaim_whenItIsSentWithAnUnchangedUncertainDate(
            String stored, String status, String button, String changeType) throws Exception {
        refuseTheUncertainDate("MSP", stored, status, button, changeType);
        response = new MockHttpServletResponse();
        refuseTheUncertainDate("ICBC", stored, status, button, changeType);
    }

    private void refuseTheUncertainDate(String type, String stored, String status, String button, String changeType)
            throws Exception {
        var action = edit(changeType);
        invoice.setBillingtype(type);
        claim.setBillingstatus(status);
        claim.setServiceDate(stored);
        lastForm.setServiceDate(stored);
        lastForm.setSubmit(button);
        try (var history = Mockito.mockConstruction(BillingHistoryDAO.class)) {
            assertThat(submitCurrent(action)).isEqualTo(PageSupport.NONE);
            assertThat(history.constructed()).isEmpty();
        }
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        assertThat(request.getAttribute(RefusalNotice.KEY_ATTRIBUTE))
                .isEqualTo("billing.billingCorrection.alert.validServiceDate");
        assertThat(claim.getServiceDate()).isEqualTo(stored);
        assertThat(claim.getBillingstatus()).isEqualTo(status);
        assertThat(claim.getBillingCode()).isNotEqualTo("12345");
    }

    @Test
    void shouldRefuseDuplicateClaims_beforeWritingHistory() throws Exception {
        request.setMethod("POST");
        request.addParameter("billCheck", "7_41", "7_041");
        var controller = newController(BillingReProcessBillController.class);
        assertThat(controller.execute(request, response, new BillingReProcessBillForm())).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        verifyNoInteractions(mockBillingmasterDao, mockBillingDao, mockBillingHistoryDao);
    }

    @Test
    void shouldRejectSave_whenTheBoundClaimDiffersFromThePostedNumber() throws Exception {
        request.setMethod("POST");
        request.addParameter("billingmasterNo", "41");
        BillingReProcessBillForm form = new BillingReProcessBillForm();
        form.setBillingmasterNo("42");

        var controller = newController(BillingReProcessBillController.class);
        assertThat(controller.execute(request, response, form)).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        verifyNoInteractions(mockBillingmasterDao, mockBillingDao, mockBillingHistoryDao, transactions);
    }

    @Test
    void shouldRollBackEarlierLine_whenNextClaimDisappears() throws Exception {
        var action = spy(edit("O"));
        request.removeParameter("billingmasterNo");
        request.addParameter("billCheck", "7_41", "8_42");
        when(mockBillingmasterDao.invoiceNumberForClaim(42)).thenReturn(null);
        doReturn(action.submittedForm(lastForm)).when(action).massEditForm(eq(request), any());
        try (var histories = Mockito.mockConstruction(BillingHistoryDAO.class)) {
            assertThat(action.execute(request, response, lastForm)).isEqualTo(PageSupport.NONE);
            verify(histories.constructed().getFirst()).createBillingHistoryArchive("41");
        }
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
        verify(transactions).commit(argThat(TransactionStatus::isRollbackOnly));
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"Reprocess and Resubmit Bill,R,R", "Settle Bill,S,S"})
    void shouldCommitOnlyACompleteSelection_whenReprocessingSeveralBills(
            String operation, String unclear, String clear) throws Exception {
        edit("");
        request.removeParameter("billingmasterNo");
        request.setParameter("submitOperation", operation);
        request.addParameter("billCheck", "7_41", "8_42");
        claim.setServiceDate("20260230");
        var other = new Billingmaster();
        other.setBillingmasterNo(42);
        other.setBillingNo(8);
        other.setBillingstatus("R");
        other.setServiceDate("20261015");
        var otherInvoice = new Billing();
        otherInvoice.setDemographicNo(1);
        otherInvoice.setBillingtype("MSP");
        when(mockBillingDao.findForUpdate(8)).thenReturn(otherInvoice);
        when(mockBillingmasterDao.lockForRemittance(42)).thenReturn(other);
        when(mockBillingmasterDao.invoiceNumberForClaim(42)).thenReturn(8);
        for (Billingmaster line : List.of(claim, other)) {
            line.setClarificationCode("00");
            line.setBillAmount("12.50");
        }
        try (var _ = Mockito.mockConstruction(BillingHistoryDAO.class);
             var _ = Mockito.mockConstruction(MSPBillingNote.class);
             var _ = Mockito.mockConstruction(BillingNote.class)) {
            assertThat(newController(BillingReProcessBillController.class).execute(request, response, new BillingReProcessBillForm())).isEqualTo("save");
        }
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        assertThat(claim.getBillingstatus()).isEqualTo(unclear);
        assertThat(claim.getServiceDate()).isEqualTo("20260230");
        assertThat(other.getBillingstatus()).isEqualTo(clear);
        verify(transactions).commit(argThat(tx -> tx.isRollbackOnly() == "R".equals(unclear)));
        assertThat(request.getAttribute(BillingReProcessBillController.NOT_SAVED)).isEqualTo("S".equals(unclear) ? Map.of()
                : Map.of("7", "billing.billingCorrection.alert.validServiceDate"));
    }

    @ParameterizedTest(name = "[{0}]")
    @CsvSource({"2026/1/5,2026/1/5,20260105", "2026/1/1,20260101,20260101", "2026/1/1,2026/1/15,20260115"})
    void shouldBringAnOldDateIntoTheStandardForm_whenItsDayIsCertain(String stored, String posted, String saved)
            throws Exception {
        var action = edit("S");
        claim.setServiceDate(stored);
        lastForm.setServiceDate(posted);
        try (var _ = Mockito.mockConstruction(BillingHistoryDAO.class)) {
            assertThat(submitCurrent(action)).isEqualTo(PageSupport.SUCCESS);
        }
        assertThat(claim.getServiceDate()).isEqualTo(saved);
    }

    /**
     * Bill Status takes the insurer from the stored claim. Once the chart holds a BC number, the province the
     * claim named before has no registration for it, so the claim goes out as a BC claim with that number. Pay
     * patient, institutional and WorkSafeBC codes are for BC patients and stay.
     */
    @ParameterizedTest(name = "stored insurer [{0}], card type [{1}]")
    @CsvSource(nullValues = "NULL", value = {"AB,BC,''", "AB,'',''", "AB,NULL,''", "QC,BC,''", "'',BC,''",
            "PP,BC,PP", "IN,BC,IN", "WC,'',WC"})
    void shouldNotKeepAnotherProvincesCode_whenTheChartNamesNoOtherInsurer(
            String storedInsurer, String cardType, String expected) throws Exception {
        edit("O");
        patient.setHcType(cardType);
        patient.setHin("9411800006");
        claim.setPhn("0000000000");
        claim.setClarificationCode("00");
        claim.setBillAmount("12.50");
        claim.setServiceDate("20261015");
        claim.setOinInsurerCode(storedInsurer);
        claim.setOinRegistrationNo("123456789");
        request.removeParameter("billingmasterNo");
        request.setParameter("billCheck", "7_41");
        request.setParameter("submitOperation", BillingReProcessBillController.SUBMIT_REPROCESS_AND_RESUBMIT);
        try (var _ = Mockito.mockConstruction(BillingHistoryDAO.class);
             var _ = Mockito.mockConstruction(MSPBillingNote.class);
             var _ = Mockito.mockConstruction(BillingNote.class)) {
            assertThat(newController(BillingReProcessBillController.class).execute(request, response, new BillingReProcessBillForm())).isEqualTo("save");
        }
        assertThat(claim.getOinInsurerCode()).isEqualTo(expected);
        assertThat(claim.getPhn()).isEqualTo("9411800006");
        assertThat(claim.getOinRegistrationNo()).isEqualTo("IN".equals(expected) ? "123456789" : "");
        verify(transactions).commit(any());
    }

    /**
     * P14 holds zeros on these claims, so the registration is the only number that names the patient. A chart
     * that lost its card type or its number says nothing against the insurer and the number already billed.
     */
    @ParameterizedTest(name = "chart type [{0}], number [{1}], posted insurer [{2}]")
    @CsvSource(nullValues = "NULL", value = {
            "AB,NULL,'',AB,123456789", "AB,' ',AB,AB,123456789", "AB,987654321,AB,AB,987654321",
            "'',123456789,AB,AB,123456789", "NULL,123456789,'',AB,123456789", "NULL,NULL,AB,AB,123456789",
            "AB,000000000,AB,AB,123456789", "'',9411800006,AB,'',''", "'',123456789,PP,PP,''", "BC,123456789,AB,'',''"})
    void shouldNameTheInsurerAndItsNumberTogether_whenTheChartHasLostOneOfThem(
            String cardType, String chartNumber, String posted, String insurer, String registration) throws Exception {
        var action = edit("O");
        patient.setHcType(cardType);
        patient.setHin(chartNumber);
        lastForm.setInsurerCode(posted);
        claim.setOinInsurerCode("AB");
        claim.setOinRegistrationNo("123456789");
        try (var _ = Mockito.mockConstruction(BillingHistoryDAO.class)) {
            assertThat(submitCurrent(action)).isEqualTo(PageSupport.SUCCESS);
        }
        assertThat(claim.getOinInsurerCode()).isEqualTo(insurer);
        assertThat(claim.getOinRegistrationNo()).isEqualTo(registration);
        assertThat(claim.getPhn()).isEqualTo(registration.isEmpty() ? chartNumber : "0000000000");
    }

    /** The check digit tells a BC health number from another province's, so the claim was billed to the wrong plan. */
    @ParameterizedTest(name = "billed as [{0}] with [{1}], card type [{2}], posted insurer [{3}]")
    @CsvSource(nullValues = "NULL", value = {"AB,9411800006,'','','',9411800006", "AB,9411800006,NULL,AB,'',9411800006",
            "AB,9411800006,'',PP,PP,9411800006", "ON,9411800007,'','',ON,0000000000"})
    void shouldBillTheBcNumber_whenItWasSentToAnotherProvinceByMistake(
            String billed, String number, String cardType, String posted, String insurer, String phn) throws Exception {
        var action = edit("O");
        patient.setHcType(cardType);
        patient.setHin(number);
        lastForm.setInsurerCode(posted);
        claim.setOinInsurerCode(billed);
        claim.setOinRegistrationNo(number);
        try (var _ = Mockito.mockConstruction(BillingHistoryDAO.class)) {
            assertThat(submitCurrent(action)).isEqualTo(PageSupport.SUCCESS);
        }
        assertThat(claim.getOinInsurerCode()).isEqualTo(insurer);
        assertThat(claim.getPhn()).isEqualTo(phn);
        assertThat(claim.getOinRegistrationNo()).isEqualTo("ON".equals(insurer) ? number : "");
    }

    /** Teleplan would get the insurer with zeros, and nothing on the claim would name the patient. */
    @ParameterizedTest(name = "chart type [{0}], number [{1}], billed as [{2}] with [{3}]")
    @CsvSource(nullValues = "NULL", value = {"SK,'',AB,123456789", "AB,NULL,AB,''", "AB,' ',AB,000000000",
            "SK,0000000000,AB,123456789", "SK,NULL,'',''"})
    void shouldSendNoClaim_whenTheChartNamesAnotherInsurerWithoutANumber(
            String cardType, String chartNumber, String billed, String registration) throws Exception {
        var action = edit("O");
        patient.setHcType(cardType);
        patient.setHin(chartNumber);
        claim.setPhn("0000000000");
        claim.setOinInsurerCode(billed);
        claim.setOinRegistrationNo(registration);
        claim.setServiceDate("20261014");

        try (var _ = Mockito.mockConstruction(BillingHistoryDAO.class)) {
            assertThat(submitCurrent(action)).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
            assertThat(request.getAttribute(RefusalNotice.KEY_ATTRIBUTE)).isEqualTo("error.refusal.healthNumberMissing");
            assertThat(claim.getBillingstatus()).isEqualTo("R");
            assertThat(claim.getServiceDate()).isEqualTo("20261014");

            lastForm.setStatus("");
            lastForm.setSubmit(BillingReProcessBillController.SUBMIT_SETTLE);
            assertThat(submitCurrent(action)).as("a settled claim is not sent").isEqualTo(PageSupport.SUCCESS);
        }
        assertThat(claim.getBillingstatus()).isEqualTo("S");
        assertThat(claim.getOinInsurerCode()).isEqualTo(billed);
        assertThat(claim.getOinRegistrationNo()).isEqualTo(registration);
        assertThat(claim.getPhn()).isEqualTo("0000000000");
    }

    @Test
    void shouldKeepTheNumberOfTheClaim_whenBillStatusCannotSendItAgain() throws Exception {
        edit("");
        patient.setHcType("SK");
        patient.setHin(null);
        claim.setPhn("0000000000");
        claim.setClarificationCode("00");
        claim.setBillAmount("12.50");
        claim.setServiceDate("20261015");
        claim.setOinInsurerCode("AB");
        claim.setOinRegistrationNo("123456789");
        request.removeParameter("billingmasterNo");
        request.setParameter("billCheck", "7_41");
        request.setParameter("submitOperation", BillingReProcessBillController.SUBMIT_REPROCESS_AND_RESUBMIT);
        try (var _ = Mockito.mockConstruction(BillingHistoryDAO.class);
             var _ = Mockito.mockConstruction(MSPBillingNote.class);
             var _ = Mockito.mockConstruction(BillingNote.class)) {
            assertThat(newController(BillingReProcessBillController.class).execute(request, response, new BillingReProcessBillForm())).isEqualTo("save");
        }
        assertThat(request.getAttribute(BillingReProcessBillController.NOT_SAVED))
                .isEqualTo(Map.of("7", "error.refusal.healthNumberMissing"));
        assertThat(claim.getBillingstatus()).isEqualTo("R");
        assertThat(claim.getOinInsurerCode()).isEqualTo("AB");
        assertThat(claim.getOinRegistrationNo()).isEqualTo("123456789");
    }

    @Test
    void shouldNameNoInsurer_whenNeitherTheChartNorTheClaimHoldsANumber() throws Exception {
        var action = edit("O");
        patient.setHcType("");
        lastForm.setInsurerCode("AB");
        claim.setOinInsurerCode("AB");
        claim.setOinRegistrationNo("");
        try (var _ = Mockito.mockConstruction(BillingHistoryDAO.class)) {
            assertThat(submitCurrent(action)).isEqualTo(PageSupport.SUCCESS);
        }
        assertThat(claim.getOinInsurerCode()).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"true,''", "false,invalid"})
    void shouldOnlyClearAnExistingNote_whenABlankMessageIsSubmitted(boolean existing, String wcbId) throws Exception {
        var action = edit("O");
        lastForm.setMessageNotes(" ");
        patient.setHin(" 1234567890 ");
        patient.setVer(" Z ");
        request.setParameter("WCBid", wcbId);
        claim.setWcbId(71);
        try (var _ = Mockito.mockConstruction(BillingHistoryDAO.class);
             var messages = Mockito.mockConstruction(BillingNote.class,
                     (note, context) -> when(note.hasNote("41")).thenReturn(existing))) {
            assertThat(submitCurrent(action)).isEqualTo(PageSupport.SUCCESS);
            verify(messages.constructed().getFirst(), times(existing ? 1 : 0))
                    .addNote(eq("41"), any(), eq(" "));
        }
        assertThat(claim.getPhn()).isEqualTo("1234567890");
        assertThat(claim.getNameVerify()).isEqualTo("F TE");
        assertThat(claim.getWcbId()).isEqualTo(71);
    }

    @Test
    void shouldStoreTheNameCheckInPlainLetters_whenTheChartNameHasAccents() throws Exception {
        var action = edit("O");
        patient.setFirstName("\u00c9MILE-FAKE");
        patient.setLastName("E\u0301THIER-FAKE");
        try (var _ = Mockito.mockConstruction(BillingHistoryDAO.class)) {
            assertThat(submitCurrent(action)).isEqualTo(PageSupport.SUCCESS);
        }
        assertThat(claim.getNameVerify()).isEqualTo("E ET");
    }

    @Test
    void shouldReopenAnExistingClaim_whenTheStoredStatusIsBlank() throws Exception {
        var action = edit("O");
        claim.setBillingstatus(null);
        try (var histories = Mockito.mockConstruction(BillingHistoryDAO.class)) {
            assertThat(submitCurrent(action)).isEqualTo(PageSupport.SUCCESS);
            verify(histories.constructed().getFirst()).createBillingHistoryArchive("41");
        }
        assertThat(claim.getBillingstatus()).isEqualTo("O");
        verify(transactions).commit(any());
    }

    @Test
    void shouldRollBackBeforeArchiving_whenTheDebitDateIsMalformed() {
        var action = edit("R");
        lastForm.setSubmissionCode("E");
        lastForm.setDebitRequestDate("bad");
        assertThatThrownBy(() -> submitCurrent(action)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("debit request date");
        verify(transactions).rollback(any());
        verifyNoInteractions(mockBillingHistoryDao);
    }

    @ParameterizedTest
    @ValueSource(strings = {"no amount", "NaN", "Infinity"})
    void shouldRollBackBeforeArchiving_whenTheAdjustmentIsInvalid(String amount) {
        var action = edit("O");
        lastForm.setAdjAmount(amount);
        assertThatThrownBy(() -> submitCurrent(action)).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Invalid BC billing adjustment");
        verify(transactions).rollback(any());
        verifyNoInteractions(mockBillingHistoryDao);
    }

    @ParameterizedTest(name = "{0}=[{1}]")
    @CsvSource({"billingmasterNo, ''", "billingmasterNo, 41x", "billingmasterNo, 9999999999", "billCheck, 41", "billCheck, 1_x"})
    @DisplayName("should answer a malformed save with 400 before reading or writing a bill")
    void shouldRejectSave_whenBillNumberMalformed(String parameter, String value) throws Exception {
        request.setMethod("POST");
        request.addParameter(parameter, value);
        BillingReProcessBillForm form = new BillingReProcessBillForm();
        form.setBillingmasterNo(request.getParameter("billingmasterNo"));

        assertThat(newController(BillingReProcessBillController.class).execute(request, response, form)).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        verifyNoInteractions(mockBillingmasterDao, mockBillingDao, mockBillingHistoryDao);
    }

    @Test
    @DisplayName("should answer a save for a bill that does not exist with 404, writing nothing")
    void shouldRejectSave_whenBillDoesNotExist() throws Exception {
        request.setMethod("POST");
        request.addParameter("billingmasterNo", "41");
        BillingReProcessBillController action = newController(BillingReProcessBillController.class);
        BillingReProcessBillForm form = new BillingReProcessBillForm();
        form.setBillingmasterNo("41");

        when(mockBillingmasterDao.invoiceNumberForClaim(41)).thenReturn(null);
        assertThat(action.execute(request, response, form)).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
        verify(mockBillingmasterDao, never()).update(any(Billingmaster.class));
        verifyNoInteractions(mockBillingDao, mockBillingHistoryDao);
    }

    @Test
    @DisplayName("should treat a submit with no button as no button, not as a missing value")
    void shouldDefaultSubmitToEmpty_whenNoButtonWasPosted() {
        BillingReProcessBillController action = newController(BillingReProcessBillController.class);
        BillingReProcessBillForm form = new BillingReProcessBillForm();
        form.setBillingmasterNo("41");

        assertThat(action.submittedForm(form).getSubmit()).isEmpty();
    }

    @Test
    @DisplayName("should map the open, save and list results to the two BC pages")
    void shouldMapResults_toAdjustBillAndBillStatusPages() {
        PageRoutes.Route route = PageRoutes.of("/billing/CA/BC/reprocessBill");

        assertThat(route.controllerType()).isEqualTo(BillingReProcessBillController.class);
        assertThat(route.page("success")).isEqualTo("/WEB-INF/jsp/billing/CA/BC/adjustBill.jsp");
        assertThat(route.page("save")).isEqualTo("/WEB-INF/jsp/billing/CA/BC/billStatus.jsp");
        assertThat(route.page("list")).isEqualTo("/WEB-INF/jsp/billing/CA/BC/billStatus.jsp");
    }

    @Test
    @DisplayName("should post a fixed, recognised value from every adjust bill button, whatever the language")
    void shouldPostRecognisedSubmitValues_fromEveryAdjustBillButton() throws IOException {
        String jsp = Files.readString(projectPath("src/main/webapp/WEB-INF/jsp/billing/CA/BC/adjustBill.jsp"),
                StandardCharsets.UTF_8);
        List<String> recognised = List.of(BillingReProcessBillController.SUBMIT_REPROCESS, BillingReProcessBillController.SUBMIT_RESUBMIT,
                BillingReProcessBillController.SUBMIT_REPROCESS_AND_RESUBMIT, BillingReProcessBillController.SUBMIT_SETTLE,
                BillingReProcessBillController.SUBMIT_REVERT_TO_PWE);
        Matcher button = Pattern.compile("<(input|button)\\b[^>]*\\bname=\"submit\"[^>]*>").matcher(jsp);
        List<String> values = new ArrayList<>();
        while (button.find()) {
            assertThat(button.group(1)).as("a translated <input> label would be posted as the value: %s", button.group())
                    .isEqualTo("button");
            Matcher value = Pattern.compile("\\bvalue=\"([^\"]*)\"").matcher(button.group());
            assertThat(value.find()).as(button.group()).isTrue();
            values.add(value.group(1));
        }

        assertThat(values).hasSize(6).allSatisfy(v -> assertThat(recognised).contains(v)).containsAll(recognised);
    }

    private static Path projectPath(String relative) {
        Path current = Path.of(System.getProperty("basedir", System.getProperty("user.dir"))).toAbsolutePath();
        for (int up = 0; current != null && up < 6; up++, current = current.getParent()) {
            Path candidate = current.resolve(relative);
            if (Files.isRegularFile(candidate)) {
                return candidate;
            }
        }
        throw new IllegalStateException("Unable to locate " + relative);
    }

    @Test
    void shouldRefuseExponentNotation_whenValidatingSubmittedFees() {
        assertThatThrownBy(() -> BillingReProcessBillController.feeAmount("P", null, "1", null, "1E9", null))
                .isInstanceOf(NumberFormatException.class);
        assertThatThrownBy(() -> BillingReProcessBillController.feeAmount("P", null, "1", null, "1e9", null))
                .isInstanceOf(NumberFormatException.class);
        assertThatThrownBy(() -> BillingReProcessBillController.feeAmount("P", "10.00", "1e3", null, null, null))
                .isInstanceOf(NumberFormatException.class);
    }

    @ParameterizedTest
    @CsvSource({"P,12.345,19.00,22.00,12.35", "E,12.34,19.00,22.00,0.00",
            "P,,90071992547409.925,99.99,90071992547409.93", "P,,,1.005,1.01", "P,,,,0.00"})
    void shouldPreserveExactDecimalAmounts_whenSwitchingToPrivateFees(
            String mode, String fee, String submitted, String form, String expected) {
        assertThat(BillingReProcessBillController.feeAmount(mode, fee, "1", null, submitted, form)).isEqualTo(expected);
    }

    /** Matches adjustBill.jsp calculateFee: unit fee x units, then GST on the line when flagged. */
    @ParameterizedTest
    @CsvSource({"30.00,2,,60.00", "30.00,'',,30.00", "12.345,3,,37.04", "30.00,2,5,63.00",
            "30.00,1.5,5,47.25", "10.00,3,0,30.00"})
    void shouldApplyUnitsAndGst_whenSwitchingToPrivateFees(String fee, String units, String gst, String expected) {
        BigDecimal percent = gst == null ? null : new BigDecimal(gst);
        assertThat(BillingReProcessBillController.feeAmount("P", fee, units, percent, "99.99", "88.88"))
                .isEqualTo(expected);
    }

    @Test
    void shouldKeepInstitutionalRegistration_whenInsurerIsUnchanged() throws Exception {
        var action = edit("O");
        lastForm.setInsurerCode("IN");
        claim.setOinInsurerCode("IN");
        claim.setOinRegistrationNo("12345678");

        try (var _ = Mockito.mockConstruction(BillingHistoryDAO.class)) {
            assertThat(submitCurrent(action)).isEqualTo(PageSupport.SUCCESS);
        }

        assertThat(claim.getOinInsurerCode()).isEqualTo("IN");
        assertThat(claim.getOinRegistrationNo()).isEqualTo("12345678");
    }

    @ParameterizedTest
    @CsvSource({"IN,''", "IN,000000000000", "AB,9411800006"})
    void shouldRefuseInstitutionalSubmission_whenThereIsNoInstitutionalNumber(String insurer, String number)
            throws Exception {
        var action = edit("O");
        patient.setHcType("");
        lastForm.setInsurerCode("IN");
        claim.setOinInsurerCode(insurer);
        claim.setOinRegistrationNo(number);
        try (var histories = Mockito.mockConstruction(BillingHistoryDAO.class)) {
            assertThat(submitCurrent(action)).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
            assertThat(request.getAttribute(RefusalNotice.KEY_ATTRIBUTE))
                    .isEqualTo("billing.billingCorrection.alert.institutionalNumber");
            assertThat(histories.constructed()).isEmpty();
        }
        assertThat(claim.getBillingstatus()).isEqualTo("R");
        assertThat(claim.getOinInsurerCode()).isEqualTo(insurer);
        assertThat(claim.getOinRegistrationNo()).isEqualTo(number);
    }

    @Test
    void shouldRefuseSave_whenStoredInvoicePatientIsLocked() {
        var action = edit("O");
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(mockLoggedInInfo, 1)).thenReturn(false);
        assertThatThrownBy(() -> submitCurrent(action)).isInstanceOf(SecurityException.class);
        verifyNoInteractions(mockBillingHistoryDao);
    }
}
