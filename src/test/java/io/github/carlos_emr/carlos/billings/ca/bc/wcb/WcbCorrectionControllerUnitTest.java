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
package io.github.carlos_emr.carlos.billings.ca.bc.wcb;

import java.util.List;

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
import org.mockito.MockedConstruction;
import org.mockito.MockitoAnnotations;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.BillRecipientsDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.BillingHistoryDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.BillingStatusTypesDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanC12Dao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.WcbDao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanC12;
import io.github.carlos_emr.carlos.billing.CA.BC.model.Wcb;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.MSPReconcile;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillTransactionsViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingHistoryDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.billings.ca.service.LegacyBillingCorrectionVersion;
import io.github.carlos_emr.carlos.commn.dao.BillingBCDao;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.providers.data.ProviderData;
import io.github.carlos_emr.carlos.test.support.ClinicSettings;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.RefusalNotice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/**
 * The correction of a claim to WorkSafeBC (#4439 D11): the links of the reports open the page, Submit and Settle Bill save it,
 * and every save comes back to the page of the claim.
 *
 * @since 2026-10-18
 */
@DisplayName("WCB correction")
@Tag("unit")
@Tag("billing")
@Tag("security")
class WcbCorrectionControllerUnitTest extends CarlosUnitTestBase {

    private static final String PAGE = "/billing/CA/BC/billingTeleplanCorrectionWCB";
    private static final String SAVE = PAGE + "Save";
    private static final String SETTLE = PAGE + "Settle";

    private final ClinicSettings settings = new ClinicSettings().set("billregion", "BC");
    private AutoCloseable mockitoCloseable;
    private MockedConstruction<BillingHistoryDAO> billingHistoryConstruction;
    private MockedConstruction<ProviderData> providerConstruction;
    private PageServletFixture pages;

    @Mock private PlatformTransactionManager transactions;
    @Mock private TransactionStatus transaction;
    @Mock private SecurityInfoManager rights;
    @Mock private BillingDao mockBillingDao;
    @Mock private WcbDao mockWcbDao;
    @Mock private DemographicManager mockDemographicManager;
    @Mock private BillingmasterDAO mockBillingmasterDao;
    @Mock private BillRecipientsDao mockBillRecipientsDao;
    @Mock private BillingHistoryDao mockBillingHistoryDao;
    @Mock private ProviderDao providers;
    @Mock private BillingBCDao places;
    @Mock private TeleplanC12Dao refusals;

    private Billingmaster lockedClaim;
    private Wcb lockedReport;
    private Demographic chart;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        mockitoCloseable = MockitoAnnotations.openMocks(this);
        when(transactions.getTransaction(any())).thenReturn(transaction);
        // MSPReconcile looks these up when it is built.
        registerMock(BillingDao.class, mockBillingDao);
        registerMock(BillingmasterDAO.class, mockBillingmasterDao);
        registerMock(BillRecipientsDao.class, mockBillRecipientsDao);
        registerMock(BillingHistoryDao.class, mockBillingHistoryDao);
        lockedClaim = new Billingmaster();
        lockedClaim.setBillingNo(40);
        lockedClaim.setBillingmasterNo(41);
        lockedClaim.setDemographicNo(42);
        lockedClaim.setBillingstatus("O");
        when(mockBillingmasterDao.lockForRemittance(41)).thenReturn(lockedClaim);
        when(mockBillingmasterDao.lockWcbCorrectionFormId(41)).thenReturn(43);
        lockedReport = new Wcb();
        when(mockWcbDao.findForUpdate(43)).thenReturn(lockedReport);
        chart = new Demographic(42, "Fixture", "Worker");
        chart.setYearOfBirth("1990");
        chart.setMonthOfBirth("01");
        chart.setDateOfBirth("01");
        when(mockDemographicManager.getDemographic(any(), eq("42"))).thenReturn(chart);
        billingHistoryConstruction = org.mockito.Mockito.mockConstruction(BillingHistoryDAO.class);
        providerConstruction = org.mockito.Mockito.mockConstruction(ProviderData.class);
        when(rights.hasPrivilege(any(), eq("_admin.billing"), eq("w"), isNull())).thenReturn(true);
        when(rights.hasPrivilege(any(), eq("_billing"), eq("w"), isNull())).thenReturn(true);
        BillingStatusTypesDao statusTypes = createAndRegisterMock(BillingStatusTypesDao.class);
        pages = PageServletFixture.with(rights, WcbCorrectionController.class, () -> new WcbCorrectionController(
                new WcbCorrectionLoader(mockBillingmasterDao, providers, places, refusals, statusTypes,
                        new BillTransactionsViewModelAssembler(rights, mockBillingHistoryDao, providers)),
                transactional(new WcbCorrectionService(mockBillingDao, mockWcbDao, mockDemographicManager, mockBillingmasterDao)),
                rights));
    }

    /** The service as Spring hands it out, so that a test sees the end of its transaction. */
    private WcbCorrectionService transactional(WcbCorrectionService service) {
        var proxy = new ProxyFactory(service);
        proxy.setProxyTargetClass(true);
        proxy.addAdvice(new TransactionInterceptor(transactions, new AnnotationTransactionAttributeSource()));
        return (WcbCorrectionService) proxy.getProxy();
    }

    @AfterEach
    void tearDown() throws Exception {
        if (providerConstruction != null) providerConstruction.close();
        if (billingHistoryConstruction != null) billingHistoryConstruction.close();
        if (pages != null) pages.close();
        settings.close();
        if (mockitoCloseable != null) mockitoCloseable.close();
    }

    private void open(String method, String claim) throws Exception {
        request = pages.signedIn(method, PAGE);
        field("billing_no", claim);
        send();
    }

    /** A request with what every correction has. */
    private void correction(String address) {
        request = pages.signedIn("POST", address);
        field("id", "41");
        field("billingNo", "40");
        field("providerNo", "101");
        field("w_duration", "1");
        field("w_servicedate", "2026-01-03");
        field("w_workdate", "2026-01-03");
        field("w_estimatedate", "2026-01-10");
        field("w_doi", "2026-01-03");
        field("correctionVersion", LegacyBillingCorrectionVersion.bcWcbCorrection(lockedClaim, 43, lockedReport));
    }

    private void field(String name, String value) {
        if (value == null) {
            request.removeParameter(name);
        } else {
            request.setParameter(name, value);
        }
    }

    private void send() throws Exception {
        response = pages.send(request);
    }

    /** The refusal says what to do, and nothing was read or written for it. */
    private void assertRefusedBeforeAnyWrite(String text) {
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(request.getAttribute(RefusalNotice.KEY_ATTRIBUTE))
                .isEqualTo("oscar.billing.CA.BC.billingBC.wcb.correction." + text);
        verifyNoInteractions(transactions, mockBillingDao, mockWcbDao, mockBillingmasterDao, mockBillingHistoryDao, mockDemographicManager);
    }

    /** One claim as select_user_bill_report_wcb returns it. */
    private static Object[] row() {
        Object[] row = new Object[62];
        row[0] = 7;
        row[1] = 41;
        row[14] = "40.00";
        row[17] = 40;
        row[56] = "O";
        row[57] = 1;
        row[58] = "101";
        row[61] = 43;
        return row;
    }

    @Test
    @DisplayName("should open the correction page, without saving, from a claim link of a report")
    void shouldOpenCorrectionPage_forClaimLinkWithBillingNo() throws Exception {
        when(mockBillingmasterDao.select_user_bill_report_wcb(41)).thenReturn(List.<Object[]>of(row()));
        Provider physician = new Provider("101", "FAKE-Alpha", "doctor", "F", "", "Ann");
        physician.setOhipNo("00101");
        when(providers.getActiveProviders()).thenReturn(List.of(physician, new Provider("102", "FAKE-Beta", "nurse", "F", "", "Bob")));
        when(places.findBillingVisits("BC")).thenReturn(List.<Object[]>of(new Object[] {"A", "FAKE office"}));
        TeleplanC12 refusal = new TeleplanC12();
        refusal.setDataSeq("0000009");
        refusal.setExp1("AA");
        refusal.setExp2("?!");
        when(refusals.select_c12_record("O", "41")).thenReturn(List.of(refusal));

        // The stored reports have the number with leading zeros.
        open("GET", "0000041");

        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/billing/CA/BC/billingTeleplanCorrectionWCB.jsp");
        var page = (WcbCorrectionViewModel) request.getAttribute("correction");
        assertThat(page.report()).isEqualTo(43);
        assertThat(page.claim().getId()).isEqualTo("41");
        assertThat(page.physicians()).containsExactly(new WcbCorrectionViewModel.Physician("101", "FAKE-Alpha", "Ann"));
        assertThat(page.physicianMissing()).isFalse();
        assertThat(page.placeMissing()).isTrue();
        assertThat(page.refusals()).singleElement().asString().startsWith("0000009 AA - ");
        verifyNoInteractions(transactions, mockBillingDao, mockWcbDao, mockBillingHistoryDao, mockDemographicManager);
    }

    @Test
    void shouldSayThatTheReportIsNotKnown_whenTheClaimHasNoneOrSeveral() throws Exception {
        open("GET", "41");

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(request.getAttribute(RefusalNotice.KEY_ATTRIBUTE)).isEqualTo("oscar.billing.CA.BC.billingBC.wcb.correction.noForm");
    }

    @ParameterizedTest(name = "billing_no=[{0}]")
    @NullAndEmptySource
    @ValueSource(strings = {"41x", "../41", "9999999999"})
    @DisplayName("should answer 400, not a broken page, without a bill number")
    void shouldRefuseToOpen_forBlankOrMalformedBillingNo(String value) throws Exception {
        open("GET", value);

        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(mockBillingDao, mockWcbDao, mockBillingmasterDao, mockBillingHistoryDao, mockDemographicManager);
    }

    @ParameterizedTest(name = "{0} {1}")
    @CsvSource({"GET, Save", "HEAD, Save", "GET, Settle", "HEAD, Settle"})
    @DisplayName("should refuse a save by GET or HEAD, before reading or writing a bill")
    void shouldRejectGetOrHead_forASave(String method, String operation) throws Exception {
        correction(PAGE + operation);
        request.setMethod(method);
        send();

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(mockBillingDao, mockWcbDao, mockBillingmasterDao, mockBillingHistoryDao, mockDemographicManager);
    }

    @ParameterizedTest(name = "{0} {1} without {2}")
    @CsvSource({"POST, Save, _admin.billing", "POST, Settle, _admin.billing", "GET, '', _admin.billing", "GET, '', _billing"})
    @DisplayName("should require the rights of the page before opening or saving anything")
    void shouldRefuse_whenARightIsMissing(String method, String operation, String right) throws Exception {
        when(rights.hasPrivilege(any(), eq(right), eq("w"), isNull())).thenReturn(false);
        if ("GET".equals(method)) {
            open(method, "41");
        } else {
            correction(PAGE + operation);
            send();
        }

        assertThat(response.getStatus()).isEqualTo(403);
        verifyNoInteractions(mockBillingDao, mockWcbDao, mockBillingmasterDao, mockBillingHistoryDao, mockDemographicManager);
    }

    @ParameterizedTest(name = "id=[{0}] billingNo=[{1}]")
    @CsvSource(nullValues = "none", value = {"41x, 40", "'', 40", "41, ../40", "41, ''", "9999999999, 40", "none, 40", "41, none"})
    @DisplayName("should answer 400 to a save whose bill numbers are malformed, before reading or writing a bill")
    void shouldRejectSave_whenBillNumbersMalformed(String id, String billingNo) throws Exception {
        correction(SAVE);
        field("id", id);
        field("billingNo", billingNo);
        send();

        assertRefusedBeforeAnyWrite("check");
    }

    @Test
    @DisplayName("should settle the bill when Settle Bill is posted, then reopen its correction page")
    void shouldSettleBill_whenSettleBillButtonPosted() throws Exception {

        correction(SETTLE);
        send();

        assertThat(lockedClaim.getBillingstatus()).isEqualTo("S");
        verify(mockBillingmasterDao, never()).update(any(Billingmaster.class));
        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/billing/CA/BC/billingTeleplanCorrectionWCB?billing_no=41");
    }

    @ParameterizedTest
    @ValueSource(strings = {"id", "billingNo"})
    void shouldRejectDuplicateIdentifiers_beforeAnySave(String parameter) throws Exception {
        correction(SAVE);
        request.addParameter(parameter, "999");
        send();

        assertRefusedBeforeAnyWrite("check");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "  ", "\t"})
    void shouldKeepRecordedDetails_whenTheChartContainsOnlyBlanks(String blank) throws Exception {
        var form = new Wcb();
        form.setfName("Alex");
        form.setlName("Test");
        form.setAddress("1 Example St");
        form.setCity("Vancouver");
        form.setPostal("V0V0V0");
        lockedReport = form;
        when(mockWcbDao.findForUpdate(43)).thenReturn(form);
        chart.setFirstName(blank);
        chart.setLastName(blank);
        chart.setAddress(blank);
        chart.setCity(blank);
        chart.setPostal(blank);

        correction(SETTLE);
        send();

        verify(transactions).commit(transaction);
        assertThat(form.getfName()).isEqualTo("Alex");
        assertThat(form.getlName()).isEqualTo("Test");
        assertThat(form.getAddress()).isEqualTo("1 Example St");
        assertThat(form.getCity()).isEqualTo("Vancouver");
        assertThat(form.getPostal()).isEqualTo("V0V0V0");
    }

    @Test
    void shouldCorrectOnlyTheSelectedPrimaryFee_andPreserveTheBilledTotal() throws Exception {
        correction(SAVE);
        Wcb form = new Wcb();
        form.setFeeItem("19950");
        form.setExtraFeeItem("19937");
        lockedReport = form;
        when(mockWcbDao.findForUpdate(43)).thenReturn(form);
        lockedClaim.setBillingCode("19950");
        lockedClaim.setBillAmount("12.34");
        field("correctionVersion", LegacyBillingCorrectionVersion.bcWcbCorrection(lockedClaim, 43, lockedReport));
        field("w_feeitem", "19951");
        field("w_icd9", "724");
        field("status", "O");

        send();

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
        correction(SETTLE);
        Wcb form = new Wcb();
        form.setFeeItem("19950");
        form.setExtraFeeItem(extra);
        lockedReport = form;
        when(mockWcbDao.findForUpdate(43)).thenReturn(form);
        lockedClaim.setBillingCode(selected);
        field("correctionVersion", LegacyBillingCorrectionVersion.bcWcbCorrection(lockedClaim, 43, lockedReport));
        field("w_feeitem", replacement);
        field("w_extrafeeitem", newExtra);

        send();

        assertThat(response.getStatus()).isEqualTo(409);
        verify(transactions).rollback(transaction);
        assertThat(billingHistoryConstruction.constructed()).isEmpty();
        assertThat(lockedClaim.getBillingCode()).isEqualTo(selected);
        assertThat(form.getFeeItem()).isEqualTo("19950");
        assertThat(form.getExtraFeeItem()).isEqualTo(extra);
    }

    @Test
    void shouldKeepTheAdditionalClaim_whenBothPostedFeesAreUnchanged() throws Exception {
        correction(SAVE);
        Wcb form = new Wcb();
        form.setFeeItem("19950");
        form.setExtraFeeItem("19937");
        form.setBillAmount("12.34");
        lockedReport = form;
        when(mockWcbDao.findForUpdate(43)).thenReturn(form);
        lockedClaim.setBillingCode("19937");
        lockedClaim.setBillAmount("7.25");
        field("correctionVersion", LegacyBillingCorrectionVersion.bcWcbCorrection(lockedClaim, 43, lockedReport));
        field("w_feeitem", "19950");
        field("w_extrafeeitem", "19937");

        send();

        verify(transactions).commit(transaction);
        assertThat(lockedClaim.getBillingCode()).isEqualTo("19937");
        assertThat(lockedClaim.getBillAmount()).isEqualTo("7.25");
        assertThat(form.getBillAmount()).isEqualTo("12.34");
    }

    @Test
    void shouldRefuseToClearTheAdditionalFee_whenPostedBlank() throws Exception {
        correction(SAVE);
        field("w_extrafeeitem", "");
        send();
        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(transactions, mockBillingmasterDao, mockWcbDao);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "199501", "1995X"})
    void shouldRejectInvalidPostedFee_beforeSaving(String fee) throws Exception {
        correction(SAVE);
        field("w_feeitem", fee);
        send();
        assertThat(response.getStatus()).isEqualTo(400);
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
        lockedReport = form;
        when(mockWcbDao.findForUpdate(43)).thenReturn(form);
        lockedClaim.setServiceDate("20260103");
        lockedClaim.setDxCode1("780");
        correction(SETTLE);
        field("w_servicedate", "");
        field("w_icd9", diagnosis);
        send();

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
        correction(SAVE);
        field("w_servicedate", date);
        field("w_icd9", code);
        send();
        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(transactions, mockBillingmasterDao, mockWcbDao);
    }

    @Test
    void shouldSettleHeaderAndClaim_whenPreviouslyNotSubmitted() throws Exception {
        correction(SETTLE);
        field("status", MSPReconcile.NOTSUBMITTED);
        Billing header = new Billing();
        header.setBillingtype(MSPReconcile.BILLTYPE_WCB);
        when(mockBillingDao.findForUpdate(40)).thenReturn(header);

        send();
        assertThat(lockedClaim.getBillingstatus()).isEqualTo("S");
        assertThat(header.getStatus()).isEqualTo("S");
        assertThat(header.getBillingtype()).isEqualTo("WCB");
        verify(transactions).commit(transaction);
        assertThat(response.getStatus()).isEqualTo(302);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldRollBackBeforeWritingHistory_whenClaimIsMissingOrMoved(boolean missing) throws Exception {
        lockedClaim.setBillingNo(42);
        if (missing) when(mockBillingmasterDao.lockForRemittance(41)).thenReturn(null);
        correction(SETTLE);
        send();
        verify(transactions).rollback(transaction);
        verify(mockBillingDao, never()).merge(any(Billing.class));
        verifyNoInteractions(mockWcbDao);
        assertThat(billingHistoryConstruction.constructed()).isEmpty();
        assertThat(response.getStatus()).isEqualTo(500);
    }

    @ParameterizedTest
    @CsvSource({"1, -2.75", "0, 2.75"})
    void shouldCommitTheSignedAdjustment_whenReopeningTheClaim(String type, double expected) throws Exception {
        correction(SAVE);
        field("status", MSPReconcile.NOTSUBMITTED);
        field("adjType", type);
        field("adjAmount", "2.75");
        var header = new Billing();
        header.setBillingtype(MSPReconcile.BILLTYPE_WCB);
        when(mockBillingDao.findForUpdate(40)).thenReturn(header);

        send();
        assertThat(lockedClaim.getBillingstatus()).isEqualTo("W");
        assertThat(header.getStatus()).isEqualTo("W");
        assertThat(header.getBillingtype()).isEqualTo("WCB");
        assertThat(billingHistoryConstruction.constructed()).anySatisfy(history ->
                verify(history).createBillingHistoryArchive("41", expected, MSPReconcile.PAYTYPE_IA));
        verify(transactions).commit(transaction);
        assertThat(response.getStatus()).isEqualTo(302);
    }

    /** Each text goes into one line of the claim. The longest prior problem has 160 letters, a line break counting as one. */
    @Test
    void shouldStoreOneBlank_forEachLineBreak() throws Exception {
        correction(SAVE);
        field("w_ftreatment", "FAKE\r\nice");
        field("w_problem", "P".repeat(80) + "\r\n" + "Q".repeat(79));
        field("w_diagnosis", "FAKE strain\r\nleft knee");
        field("w_clinicinfo", "FAKE one\r\n\r\ntwo");
        field("w_capreason", "FAKE lifting\nbending");

        Wcb saved = saveInvoiceClaim();

        assertThat(saved.getfTreatment()).isEqualTo("FAKE ice");
        assertThat(saved.getProblem()).isEqualTo("P".repeat(80) + " " + "Q".repeat(79));
        assertThat(saved.getDiagnosis()).isEqualTo("FAKE strain left knee");
        assertThat(saved.getClinicInfo()).isEqualTo("FAKE one  two");
        assertThat(saved.getCapReason()).isEqualTo("FAKE lifting bending");
    }

    @ParameterizedTest
    @CsvSource({"121, 0, 0, 0", "0, 161, 0, 0", "0, 0, 241, 0", "0, 0, 0, 26"})
    void shouldRefuseOversizedNotes_beforeSettling(int diagnosis, int problem, int reason, int treatment) throws Exception {
        correction(SETTLE);
        field("w_diagnosis", "D".repeat(diagnosis));
        field("w_problem", "P".repeat(problem));
        field("w_capreason", "R".repeat(reason));
        field("w_ftreatment", "T".repeat(treatment));

        send();
        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(transactions, mockBillingDao, mockBillingmasterDao, mockWcbDao);
    }

    /** The database would cut the text off, or refuse the whole save after the history was written. */
    @ParameterizedTest
    @CsvSource({"w_mname, 2", "w_reporttype, 2", "w_empname, 26", "w_emparea, 4", "w_empphone, 8", "w_wcbno, 26",
            "w_opaddress, 26", "w_opcity, 26", "w_bp, 6", "w_noi, 6", "billingUnit, 4", "serviceLocation, 2"})
    void shouldRefuseATextLongerThanItsColumn_beforeAnyWrite(String field, int length) throws Exception {
        correction(SETTLE);
        field(field, "9".repeat(length));

        send();

        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(transactions, mockBillingDao, mockBillingmasterDao, mockWcbDao);
    }

    @Test
    void shouldStoreASpaceForEachLineBreak_whenANoteFillsItsLimit() throws Exception {
        var form = new Wcb();
        lockedReport = form;
        when(mockWcbDao.findForUpdate(43)).thenReturn(form);
        correction(SAVE);
        // 160, 120 and 240 characters as they are sent. The CR LF of a browser would make one more.
        field("w_problem", "P".repeat(80) + "\r\n" + "Q".repeat(79));
        field("w_diagnosis", "D".repeat(60) + "\r\n" + "E".repeat(59));
        field("w_capreason", "R".repeat(120) + "\r\n" + "S".repeat(119));
        field("w_ftreatment", "FAKE\r\nclinic");
        field("w_clinicinfo", "FAKE fracture seen.\r\nNo numbness.");

        send();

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
        correction(SETTLE);
        field("correctionFormId", "44");
        if (ambiguous) when(mockBillingmasterDao.lockWcbCorrectionFormId(41)).thenReturn(null);

        send();
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(lockedClaim.getBillingstatus()).isEqualTo("O");
        assertThat(billingHistoryConstruction.constructed()).isEmpty();
        verify(mockBillingDao, never()).merge(any(Billing.class));
        verifyNoInteractions(mockWcbDao);
        verify(transactions).rollback(transaction);
    }

    @Test
    void shouldRollBackSettlementAndHistory_whenSavingTheFormFails() throws Exception {
        correction(SETTLE);
        field("w_diagnosis", "D".repeat(120));
        field("w_problem", "P".repeat(160));
        field("w_capreason", null);
        when(mockBillingDao.findForUpdate(40)).thenReturn(new Billing());
        org.mockito.Mockito.doThrow(new IllegalStateException("Cannot save form")).when(mockWcbDao).merge(any(Wcb.class));

        send();
        assertThat(billingHistoryConstruction.constructed()).anySatisfy(history ->
                verify(history).createBillingHistoryArchive("41"));
        verify(mockBillingDao).merge(any(Billing.class));
        verify(transactions).rollback(transaction);
        verify(transactions, never()).commit(any());
        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(response.getRedirectedUrl()).isNull();
    }

    @Test
    void shouldReportSaveFailure_whenPersistenceThrows() throws Exception {
        correction(SAVE);
        org.mockito.Mockito.doThrow(new IllegalStateException("Database unavailable"))
                .when(mockBillingmasterDao).updateWcbCorrectionUnits("", 40);

        send();
        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(response.getRedirectedUrl()).isNull();
    }

    @Test
    void shouldPreserveHeaderStatus_whenSubmitCarriesNoStatus() throws Exception {
        Billing header = new Billing();
        header.setStatus("O");
        when(mockBillingDao.findForUpdate(40)).thenReturn(header);

        correction(SAVE);
        field("adjAmount", "");
        send();
        assertThat(billingHistoryConstruction.constructed()).anySatisfy(history ->
                verify(history).createBillingHistoryArchive("41"));
        assertThat(header.getStatus()).isEqualTo("O");
        verify(mockBillingDao, never()).merge(any(Billing.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Submit", "Settle Bill"})
    void shouldKeepTheClinicalCodesAndSeparateEstimateDate_whenCorrectingAnInvoice(String submit) throws Exception {
        correction("Submit".equals(submit) ? SAVE : SETTLE);
        field("w_reporttype", "F");
        field("w_icd9", "780");
        field("w_bp", "011");
        field("w_noi", "022");
        field("w_estimate", "2");
        field("w_estimatedate", "2026-05-15");

        Wcb saved = saveInvoiceClaim();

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
        correction(SAVE);
        field("w_bp", "");
        field("w_estimatedate", null);

        Wcb saved = saveInvoiceClaim();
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
        correction(SAVE);
        field("w_rphysician", none);
        field("w_duration", none);
        field("w_side", none);
        field("w_work", none);
        field("w_capability", none);
        field("w_estimate", none);
        field("w_rehab", none);
        field("w_rehabtype", none);
        field("w_tofollow", none);
        field("w_wcbadvisor", none);
        field("serviceLocation", none);

        Wcb saved = saveInvoiceClaim();

        // Null is the column's "not answered". The checks of a new bill read null and blank as different things.
        assertThat(saved).extracting("rPhysician", "side", "work", "capability", "estimate", "rehab",
                "rehabType", "wcbAdbvisor", "toFollow", "serviceLocation").containsOnlyNulls();
        assertThat(storedDuration(saved)).isNull();
    }

    @ParameterizedTest
    @CsvSource(value = {"N,C,NULL", "'',O,NULL", "NULL,C,NULL", "Y,C,C", "Y,O,O"}, nullValues = "NULL")
    void shouldStoreARehabType_onlyWhenRehabIsYes(String rehab, String type, String stored) throws Exception {
        correction(SAVE);
        field("w_rehab", rehab);
        field("w_rehabtype", type);

        assertThat(saveInvoiceClaim().getRehabType()).isEqualTo(stored);
    }

    @ParameterizedTest
    @CsvSource({"Y,'',N,'',duration", "Y,' ',N,'',duration", "N,1,Y,'',rehabType"})
    void shouldAskForTheDependentAnswer_beforeAnyWrite(String physician, String duration, String rehab, String type,
            String missing) throws Exception {
        correction(SAVE);
        field("w_rphysician", physician);
        field("w_duration", duration);
        field("w_rehab", rehab);
        field("w_rehabtype", type);

        send();

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(request.getAttribute(RefusalNotice.KEY_ATTRIBUTE)).isEqualTo("oscar.billing.CA.BC.billingBC.wcb.correction." + missing);
        verifyNoInteractions(mockBillingDao, mockWcbDao, mockBillingmasterDao, mockBillingHistoryDao, mockDemographicManager);
    }

    @Test
    void shouldSettleWithoutTheDependentAnswers_becauseASettledClaimIsNotSentAgain() throws Exception {
        correction(SETTLE);
        field("w_rphysician", "Y");
        field("w_duration", "");
        field("w_rehab", "Y");
        field("w_rehabtype", "");

        Wcb saved = saveInvoiceClaim();

        assertThat(lockedClaim.getBillingstatus()).isEqualTo("S");
        assertThat(saved.getRehabType()).isNull();
        assertThat(storedDuration(saved)).isNull();
    }

    /** The column's value: getDuration() shows a missing one as 0. */
    private static Object storedDuration(Wcb claim) {
        return ReflectionTestUtils.getField(claim, "duration");
    }

    private Wcb saveInvoiceClaim() throws Exception {
        field("correctionFormId", "43");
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
        lockedReport = claim;
        when(mockWcbDao.findForUpdate(43)).thenReturn(claim);
        field("correctionVersion", LegacyBillingCorrectionVersion.bcWcbCorrection(lockedClaim, 43, claim));

        send();
        assertThat(response.getRedirectedUrl()).endsWith("?billing_no=41");
        verify(mockWcbDao).findForUpdate(43);
        verify(mockWcbDao).merge(claim);
        verifyNoMoreInteractions(mockWcbDao);
        return claim;
    }

    @Test
    @DisplayName("should keep the bill's status when Submit is posted without one, then reopen its correction page")
    void shouldKeepStatus_whenSubmitPostedWithoutStatus() throws Exception {
        correction(SAVE);
        send();

        verify(mockBillingmasterDao, never()).update(any(Billingmaster.class));
        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/billing/CA/BC/billingTeleplanCorrectionWCB?billing_no=41");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldPreserveFormDetailsAndUseOnlyTheTeleplanPhoneDigits_whenCorrectingAClaim(boolean fits) throws Exception {
        correction(SAVE);
        field("correctionFormId", "43");
        field("demographicNumber", "99"); // Use the chart on the locked claim.
        field("providerNo", "101");
        field("w_duration", "1");
        field("w_servicedate", "2026-01-03");
        field("w_workdate", "2026-01-03");
        field("w_reporttype", "F");
        field("w_mname", "Q");
        if (fits) {
            field("w_extrafeeitem", "19951");
        }
        field("w_estimate", "2");
        field("w_estimatedate", "2026-01-10");
        field("w_doi", "2026-01-03");
        var patient = new Demographic(42, "Fixture", "Worker");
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
        when(mockDemographicManager.getDemographic(any(), eq("42"))).thenReturn(patient);
        var claim = new Wcb();
        lockedClaim.setBillingCode("19950");
        claim.setFeeItem("19937");
        claim.setExtraFeeItem("19950");
        claim.setfName("Recorded");
        claim.setlName("Name");
        claim.setCity("Vancouver");
        claim.setAddress("2 FAKE Way");
        claim.setPostal("V1V1V1");
        lockedReport = claim;
        when(mockWcbDao.findForUpdate(43)).thenReturn(claim);
        field("correctionVersion", LegacyBillingCorrectionVersion.bcWcbCorrection(lockedClaim, 43, claim));

        send();

        assertThat(response.getRedirectedUrl()).endsWith("billing_no=41");
        assertThat(claim.getReportType()).isEqualTo("F");
        assertThat(claim.getmName()).isEqualTo("Q");
        assertThat(claim.getExtraFeeItem()).isEqualTo(fits ? "19951" : "19950");
        assertThat(lockedClaim.getBillingCode()).isEqualTo(claim.getExtraFeeItem());
        assertThat(claim.getFeeItem()).isEqualTo("19937");
        assertThat(claim.getPhn()).isEqualTo("9012372173");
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

        correction(SAVE);
        field("serviceLocation", " E ");
        field("providerNo", "202");

        send();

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

        correction(SAVE);
        field("providerNo", "202");

        send();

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

        correction(SAVE);
        field("status", submittedStatus);
        field("adjAmount", "25.00");
        field("adjType", "0");

        try (var reconcile = org.mockito.Mockito.mockConstruction(MSPReconcile.class, (mock, context) ->
                org.mockito.Mockito.doAnswer(invocation -> {
                    java.util.function.Consumer<String> setter = invocation.getArgument(1);
                    setter.accept(MSPReconcile.SETTLED);
                    return null;
                }).when(mock).settleIfBalanced(eq("41"), any()))) {
            send();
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
        lockedReport = form;
        when(mockWcbDao.findForUpdate(43)).thenReturn(form);

        correction(SAVE);
        field("serviceLocation", null);
        field("providerNo", null);

        send();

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

        correction(SAVE);
        field("providerNo", "101");
        field("adjAmount", "10.00");
        field("adjType", "0");

        try (var reconcile = org.mockito.Mockito.mockConstruction(MSPReconcile.class, (mock, context) ->
                org.mockito.Mockito.doAnswer(invocation -> {
                    java.util.function.Consumer<String> setter = invocation.getArgument(1);
                    setter.accept("");
                    return null;
                }).when(mock).settleIfBalanced(eq("41"), any()))) {
            send();
        }

        assertThat(header.getStatus()).isEqualTo("W");
        verify(mockBillingDao, never()).merge(any(Billing.class));
        verify(transactions).commit(transaction);
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "NaN", "Infinity", "-Infinity", "1.0E8"})
    @DisplayName("should return 400 when adjustment amount is invalid, non-finite, or too wide")
    void shouldReturnBadRequest_whenAdjustmentAmountIsInvalid(String badAmount) throws Exception {
        correction(SAVE);
        field("adjAmount", badAmount);
        field("adjType", "1");

        send();
        assertThat(response.getStatus()).isEqualTo(400);
        verify(transactions, never()).getTransaction(any());
    }

    @Test
    @DisplayName("should return 400 when duration is not a valid integer")
    void shouldReturnBadRequest_whenDurationIsNotAnInteger() throws Exception {
        correction(SAVE);
        field("w_rphysician", "Y");
        field("w_duration", "not-a-number");

        send();
        assertThat(response.getStatus()).isEqualTo(400);
        verify(transactions, never()).getTransaction(any());
    }

    @Test
    @DisplayName("should clear duration when regular physician is not Y")
    void shouldClearDuration_whenRegularPhysicianIsNotYes() throws Exception {
        Wcb form = new Wcb();
        form.setDuration(5);
        lockedReport = form;
        when(mockWcbDao.findForUpdate(43)).thenReturn(form);

        correction(SAVE);
        field("w_rphysician", "N");
        field("w_duration", "9");

        send();
        assertThat(form.getDuration()).isZero();
        assertThat(ReflectionTestUtils.getField(form, "duration")).isNull();
        verify(mockWcbDao).merge(form);
    }

    @ParameterizedTest
    @CsvSource(nullValues = "null", value = {
            SAVE + ", null",
            SAVE + ", ''",
            SETTLE + ", null",
            SETTLE + ", ''"
    })
    void shouldReturnConflict_whenCorrectionVersionIsMissing(String address, String version) throws Exception {
        correction(address);
        field("correctionVersion", version);

        send();

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(request.getAttribute(RefusalNotice.KEY_ATTRIBUTE))
                .isEqualTo("oscar.billing.CA.BC.billingBC.wcb.correction.changed");
        verify(mockWcbDao, never()).merge(any(Wcb.class));
        verify(transactions).rollback(transaction);
        assertThat(billingHistoryConstruction.constructed()).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({
            SAVE + ", diagnosis",
            SAVE + ", status",
            SAVE + ", billingUnit",
            SAVE + ", feeItem",
            SETTLE + ", diagnosis",
            SETTLE + ", status",
            SETTLE + ", billingUnit",
            SETTLE + ", feeItem"
    })
    void shouldReturnConflict_whenCorrectionVersionIsStale(String address, String changedField) throws Exception {
        lockedReport.setDiagnosis("FAKE initial diagnosis");
        lockedReport.setFeeItem("19950");
        lockedClaim.setBillingstatus("O");
        lockedClaim.setBillingUnit("1");
        correction(address);

        switch (changedField) {
            case "diagnosis" -> lockedReport.setDiagnosis("FAKE concurrent diagnosis");
            case "status" -> lockedClaim.setBillingstatus("B");
            case "billingUnit" -> lockedClaim.setBillingUnit("2");
            case "feeItem" -> lockedReport.setFeeItem("19951");
            default -> throw new IllegalArgumentException(changedField);
        }

        send();

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(request.getAttribute(RefusalNotice.KEY_ATTRIBUTE))
                .isEqualTo("oscar.billing.CA.BC.billingBC.wcb.correction.changed");
        verify(mockWcbDao, never()).merge(any(Wcb.class));
        verify(transactions).rollback(transaction);
        assertThat(billingHistoryConstruction.constructed()).isEmpty();
    }

    @ParameterizedTest(name = "{0} with invalid form")
    @ValueSource(strings = {SAVE, SETTLE})
    void shouldRefuseBeforeValidation_whenRightIsMissingAndFormIsInvalid(String address) throws Exception {
        when(rights.hasPrivilege(any(), eq("_admin.billing"), eq("w"), isNull())).thenReturn(false);
        correction(address);
        field("id", "41x");
        field("w_rphysician", "Y");
        field("w_duration", "");

        send();

        assertThat(response.getStatus()).isEqualTo(403);
        verifyNoInteractions(transactions, mockBillingDao, mockWcbDao, mockBillingmasterDao, mockBillingHistoryDao,
                mockDemographicManager);
    }

    @Test
    void shouldCheckFormValidity_beforeDependentAnswers() throws Exception {
        correction(SAVE);
        field("id", "41x");
        field("w_rphysician", "Y");
        field("w_duration", "");
        field("w_rehab", "Y");
        field("w_rehabtype", "");

        send();

        assertRefusedBeforeAnyWrite("check");
    }

    @Test
    void shouldAskForDurationFirst_whenBothDependentAnswersAreMissing() throws Exception {
        correction(SAVE);
        field("w_rphysician", "Y");
        field("w_duration", "");
        field("w_rehab", "Y");
        field("w_rehabtype", "");

        send();

        assertRefusedBeforeAnyWrite("duration");
    }

    @Test
    void shouldSave_whenBothDependentAnswersAreProvided() throws Exception {
        correction(SAVE);
        field("w_rphysician", "Y");
        field("w_duration", "2");
        field("w_rehab", "Y");
        field("w_rehabtype", "C");

        Wcb saved = saveInvoiceClaim();

        assertThat(saved.getDuration()).isEqualTo(2);
        assertThat(saved.getRehabType()).isEqualTo("C");
    }

    @Test
    void shouldRejectAdjustment_whenDebitSignMakesItExceedColumnWidth() throws Exception {
        correction(SAVE);
        field("adjAmount", "9999999.99");
        field("adjType", "1");

        send();

        assertRefusedBeforeAnyWrite("check");
    }

    @Test
    void shouldAcceptAdjustment_whenCreditFitsTenCharacterColumnWidth() throws Exception {
        correction(SAVE);
        field("adjAmount", "9999999.99");
        field("adjType", "0");

        send();

        assertThat(billingHistoryConstruction.constructed()).anySatisfy(history ->
                verify(history).createBillingHistoryArchive("41", 9999999.99, MSPReconcile.PAYTYPE_IA));
        verify(transactions).commit(transaction);
        assertThat(response.getStatus()).isEqualTo(302);
    }
}
