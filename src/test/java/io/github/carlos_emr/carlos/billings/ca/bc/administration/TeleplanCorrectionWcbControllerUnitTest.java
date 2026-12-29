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
package io.github.carlos_emr.carlos.billings.ca.bc.administration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormFields;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.BillRecipientsDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.BillingHistoryDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.WcbDao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.Wcb;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.MSPReconcile;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingHistoryDAO;
import io.github.carlos_emr.carlos.providers.data.ProviderData;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockedConstruction;
import org.mockito.MockitoAnnotations;
import org.springframework.beans.BeanWrapper;
import org.springframework.beans.BeanWrapperImpl;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * The BC WCB claim correction route (#4439 D11): the simulation's claim links open the correction page
 * by GET, and the page's Submit and Settle Bill buttons post the save. Settle Bill settles the bill, and
 * every save comes back to the bill's correction page.
 *
 * @since 2026-10-18
 */
@DisplayName("TeleplanCorrectionWcbController (BC WCB claim correction)")
@Tag("unit")
@Tag("billing")
@Tag("security")
class TeleplanCorrectionWcbControllerUnitTest extends CarlosUnitTestBase {

    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private AutoCloseable mockitoCloseable;
    private MockedConstruction<BillingHistoryDAO> billingHistoryConstruction;
    private MockedConstruction<ProviderData> providerConstruction;

    @Mock private PlatformTransactionManager transactions;
    @Mock private TransactionStatus transaction;
    @Mock private SecurityInfoManager mockSecurityInfoManager;
    @Mock private BillingDao mockBillingDao;
    @Mock private WcbDao mockWcbDao;
    @Mock private DemographicManager mockDemographicManager;
    @Mock private BillingmasterDAO mockBillingmasterDao;
    @Mock private BillRecipientsDao mockBillRecipientsDao;
    @Mock private BillingHistoryDao mockBillingHistoryDao;
    @Mock private LoggedInInfo mockLoggedInInfo;

    private Billingmaster lockedClaim;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    /** The form of the controller that was made last. */
    private TeleplanCorrectionWcbForm lastForm;

    @BeforeEach
    void setUp() {
        mockitoCloseable = MockitoAnnotations.openMocks(this);
        request = new MockHttpServletRequest();
        request.setContextPath("/carlos");
        response = new MockHttpServletResponse();

        registerMock(PlatformTransactionManager.class, transactions);
        when(transactions.getTransaction(any())).thenReturn(transaction);
        registerMock(SecurityInfoManager.class, mockSecurityInfoManager);
        registerMock(BillingDao.class, mockBillingDao);
        registerMock(WcbDao.class, mockWcbDao);
        registerMock(DemographicManager.class, mockDemographicManager);
        // The save's MSPReconcile and BillingHistoryDAO look these up when they are built.
        registerMock(BillingmasterDAO.class, mockBillingmasterDao);
        lockedClaim = new Billingmaster();
        lockedClaim.setBillingNo(40);
        lockedClaim.setBillingmasterNo(41);
        lockedClaim.setDemographicNo(42);
        when(mockBillingmasterDao.lockWcbCorrectionFormId(41)).thenReturn(43);
        when(mockWcbDao.find(43)).thenReturn(new io.github.carlos_emr.carlos.billing.CA.BC.model.Wcb());
        var chart = new io.github.carlos_emr.carlos.commn.model.Demographic(42, "Fixture", "Worker");
        chart.setYearOfBirth("1990");
        chart.setMonthOfBirth("01");
        chart.setDateOfBirth("01");
        when(mockDemographicManager.getDemographic(mockLoggedInInfo, "42")).thenReturn(chart);
        lockedClaim.setBillingstatus("O");
        when(mockBillingmasterDao.lockForRemittance(41)).thenReturn(lockedClaim);
        registerMock(BillRecipientsDao.class, mockBillRecipientsDao);
        registerMock(BillingHistoryDao.class, mockBillingHistoryDao);
        billingHistoryConstruction = org.mockito.Mockito.mockConstruction(BillingHistoryDAO.class);
        providerConstruction = org.mockito.Mockito.mockConstruction(ProviderData.class);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(mockLoggedInInfo);
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin.billing"), eq("w"), isNull()))
                .thenReturn(true);
    }

    @AfterEach
    void tearDown() throws Exception {
        if (providerConstruction != null) providerConstruction.close();
        if (billingHistoryConstruction != null) billingHistoryConstruction.close();
        if (loggedInInfoMock != null) loggedInInfoMock.close();
        if (mockitoCloseable != null) mockitoCloseable.close();
    }

    private TeleplanCorrectionWcbController postedSave(String submit) {
        request.setMethod("POST");
        request.addParameter("id", "41");
        request.addParameter("billingNo", "40");
        request.addParameter("submit", submit);
        TeleplanCorrectionWcbController action = newController(TeleplanCorrectionWcbController.class);
        lastForm = new TeleplanCorrectionWcbForm();
        // The form binding hands the posted fields to the action's setters.
        lastForm.setId("41");
        lastForm.setBillingNo("40");
        lastForm.setProviderNo("101");
        lastForm.setW_duration("1");
        lastForm.setW_servicedate("2026-01-03");
        lastForm.setW_workdate("2026-01-03");
        lastForm.setW_estimatedate("2026-01-10");
        lastForm.setW_doi("2026-01-03");
        return action;
    }

    @Test
    @DisplayName("should open the correction page, without saving, from a simulation claim link")
    void shouldOpenCorrectionPage_forClaimLinkWithBillingNo() throws Exception {
        request.setMethod("GET");
        request.addParameter("billing_no", "41");

        assertThat(newController(TeleplanCorrectionWcbController.class).execute(request, response, new TeleplanCorrectionWcbForm())).isEqualTo(PageSupport.SUCCESS);
        verifyNoInteractions(mockBillingDao, mockWcbDao, mockBillingmasterDao, mockBillingHistoryDao, mockDemographicManager);
    }

    @ParameterizedTest(name = "billing_no=[{0}]")
    @ValueSource(strings = {"", " 41", "41x", "../41", "9999999999"})
    @DisplayName("should answer 400, not a broken page, for a blank or malformed bill number")
    void shouldRefuseToOpen_forBlankOrMalformedBillingNo(String value) throws Exception {
        request.setMethod("GET");
        request.addParameter("billing_no", value);

        assertThat(newController(TeleplanCorrectionWcbController.class).execute(request, response, new TeleplanCorrectionWcbForm())).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        verifyNoInteractions(mockBillingDao, mockWcbDao, mockBillingmasterDao, mockBillingHistoryDao, mockDemographicManager);
    }

    @Test
    @DisplayName("should answer 400 when no bill is named")
    void shouldRefuseToOpen_whenNoBillIsNamed() throws Exception {
        request.setMethod("GET");

        assertThat(newController(TeleplanCorrectionWcbController.class).execute(request, response, new TeleplanCorrectionWcbForm())).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        verifyNoInteractions(mockBillingDao, mockWcbDao, mockBillingmasterDao, mockBillingHistoryDao, mockDemographicManager);
    }

    @ParameterizedTest(name = "{0} with {1}")
    @CsvSource({"GET, id, 41", "HEAD, id, 41", "GET, billingNo, 40", "HEAD, billingNo, 40",
            "GET, submit, Submit", "GET, submit, Settle Bill"})
    @DisplayName("should refuse a GET or HEAD that carries a save parameter, before reading or writing a bill")
    void shouldRejectGetOrHead_whenSaveParameterPresent(String method, String parameter, String value) throws Exception {
        request.setMethod(method);
        request.addParameter("billing_no", "41");
        request.addParameter(parameter, value);

        assertThat(newController(TeleplanCorrectionWcbController.class).execute(request, response, new TeleplanCorrectionWcbForm())).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(mockBillingDao, mockWcbDao, mockBillingmasterDao, mockBillingHistoryDao, mockDemographicManager);
    }

    @ParameterizedTest(name = "{0} with {1}")
    @CsvSource({"POST, id, 41", "GET, billing_no, 41"})
    @DisplayName("should require billing administration write rights before opening or saving anything")
    void shouldThrowSecurityException_whenBillingAdminWritePrivilegeMissing(String method, String parameter, String value) {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin.billing"), eq("w"), isNull()))
                .thenReturn(false);
        request.setMethod(method);
        request.addParameter(parameter, value);

        assertThatThrownBy(() -> DeclaredRights.check(newController(TeleplanCorrectionWcbController.class), "execute", mockSecurityInfoManager, request))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_admin.billing)");
        verifyNoInteractions(mockBillingDao, mockWcbDao, mockBillingmasterDao, mockBillingHistoryDao, mockDemographicManager);
    }

    @ParameterizedTest(name = "id=[{0}] billingNo=[{1}]")
    @CsvSource({"41x, 40", "'', 40", "41, ../40", "41, ''", "9999999999, 40"})
    @DisplayName("should answer 400 to a save whose bill numbers are malformed, before reading or writing a bill")
    void shouldRejectSave_whenBillNumbersMalformed(String id, String billingNo) throws Exception {
        request.setMethod("POST");
        request.addParameter("id", id);
        request.addParameter("billingNo", billingNo);
        request.addParameter("submit", "Submit");

        assertThat(newController(TeleplanCorrectionWcbController.class).execute(request, response, new TeleplanCorrectionWcbForm())).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        verifyNoInteractions(mockBillingDao, mockWcbDao, mockBillingmasterDao, mockBillingHistoryDao, mockDemographicManager);
    }

    @Test
    @DisplayName("should settle the bill when Settle Bill is posted, then reopen its correction page")
    void shouldSettleBill_whenSettleBillButtonPosted() throws Exception {

        assertThat(postedSave(TeleplanCorrectionWcbController.SUBMIT_SETTLE).execute(request, response, lastForm)).isEqualTo(PageSupport.NONE);

        assertThat(lockedClaim.getBillingstatus()).isEqualTo("S");
        verify(mockBillingmasterDao, never()).update(any(Billingmaster.class));
        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/billing/CA/BC/billingTeleplanCorrectionWCB?billing_no=41");
    }


    @ParameterizedTest
    @ValueSource(strings = {"id", "billingNo"})
    void shouldRejectDuplicateIdentifiers_beforeAnySave(String parameter) throws Exception {
        TeleplanCorrectionWcbController action = postedSave("Submit");
        request.addParameter(parameter, "999");

        assertThat(action.execute(request, response, lastForm)).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        verifyNoInteractions(mockBillingDao, mockWcbDao, mockBillingmasterDao, mockBillingHistoryDao);
    }

    @Test
    void shouldUseCanonicalPostedIdentifiers_whenBoundValuesDiffer() throws Exception {
        TeleplanCorrectionWcbController action = postedSave("Submit");
        lastForm.setId("999");
        lastForm.setBillingNo("998");

        assertThat(action.execute(request, response, lastForm)).isEqualTo(PageSupport.NONE);
        verify(mockBillingDao).findForUpdate(40);
        verify(mockBillingmasterDao).updateWcbCorrectionUnits("", 40);
        assertThat(lastForm.getId()).isEqualTo("41");
        assertThat(lastForm.getBillingNo()).isEqualTo("40");
        assertThat(response.getRedirectedUrl()).endsWith("?billing_no=41");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "  ", "\t"})
    void shouldKeepRecordedDetails_whenTheChartContainsOnlyBlanks(String blank) throws Exception {
        var form = new io.github.carlos_emr.carlos.billing.CA.BC.model.Wcb();
        form.setfName("Alex");
        form.setlName("Test");
        form.setAddress("1 Example St");
        form.setCity("Vancouver");
        form.setPostal("V0V0V0");
        when(mockWcbDao.find(43)).thenReturn(form);
        var chart = mockDemographicManager.getDemographic(mockLoggedInInfo, "42");
        chart.setFirstName(blank);
        chart.setLastName(blank);
        chart.setAddress(blank);
        chart.setCity(blank);
        chart.setPostal(blank);

        postedSave("Settle Bill").execute(request, response, lastForm);

        verify(transactions).commit(transaction);
        assertThat(form.getfName()).isEqualTo("Alex");
        assertThat(form.getlName()).isEqualTo("Test");
        assertThat(form.getAddress()).isEqualTo("1 Example St");
        assertThat(form.getCity()).isEqualTo("Vancouver");
        assertThat(form.getPostal()).isEqualTo("V0V0V0");
    }

    @Test
    void shouldCorrectOnlyTheSelectedPrimaryFee_andPreserveTheBilledTotal() throws Exception {
        var action = postedSave("Submit");
        Wcb form = new Wcb();
        form.setFeeItem("19950");
        form.setExtraFeeItem("19937");
        when(mockWcbDao.find(43)).thenReturn(form);
        lockedClaim.setBillingCode("19950");
        lockedClaim.setBillAmount("12.34");
        lastForm.setW_feeitem("19951");
        lastForm.setW_icd9("724");
        lastForm.setStatus("O");

        action.execute(request, response, lastForm);

        verify(transactions).commit(transaction);
        assertThat(response.getStatus()).isEqualTo(302);
        assertThat(form.getIcd9()).isEqualTo("724");
        assertThat(lockedClaim.getDxCode1()).isEqualTo("724");
        assertThat(form.getFeeItem()).isEqualTo("19951");
        assertThat(lockedClaim.getBillingCode()).isEqualTo(form.getFeeItem());
        assertThat(form.getExtraFeeItem()).isEqualTo("19937");
        assertThat(form.getBillAmount()).isEqualTo("12.34");
        assertThat(lockedClaim.getBillAmount()).isEqualTo("12.34");
    }

    @ParameterizedTest
    @CsvSource({
            "19937, 19937, 19951,",
            "19950, 19937, 19937,",
            "19952, 19937, 19951,",
            "19950, 19950, 19951,",
            "19950, 19937, 19951, 19952"
    })
    void shouldRejectFeeEditsForAnotherOrAmbiguousLine_beforeSettlement(
            String selected, String extra, String replacement, String newExtra) throws Exception {
        var action = postedSave("Settle Bill");
        Wcb form = new Wcb();
        form.setFeeItem("19950");
        form.setExtraFeeItem(extra);
        when(mockWcbDao.find(43)).thenReturn(form);
        lockedClaim.setBillingCode(selected);
        lastForm.setW_feeitem(replacement);
        lastForm.setW_extrafeeitem(newExtra);

        action.execute(request, response, lastForm);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
        verify(transactions).rollback(transaction);
        assertThat(billingHistoryConstruction.constructed()).isEmpty();
        assertThat(lockedClaim.getBillingCode()).isEqualTo(selected);
        assertThat(form.getFeeItem()).isEqualTo("19950");
        assertThat(form.getExtraFeeItem()).isEqualTo(extra);
    }

    @Test
    void shouldKeepTheAdditionalClaim_whenBothPostedFeesAreUnchanged() throws Exception {
        var action = postedSave("Submit");
        Wcb form = new Wcb();
        form.setFeeItem("19950");
        form.setExtraFeeItem("19937");
        form.setBillAmount("12.34");
        when(mockWcbDao.find(43)).thenReturn(form);
        lockedClaim.setBillingCode("19937");
        lockedClaim.setBillAmount("7.25");
        lastForm.setW_feeitem("19950");
        lastForm.setW_extrafeeitem("19937");

        action.execute(request, response, lastForm);

        verify(transactions).commit(transaction);
        assertThat(lockedClaim.getBillingCode()).isEqualTo("19937");
        assertThat(lockedClaim.getBillAmount()).isEqualTo("7.25");
        assertThat(form.getBillAmount()).isEqualTo("12.34");
    }

    @Test
    void shouldRefuseToClearTheAdditionalFee_whenPostedBlank() throws Exception {
        var action = postedSave("Submit");
        request.setParameter("w_extrafeeitem", "");
        action.execute(request, response, lastForm);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        verifyNoInteractions(transactions, mockBillingmasterDao, mockWcbDao);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "199501", "1995X"})
    void shouldRejectInvalidPostedFee_beforeSaving(String fee) throws Exception {
        var action = postedSave("Submit");
        request.setParameter("w_feeitem", fee);
        lastForm.setW_feeitem(fee);
        action.execute(request, response, lastForm);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        verifyNoInteractions(transactions, mockBillingmasterDao, mockWcbDao);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "  ")
    void shouldKeepTheRecordedDateAndDiagnosis_whenLegacyFieldsAreOmitted(String diagnosis) throws Exception {
        var form = new Wcb();
        form.setFeeItem("19950");
        lockedClaim.setBillingCode("19950");
        form.setServiceDate(java.sql.Date.valueOf("2026-01-03"));
        form.setIcd9("780");
        when(mockWcbDao.find(43)).thenReturn(form);
        lockedClaim.setServiceDate("20260103");
        lockedClaim.setDxCode1("780");
        var action = postedSave("Settle Bill");
        lastForm.setW_servicedate("");
        lastForm.setW_icd9(diagnosis);
        action.execute(request, response, lastForm);

        verify(transactions).commit(transaction);
        assertThat(form.getServiceDate()).isEqualTo("2026-01-03");
        assertThat(form.getIcd9()).isEqualTo("780");
        assertThat(lockedClaim.getServiceDate()).isEqualTo("20260103");
        assertThat(lockedClaim.getDxCode1()).isEqualTo("780");
        assertThat(form.getFeeItem()).isEqualTo("19950");
    }

    @ParameterizedTest
    @CsvSource({"2026-02-30, 724", "2026-01-04, 123456"})
    void shouldRefuseInvalidClaimCorrections_beforeAnyWrite(String date, String code) throws Exception {
        var action = postedSave("Submit");
        lastForm.setW_servicedate(date);
        lastForm.setW_icd9(code);
        action.execute(request, response, lastForm);
        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(transactions, mockBillingmasterDao, mockWcbDao);
    }

    @Test
    void shouldSettleHeaderAndClaim_whenPreviouslyNotSubmitted() throws Exception {
        TeleplanCorrectionWcbController action = postedSave(TeleplanCorrectionWcbController.SUBMIT_SETTLE);
        lastForm.setStatus(MSPReconcile.NOTSUBMITTED);
        Billing header = new Billing();
        header.setBillingtype(MSPReconcile.BILLTYPE_WCB);
        when(mockBillingDao.findForUpdate(40)).thenReturn(header);

        assertThat(action.execute(request, response, lastForm)).isEqualTo(PageSupport.NONE);
        assertThat(lockedClaim.getBillingstatus()).isEqualTo("S");
        assertThat(header.getStatus()).isEqualTo("S");
        assertThat(header.getBillingtype()).isEqualTo("WCB");
        verify(transactions).commit(transaction);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_FOUND);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldRollBackBeforeWritingHistory_whenClaimIsMissingOrMoved(boolean missing) throws Exception {
        lockedClaim.setBillingNo(42);
        if (missing) when(mockBillingmasterDao.lockForRemittance(41)).thenReturn(null);
        assertThat(postedSave("Settle Bill").execute(request, response, lastForm)).isEqualTo(PageSupport.NONE);
        verify(transactions).rollback(transaction);
        verify(mockBillingDao, never()).merge(any(Billing.class));
        verifyNoInteractions(mockWcbDao);
        assertThat(billingHistoryConstruction.constructed()).isEmpty();
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
    }

    @ParameterizedTest
    @CsvSource({"1, -2.75", "0, 2.75"})
    void shouldCommitTheSignedAdjustment_whenReopeningTheClaim(String type, double expected) throws Exception {
        var action = postedSave("Submit");
        lastForm.setStatus(MSPReconcile.NOTSUBMITTED);
        lastForm.setAdjType(type);
        lastForm.setAdjAmount("2.75");
        var header = new Billing();
        header.setBillingtype(MSPReconcile.BILLTYPE_WCB);
        when(mockBillingDao.findForUpdate(40)).thenReturn(header);

        assertThat(action.execute(request, response, lastForm)).isEqualTo(PageSupport.NONE);
        assertThat(lockedClaim.getBillingstatus()).isEqualTo("W");
        assertThat(header.getStatus()).isEqualTo("W");
        assertThat(header.getBillingtype()).isEqualTo("WCB");
        assertThat(billingHistoryConstruction.constructed()).anySatisfy(history ->
                verify(history).createBillingHistoryArchive("41", expected, MSPReconcile.PAYTYPE_IA));
        verify(transactions).commit(transaction);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_FOUND);
    }

    /** Each text goes into one line of the claim. The longest prior problem has 160 letters, a line break counting as one. */
    @Test
    void shouldStoreOneBlank_forEachLineBreak() throws Exception {
        var action = postedSave("Submit");
        lastForm.setW_ftreatment("FAKE\r\nice");
        lastForm.setW_problem("P".repeat(80) + "\r\n" + "Q".repeat(79));
        lastForm.setW_diagnosis("FAKE strain\r\nleft knee");
        lastForm.setW_clinicinfo("FAKE one\r\n\r\ntwo");
        lastForm.setW_capreason("FAKE lifting\nbending");

        Wcb saved = saveInvoiceClaim(action, lastForm);

        assertThat(saved.getfTreatment()).isEqualTo("FAKE ice");
        assertThat(saved.getProblem()).isEqualTo("P".repeat(80) + " " + "Q".repeat(79));
        assertThat(saved.getDiagnosis()).isEqualTo("FAKE strain left knee");
        assertThat(saved.getClinicInfo()).isEqualTo("FAKE one  two");
        assertThat(saved.getCapReason()).isEqualTo("FAKE lifting bending");
    }

    @ParameterizedTest
    @CsvSource({"121, 0, 0, 0", "0, 161, 0, 0", "0, 0, 241, 0", "0, 0, 0, 26"})
    void shouldRefuseOversizedNotes_beforeSettling(int diagnosis, int problem, int reason, int treatment) throws Exception {
        var action = postedSave(TeleplanCorrectionWcbController.SUBMIT_SETTLE);
        lastForm.setW_diagnosis("D".repeat(diagnosis));
        lastForm.setW_problem("P".repeat(problem));
        lastForm.setW_capreason("R".repeat(reason));
        lastForm.setW_ftreatment("T".repeat(treatment));

        assertThat(action.execute(request, response, lastForm)).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        verifyNoInteractions(transactions, mockBillingDao, mockBillingmasterDao, mockWcbDao);
    }

    @Test
    void shouldStoreASpaceForEachLineBreak_whenANoteFillsItsLimit() throws Exception {
        var form = new Wcb();
        when(mockWcbDao.find(43)).thenReturn(form);
        var action = postedSave("Submit");
        // 160, 120 and 240 characters as they are sent. The CR LF of a browser would make one more.
        lastForm.setW_problem("P".repeat(80) + "\r\n" + "Q".repeat(79));
        lastForm.setW_diagnosis("D".repeat(60) + "\r\n" + "E".repeat(59));
        lastForm.setW_capreason("R".repeat(120) + "\r\n" + "S".repeat(119));
        lastForm.setW_ftreatment("FAKE\r\nclinic");
        lastForm.setW_clinicinfo("FAKE fracture seen.\r\nNo numbness.");

        assertThat(action.execute(request, response, lastForm)).isEqualTo(PageSupport.NONE);

        verify(transactions).commit(transaction);
        assertThat(form.getProblem()).isEqualTo("P".repeat(80) + " " + "Q".repeat(79));
        assertThat(form.getDiagnosis()).isEqualTo("D".repeat(60) + " " + "E".repeat(59));
        assertThat(form.getCapReason()).isEqualTo("R".repeat(120) + " " + "S".repeat(119));
        assertThat(form.getfTreatment()).isEqualTo("FAKE clinic");
        assertThat(form.getClinicInfo()).isEqualTo("FAKE fracture seen. No numbness.");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldRefuseAChangedOrAmbiguousForm_beforeSettlement(boolean ambiguous) throws Exception {
        var action = postedSave("Settle Bill");
        request.addParameter("correctionFormId", "44");
        if (ambiguous) when(mockBillingmasterDao.lockWcbCorrectionFormId(41)).thenReturn(null);

        assertThat(action.execute(request, response, lastForm)).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
        assertThat(lockedClaim.getBillingstatus()).isEqualTo("O");
        assertThat(billingHistoryConstruction.constructed()).isEmpty();
        verify(mockBillingDao, never()).merge(any(Billing.class));
        verifyNoInteractions(mockWcbDao);
        verify(transactions).rollback(transaction);
    }

    @Test
    void shouldRollBackSettlementAndHistory_whenSavingTheFormFails() throws Exception {
        var action = postedSave(TeleplanCorrectionWcbController.SUBMIT_SETTLE);
        lastForm.setW_diagnosis("D".repeat(120));
        lastForm.setW_problem("P".repeat(160));
        lastForm.setW_capreason(null);
        when(mockBillingDao.findForUpdate(40)).thenReturn(new Billing());
        org.mockito.Mockito.doThrow(new IllegalStateException("Cannot save form")).when(mockWcbDao).merge(any(Wcb.class));

        assertThat(action.execute(request, response, lastForm)).isEqualTo(PageSupport.NONE);
        assertThat(billingHistoryConstruction.constructed()).anySatisfy(history ->
                verify(history).createBillingHistoryArchive("41"));
        verify(mockBillingDao).merge(any(Billing.class));
        verify(transactions).rollback(transaction);
        verify(transactions, never()).commit(any());
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        assertThat(response.getRedirectedUrl()).isNull();
    }

    @Test
    void shouldReportSaveFailure_whenPersistenceThrows() throws Exception {
        TeleplanCorrectionWcbController action = postedSave("Submit");
        org.mockito.Mockito.doThrow(new IllegalStateException("Database unavailable"))
                .when(mockBillingmasterDao).updateWcbCorrectionUnits("", 40);

        assertThat(action.execute(request, response, lastForm)).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        assertThat(response.getRedirectedUrl()).isNull();
    }

    @Test
    void shouldPreserveHeaderStatus_whenSubmitCarriesNoStatus() throws Exception {
        Billing header = new Billing();
        header.setStatus("O");
        when(mockBillingDao.findForUpdate(40)).thenReturn(header);

        var action = postedSave("Submit");
        lastForm.setAdjAmount("");
        assertThat(action.execute(request, response, lastForm)).isEqualTo(PageSupport.NONE);
        assertThat(billingHistoryConstruction.constructed()).anySatisfy(history ->
                verify(history).createBillingHistoryArchive("41"));
        assertThat(header.getStatus()).isEqualTo("O");
        verify(mockBillingDao, never()).merge(any(Billing.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Submit", "Settle Bill"})
    void shouldKeepTheClinicalCodesAndSeparateEstimateDate_whenCorrectingAnInvoice(String submit) throws Exception {
        var action = postedSave(submit);
        if ("Submit".equals(submit)) {
            lastForm.setW_reportype("F");
        } else {
            lastForm.setW_reporttype("F");
            lastForm.setW_reportype("P");
        }
        assertThat(lastForm.getW_reportype()).isEqualTo("F");
        lastForm.setW_icd9("780");
        lastForm.setW_bp("011");
        lastForm.setW_noi("022");
        lastForm.setW_estimate("2");
        lastForm.setW_estimatedate("2026-05-15");

        Wcb saved = saveInvoiceClaim(action, lastForm);

        assertThat(saved.getReportType()).isEqualTo("F");
        assertThat(saved.getIcd9()).isEqualTo("780");
        assertThat(saved.getBp()).isEqualTo("011");
        assertThat(saved.getNoi()).isEqualTo("022");
        assertThat(saved.getEstimate()).isEqualTo("2");
        assertThat(saved.getEstimateDate()).isEqualTo("2026-05-15");
        assertThat(saved.getExtraFeeItem()).isEqualTo("12345");
    }

    @Test
    void shouldPreserveOmittedLegacyCodes_butAllowAnExplicitClear() throws Exception {
        var action = postedSave("Submit");
        lastForm.setW_bp("");
        lastForm.setW_estimatedate(null);

        Wcb saved = saveInvoiceClaim(action, lastForm);
        assertThat(saved.getReportType()).isEqualTo("P");
        assertThat(saved.getEstimateDate()).isEqualTo("2026-05-17");

        assertThat(saved.getIcd9()).isEqualTo("401");
        assertThat(saved.getBp()).isEmpty();
        assertThat(saved.getNoi()).isEqualTo("012");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = " ")
    void shouldKeepAnswersOpen_whenTheFormWasNeverAnswered(String none) throws Exception {
        var action = postedSave("Submit");
        lastForm.setW_rphysician(none);
        lastForm.setW_duration(none);
        lastForm.setW_side(none);
        lastForm.setW_work(none);
        lastForm.setW_capability(none);
        lastForm.setW_estimate(none);
        lastForm.setW_rehab(none);
        lastForm.setW_rehabtype(none);
        lastForm.setW_tofollow(none);
        lastForm.setW_wcbadvisor(none);
        lastForm.setServiceLocation(none);

        Wcb saved = saveInvoiceClaim(action, lastForm);

        // Null is the column's "not answered". The checks of a new bill read null and blank as different things.
        assertThat(saved).extracting("rPhysician", "side", "work", "capability", "estimate", "rehab",
                "rehabType", "wcbAdbvisor", "toFollow", "serviceLocation").containsOnlyNulls();
        assertThat(storedDuration(saved)).isNull();
    }

    @ParameterizedTest
    @CsvSource(value = {"N,C,NULL", "'',O,NULL", "NULL,C,NULL", "Y,C,C", "Y,O,O"}, nullValues = "NULL")
    void shouldStoreARehabType_onlyWhenRehabIsYes(String rehab, String type, String stored) throws Exception {
        var action = postedSave("Submit");
        lastForm.setW_rehab(rehab);
        lastForm.setW_rehabtype(type);

        assertThat(saveInvoiceClaim(action, lastForm).getRehabType()).isEqualTo(stored);
    }

    @ParameterizedTest
    @CsvSource({"Y,'',N,'',duration", "Y,' ',N,'',duration", "N,1,Y,'',rehabilitation type"})
    void shouldAskForTheDependentAnswer_beforeAnyWrite(String physician, String duration, String rehab, String type,
            String missing) throws Exception {
        var action = postedSave("Submit");
        lastForm.setW_rphysician(physician);
        lastForm.setW_duration(duration);
        lastForm.setW_rehab(rehab);
        lastForm.setW_rehabtype(type);

        assertThat(action.execute(request, response, lastForm)).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        assertThat(response.getErrorMessage()).contains(missing);
        verifyNoInteractions(mockBillingDao, mockWcbDao, mockBillingmasterDao, mockBillingHistoryDao, mockDemographicManager);
    }

    @Test
    void shouldSettleWithoutTheDependentAnswers_becauseASettledClaimIsNotSentAgain() throws Exception {
        var action = postedSave("Settle Bill");
        lastForm.setW_rphysician("Y");
        lastForm.setW_duration("");
        lastForm.setW_rehab("Y");
        lastForm.setW_rehabtype("");

        Wcb saved = saveInvoiceClaim(action, lastForm);

        assertThat(lockedClaim.getBillingstatus()).isEqualTo("S");
        assertThat(saved.getRehabType()).isNull();
        assertThat(storedDuration(saved)).isNull();
    }

    /** The column's value: getDuration() shows a missing one as 0. */
    private static Object storedDuration(Wcb claim) {
        return ReflectionTestUtils.getField(claim, "duration");
    }

    private Wcb saveInvoiceClaim(TeleplanCorrectionWcbController action, TeleplanCorrectionWcbForm form) throws Exception {
        request.addParameter("correctionFormId", "43");
        lockedClaim.setBillingCode("19950");
        var claim = new Wcb();
        claim.setId(43);
        claim.setBillingNo(40);
        claim.setStatus("O");
        claim.setFeeItem("19950");
        claim.setReportType("P");
        claim.setEstimateDate(java.sql.Date.valueOf("2026-05-17"));
        claim.setIcd9("401");
        claim.setBp("020");
        claim.setNoi("012");
        claim.setExtraFeeItem("12345");
        when(mockWcbDao.find(43)).thenReturn(claim);

        assertThat(action.execute(request, response, form)).isEqualTo(PageSupport.NONE);
        assertThat(response.getRedirectedUrl()).endsWith("?billing_no=41");
        verify(mockWcbDao).find(43);
        verify(mockWcbDao).merge(claim);
        verifyNoMoreInteractions(mockWcbDao);
        return claim;
    }

    @Test
    @DisplayName("should post one id field and the Settle Bill value the action reads, from the correction page")
    void shouldPostOneIdAndTheSettleValue_fromCorrectionPage() throws IOException {
        String page = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/billing/CA/BC/billingTeleplanCorrectionWCB.jsp"),
                StandardCharsets.UTF_8);

        assertThat(page).contains("<form name=\"TeleplanCorrectionFormWCB\"");
        for (String field : List.of("hin", "w_area", "city", "postal", "w_icd9", "w_bp", "w_noi", "w_reporttype")) {
            assertThat(page).contains("type=\"text\" name=\"" + field + "\"");
        }
        // A repeated field is joined ("41, 41"), so a second id made every save fail to read its bill.
        assertThat(Pattern.compile("name=\"id\"").matcher(page).results().count()).isEqualTo(1);
        assertThat(page).contains("name=\"submit\" value=\"" + TeleplanCorrectionWcbController.SUBMIT_SETTLE + "\"");
    }

    @Test
    @DisplayName("should take every detail the correction page posts, because a save writes them all")
    void shouldTakeEveryDetail_fromCorrectionPage() throws IOException {
        String page = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/billing/CA/BC/billingTeleplanCorrectionWCB.jsp"),
                StandardCharsets.UTF_8);
        String form = page.substring(page.indexOf("<form name=\"TeleplanCorrectionFormWCB\""));
        Set<String> posted = Pattern.compile("(?s)<(?:input|select|textarea)\\b[^>]*?\\bname=\"(\\w+)\"")
                .matcher(form.substring(0, form.indexOf("</form>"))).results()
                .map(control -> control.group(1)).collect(Collectors.toCollection(TreeSet::new));
        assertThat(posted).contains("hin", "w_diagnosis", "w_side").hasSizeGreaterThan(50);
        posted.addAll(List.of("w_feeitem", "w_extrafeeitem")); // The page chooses one of the two names.
        posted.forEach(name -> request.setParameter(name, "FAKE " + name));
        // The action reads these two from the request itself. Close and Print, both named Button, are never sent.
        posted.removeAll(List.of("submit", "correctionFormId", "Button"));

        TeleplanCorrectionWcbForm actionForm = new TeleplanCorrectionWcbForm();
        assertThat(FormFields.fill(actionForm, request, Locale.CANADA)).isEmpty();

        BeanWrapper filled = new BeanWrapperImpl(actionForm);
        assertThat(posted).allSatisfy(name -> assertThat(filled.getPropertyValue(name)).isEqualTo("FAKE " + name));
    }

    @Test
    @DisplayName("should keep the bill's status when Submit is posted without one, then reopen its correction page")
    void shouldKeepStatus_whenSubmitPostedWithoutStatus() throws Exception {
        assertThat(postedSave("Submit").execute(request, response, lastForm)).isEqualTo(PageSupport.NONE);

        verify(mockBillingmasterDao, never()).update(any(Billingmaster.class));
        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/billing/CA/BC/billingTeleplanCorrectionWCB?billing_no=41");
    }
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldPreserveFormDetailsAndUseOnlyTheTeleplanPhoneDigits_whenCorrectingAClaim(boolean fits) throws Exception {
        var action = postedSave("Submit");
        request.addParameter("correctionFormId", "43");
        lastForm.setDemographicNumber("99"); // Use the chart on the locked claim.
        lastForm.setProviderNo("101");
        lastForm.setW_duration("1");
        lastForm.setW_servicedate("2026-01-03");
        lastForm.setW_workdate("2026-01-03");
        lastForm.setW_reporttype("F");
        lastForm.setW_mname("Q");
        if (fits) {
            request.addParameter("w_extrafeeitem", "19951");
            lastForm.setW_extrafeeitem("19951");
        }
        lastForm.setW_estimate("2");
        lastForm.setW_estimatedate("2026-01-10");
        lastForm.setW_doi("2026-01-03");
        var patient = new io.github.carlos_emr.carlos.commn.model.Demographic(42, "Fixture", "Worker");
        patient.setYearOfBirth("1990");
        patient.setMonthOfBirth("01");
        patient.setDateOfBirth("01");
        patient.setHin("9012372173");
        patient.setVer(fits ? "AB" : null);
        patient.setPhone2("416-555-0100 ext. 22");
        patient.setFirstName(fits ? "Worker" : "A".repeat(13));
        patient.setLastName(fits ? "Fixture" : "B".repeat(19));
        patient.setCity(fits ? "Victoria" : null);
        patient.setAddress(fits ? "1 FAKE Way" : "C".repeat(26));
        patient.setPostal(fits ? "V0V 0V0" : "V0V 0V0X");
        when(mockDemographicManager.getDemographic(mockLoggedInInfo, "42")).thenReturn(patient);
        var claim = new Wcb();
        lockedClaim.setBillingCode("19950");
        claim.setFeeItem("19937");
        claim.setExtraFeeItem("19950");
        claim.setfName("Recorded");
        claim.setlName("Name");
        claim.setCity("Vancouver");
        claim.setAddress("2 FAKE Way");
        claim.setPostal("V1V1V1");
        when(mockWcbDao.find(43)).thenReturn(claim);

        action.execute(request, response, lastForm);

        assertThat(response.getRedirectedUrl()).endsWith("billing_no=41");
        assertThat(claim.getReportType()).isEqualTo("F");
        assertThat(claim.getmName()).isEqualTo("Q");
        assertThat(claim.getExtraFeeItem()).isEqualTo(fits ? "19951" : "19950");
        assertThat(lockedClaim.getBillingCode()).isEqualTo(claim.getExtraFeeItem());
        assertThat(claim.getFeeItem()).isEqualTo("19937");
        assertThat(claim.getPhn()).isEqualTo(fits ? "9012372173AB" : "9012372173");
        assertThat(claim.getEstimate()).isEqualTo("2");
        assertThat(claim.getEstimateDate()).isEqualTo("2026-01-10");
        assertThat(claim.getfName()).isEqualTo(fits ? "Worker" : "Recorded");
        assertThat(claim.getlName()).isEqualTo(fits ? "Fixture" : "Name");
        assertThat(claim.getCity()).isEqualTo(fits ? "Victoria" : "Vancouver");
        assertThat(claim.getAddress()).isEqualTo(fits ? "1 FAKE Way" : "2 FAKE Way");
        assertThat(claim.getPostal()).isEqualTo(fits ? "V0V0V0" : "V1V1V1");
        assertThat(claim.getArea()).isEqualTo("416");
        assertThat(claim.getPhone()).isEqualTo("5550100");
        verify(mockWcbDao).merge(claim);
    }

    @Test
    @DisplayName("should sync service location and billing physician to claim and invoice header")
    void shouldSyncServiceLocationAndBillingPhysician_toClaimAndInvoiceHeader() throws Exception {
        providerConstruction.close();
        providerConstruction = org.mockito.Mockito.mockConstruction(ProviderData.class, (mock, context) -> {
            when(mock.getBilling_no()).thenReturn("G4321");
            when(mock.getOhip_no()).thenReturn("54321");
        });

        Billing header = new Billing();
        header.setProviderNo("101");
        header.setProviderOhipNo("11111");
        header.setStatus("W");
        when(mockBillingDao.findForUpdate(40)).thenReturn(header);

        lockedClaim.setServiceLocation("A");
        lockedClaim.setPayeeNo("G1111");
        lockedClaim.setPractitionerNo("11111");

        var action = postedSave("Submit");
        lastForm.setServiceLocation(" E ");
        lastForm.setProviderNo("202");

        assertThat(action.execute(request, response, lastForm)).isEqualTo(PageSupport.NONE);

        assertThat(lockedClaim.getServiceLocation()).isEqualTo("E");
        assertThat(lockedClaim.getPayeeNo()).isEqualTo("G4321");
        assertThat(lockedClaim.getPractitionerNo()).isEqualTo("54321");
        assertThat(header.getProviderNo()).isEqualTo("202");
        assertThat(header.getProviderOhipNo()).isEqualTo("54321");
        verify(mockBillingDao).merge(header);
        verify(transactions).commit(transaction);
    }

    @Test
    @DisplayName("should replace stale payeeNo with practitionerNo when reassigned provider has blank billing_no")
    void shouldFallbackToPractitionerNo_whenReassigningToSoloProviderWithBlankBillingNo() throws Exception {
        providerConstruction.close();
        providerConstruction = org.mockito.Mockito.mockConstruction(ProviderData.class, (mock, context) -> {
            when(mock.getBilling_no()).thenReturn("");
            when(mock.getOhip_no()).thenReturn("54321");
        });

        Billing header = new Billing();
        header.setProviderNo("101");
        header.setProviderOhipNo("11111");
        header.setStatus("W");
        when(mockBillingDao.findForUpdate(40)).thenReturn(header);

        lockedClaim.setPayeeNo("G1111");
        lockedClaim.setPractitionerNo("11111");

        var action = postedSave("Submit");
        lastForm.setProviderNo("202");

        assertThat(action.execute(request, response, lastForm)).isEqualTo(PageSupport.NONE);

        assertThat(lockedClaim.getPayeeNo()).isEqualTo("54321");
        assertThat(lockedClaim.getPractitionerNo()).isEqualTo("54321");
        assertThat(header.getProviderNo()).isEqualTo("202");
        assertThat(header.getProviderOhipNo()).isEqualTo("54321");
    }

    @ParameterizedTest
    @ValueSource(strings = {"O", ""})
    @DisplayName("should sync settled status to invoice header when adjustment settles the claim")
    void shouldSyncSettledStatusToInvoiceHeader_whenAdjustmentSettlesClaim(String submittedStatus) throws Exception {
        Billing header = new Billing();
        header.setStatus("W");
        when(mockBillingDao.findForUpdate(40)).thenReturn(header);

        var action = postedSave("Submit");
        lastForm.setStatus(submittedStatus);
        lastForm.setAdjAmount("25.00");
        lastForm.setAdjType("0");

        try (var reconcile = org.mockito.Mockito.mockConstruction(MSPReconcile.class, (mock, context) ->
                org.mockito.Mockito.doAnswer(invocation -> {
                    java.util.function.Consumer<String> setter = invocation.getArgument(1);
                    setter.accept(MSPReconcile.SETTLED);
                    return null;
                }).when(mock).settleIfBalanced(eq("41"), any()))) {
            assertThat(action.execute(request, response, lastForm)).isEqualTo(PageSupport.NONE);
        }

        assertThat(lockedClaim.getBillingstatus()).isEqualTo("S");
        assertThat(header.getStatus()).isEqualTo("S");
        verify(mockBillingDao).merge(header);
        verify(transactions).commit(transaction);
    }

    @Test
    @DisplayName("should leave invoice header and WCB provider untouched when service location and provider are null")
    void shouldLeaveHeaderAndWcbProviderUntouched_whenServiceLocationAndProviderAreNull() throws Exception {
        providerConstruction.close();
        providerConstruction = org.mockito.Mockito.mockConstruction(ProviderData.class, (mock, context) -> {
            when(mock.getBilling_no()).thenReturn("G4321");
            when(mock.getOhip_no()).thenReturn("54321");
        });

        Billing header = new Billing();
        header.setProviderNo("101");
        header.setProviderOhipNo("54321");
        header.setStatus("W");
        when(mockBillingDao.findForUpdate(40)).thenReturn(header);

        Wcb form = new Wcb();
        form.setProviderNo("101");
        when(mockWcbDao.find(43)).thenReturn(form);

        var action = postedSave("Submit");
        lastForm.setServiceLocation(null);
        lastForm.setProviderNo(null);

        assertThat(action.execute(request, response, lastForm)).isEqualTo(PageSupport.NONE);

        assertThat(form.getProviderNo()).isEqualTo("101");
        assertThat(header.getProviderNo()).isEqualTo("101");
        verify(mockBillingDao, never()).merge(any(Billing.class));
        verify(transactions).commit(transaction);
    }

    @Test
    @DisplayName("should skip invoice header merge when provider already matches and settled status is blank")
    void shouldSkipHeaderMerge_whenProviderUnchangedAndSettledStatusBlank() throws Exception {
        providerConstruction.close();
        providerConstruction = org.mockito.Mockito.mockConstruction(ProviderData.class, (mock, context) -> {
            when(mock.getBilling_no()).thenReturn("G4321");
            when(mock.getOhip_no()).thenReturn("54321");
        });

        Billing header = new Billing();
        header.setProviderNo("101");
        header.setProviderOhipNo("54321");
        header.setStatus("W");
        when(mockBillingDao.findForUpdate(40)).thenReturn(header);

        var action = postedSave("Submit");
        lastForm.setProviderNo("101");
        lastForm.setAdjAmount("10.00");
        lastForm.setAdjType("0");

        try (var reconcile = org.mockito.Mockito.mockConstruction(MSPReconcile.class, (mock, context) ->
                org.mockito.Mockito.doAnswer(invocation -> {
                    java.util.function.Consumer<String> setter = invocation.getArgument(1);
                    setter.accept("");
                    return null;
                }).when(mock).settleIfBalanced(eq("41"), any()))) {
            assertThat(action.execute(request, response, lastForm)).isEqualTo(PageSupport.NONE);
        }

        assertThat(header.getStatus()).isEqualTo("W");
        verify(mockBillingDao, never()).merge(any(Billing.class));
        verify(transactions).commit(transaction);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"abc", "NaN", "Infinity", "-Infinity", "1.0E8"})
    @DisplayName("should return 400 when adjustment amount is invalid, non-finite, or too wide")
    void shouldReturnBadRequest_whenAdjustmentAmountIsInvalid(String badAmount) throws Exception {
        var action = postedSave("Submit");
        lastForm.setAdjAmount(badAmount);
        lastForm.setAdjType("1");

        assertThat(action.execute(request, response, lastForm)).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        verify(transactions, never()).getTransaction(any());
    }

    @Test
    @DisplayName("should return 400 when duration is not a valid integer")
    void shouldReturnBadRequest_whenDurationIsNotAnInteger() throws Exception {
        var action = postedSave("Submit");
        lastForm.setW_rphysician("Y");
        lastForm.setW_duration("not-a-number");

        assertThat(action.execute(request, response, lastForm)).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        verify(transactions, never()).getTransaction(any());
    }

    @Test
    @DisplayName("should clear duration when regular physician is not Y")
    void shouldClearDuration_whenRegularPhysicianIsNotYes() throws Exception {
        Wcb form = new Wcb();
        form.setDuration(5);
        when(mockWcbDao.find(43)).thenReturn(form);

        var action = postedSave("Submit");
        lastForm.setW_rphysician("N");
        lastForm.setW_duration("9");

        assertThat(action.execute(request, response, lastForm)).isEqualTo(PageSupport.NONE);
        assertThat(form.getDuration()).isZero();
        assertThat(org.springframework.test.util.ReflectionTestUtils.getField(form, "duration")).isNull();
        verify(mockWcbDao).merge(form);
    }

}
