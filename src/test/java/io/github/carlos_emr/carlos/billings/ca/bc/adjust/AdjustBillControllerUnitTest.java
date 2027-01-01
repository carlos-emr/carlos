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
package io.github.carlos_emr.carlos.billings.ca.bc.adjust;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EmptySource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.MockedConstruction;
import org.mockito.Mockito;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.BillRecipientsDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.BillingHistoryDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.BillingNoteDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.BillingStatusTypesDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanC12Dao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanS00Dao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.BillingNotes;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.MSPBillingNote;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.MSPReconcile;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillTransactionsViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingHistoryDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingNote;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.service.BcFeeResolver;
import io.github.carlos_emr.carlos.billings.ca.service.GstSettingsService;
import io.github.carlos_emr.carlos.billings.ca.service.LegacyBillingCorrectionVersion;
import io.github.carlos_emr.carlos.commn.dao.BillingBCDao;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DiagnosticCodeDao;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.commn.model.BillingService;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import io.github.carlos_emr.carlos.entities.WCB;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.support.ClinicSettings;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.RefusalNotice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Adjust Bill and Bill Status of BC (#4343): the links open a page and save nothing, and each button has an address of its
 * own that saves all of a request or nothing.
 *
 * @since 2026-10-07
 */
@DisplayName("Adjust Bill and Bill Status (BC)")
@Tag("unit")
@Tag("billing")
@Tag("security")
class AdjustBillControllerUnitTest extends CarlosUnitTestBase {

    private static final String PAGE = "/billing/CA/BC/reprocessBill";
    private static final String BILL_STATUS = "/WEB-INF/jsp/billing/CA/BC/billStatus.jsp";

    private final ClinicSettings settings = new ClinicSettings().set("billregion", "BC").set("dataCenterId", "12345");
    private AutoCloseable mockitoCloseable;
    private PageServletFixture pages;

    @Mock private SecurityInfoManager rights;
    @Mock private BillingDao mockBillingDao;
    @Mock private BillingmasterDAO mockBillingmasterDao;
    @Mock private BillRecipientsDao mockBillRecipientsDao;
    @Mock private BillingHistoryDao mockBillingHistoryDao;
    @Mock private BillingNoteDao notes;
    @Mock private BillingServiceDao fees;
    @Mock private GstSettingsService taxes;
    @Mock private DemographicManager patients;
    @Mock private DemographicDao demographics;
    @Mock private ProviderDao providers;
    @Mock private BillStatusViewModelAssembler billStatusViews;
    @Mock private PlatformTransactionManager transactions;
    private final Billingmaster claim = new Billingmaster();
    private final Billing invoice = new Billing();
    private final Demographic patient = new Demographic();
    private final WCB workSafeForm = new WCB();

    private final Map<String, String[]> fields = new LinkedHashMap<>();
    private String operation;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        mockitoCloseable = MockitoAnnotations.openMocks(this);
        when(transactions.getTransaction(any())).thenAnswer(_ -> new SimpleTransactionStatus());
        // MSPReconcile, the notes and the names of the physicians look these up themselves.
        registerMock(BillingDao.class, mockBillingDao);
        registerMock(BillingmasterDAO.class, mockBillingmasterDao);
        registerMock(BillRecipientsDao.class, mockBillRecipientsDao);
        registerMock(BillingHistoryDao.class, mockBillingHistoryDao);
        registerMock(BillingNoteDao.class, notes);
        registerMock(ProviderDao.class, providers);
        createAndRegisterMock(TeleplanS00Dao.class);
        createAndRegisterMock(TeleplanC12Dao.class);
        createAndRegisterMock(BillingBCDao.class);
        registerMock(BillingServiceDao.class, fees);
        createAndRegisterMock(DemographicCustDao.class);
        createAndRegisterMock(DiagnosticCodeDao.class);
        when(rights.hasPrivilege(any(), eq("_billing"), eq("w"), isNull())).thenReturn(true);
        when(rights.hasPrivilege(any(), eq("_billing"), eq("w"), eq("1"))).thenReturn(true);
        when(rights.isAllowedAccessToPatientRecord(any(), eq(1))).thenReturn(true);
        BillingStatusTypesDao statusTypes = createAndRegisterMock(BillingStatusTypesDao.class);
        pages = PageServletFixture.with(rights, AdjustBillController.class, () -> new AdjustBillController(
                new AdjustBillLoader(mockBillingDao, mockBillingmasterDao, notes, rights, statusTypes,
                        new BillTransactionsViewModelAssembler(rights, mockBillingHistoryDao, providers),
                        demographics, providers, taxes),
                AdjustBillPages.transactional(new AdjustBillService(mockBillingDao, mockBillingmasterDao, notes, patients,
                        new BcFeeResolver(fees), taxes, rights), transactions),
                billStatusViews));
    }

    @AfterEach
    void tearDown() throws Exception {
        if (pages != null) pages.close();
        settings.close();
        if (mockitoCloseable != null) mockitoCloseable.close();
    }

    /** A claim of invoice 7 that MSP rejected, and what Adjust Bill sends for it. */
    private void edit(String status) {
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
        patient.setFirstName("FAKE");
        patient.setLastName("TEST");
        patient.setHcType("BC");
        patient.setHin("9411800006");
        patient.setYearOfBirth("2000");
        patient.setMonthOfBirth("01");
        patient.setDateOfBirth("01");
        when(patients.getDemographic(any(), eq("1"))).thenReturn(patient);
        operation = "Save";
        fields.clear();
        field("billingmasterNo", "41");
        field("locationVisit", "00");
        field("status", status);
        field("serviceDate", "2026-10-15");
        field("submissionCode", "C");
        field("correspondenceCode", "0");
        field("service_code", "12345");
        field("billingAmount", "12.50");
    }

    private void field(String name, String... values) {
        if (values == null || values[0] == null) {
            fields.remove(name);
        } else {
            fields.put(name, values);
        }
    }

    /** The button of Adjust Bill, by its English text. */
    private void button(String text) {
        operation = switch (text) {
            case "", "Reprocess Bill" -> "Save";
            case "Resubmit Bill" -> "Resubmit";
            case "Reprocess and Resubmit Bill" -> "ResubmitAndClose";
            case "Settle Bill" -> "Settle";
            case "Revert to PWE" -> "RevertToPaidWithExplanation";
            default -> throw new IllegalArgumentException(text);
        };
    }

    /** Bill Status sends nothing but the claims that were ticked. */
    private void tick(String what, String... boxes) {
        operation = what + "Selected";
        fields.clear();
        fields.put("billCheck", boxes);
    }

    /** The save of a user who has opened the claim as it is stored now. */
    private void submit() throws Exception {
        field("correctionVersion", LegacyBillingCorrectionVersion.bcAdjustment(invoice, claim, "", ""));
        send();
    }

    private void send() throws Exception {
        send("POST", PAGE + operation);
    }

    private void send(String method, String address) throws Exception {
        request = pages.signedIn(method, address);
        fields.forEach(request::setParameter);
        response = pages.send(request);
    }

    /** Settling and its rules create an archive as well, which a correction does not use. */
    private static List<BillingHistoryDAO> archivesUsed(MockedConstruction<BillingHistoryDAO> histories) {
        return histories.constructed().stream().filter(archive -> !Mockito.mockingDetails(archive).getInvocations().isEmpty()).toList();
    }

    private void assertSaved() {
        assertThat(response.getStatus()).isEqualTo(302);
        assertThat(response.getRedirectedUrl()).startsWith("/carlos" + PAGE + "?billingmaster_no=41");
    }

    private void assertBackOnBillStatus() {
        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos" + PAGE);
    }

    private void assertRefused(int status, String text) {
        assertThat(response.getStatus()).isEqualTo(status);
        assertThat(request.getAttribute(RefusalNotice.KEY_ATTRIBUTE)).isEqualTo(text);
    }

    private void assertBillStatusSays(String invoiceNumber, String text) {
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getForwardedUrl()).isEqualTo(BILL_STATUS);
        assertThat(request.getAttribute(AdjustBillController.NOT_SAVED)).isEqualTo(Map.of(invoiceNumber, text));
    }

    private void assertNothingRead() {
        verifyNoInteractions(transactions, mockBillingmasterDao, mockBillingDao, mockBillingHistoryDao, patients, notes);
    }

    static Stream<String> saves() {
        return Stream.of("Save", "Resubmit", "ResubmitAndClose", "Settle", "RevertToPaidWithExplanation", "ResubmitSelected",
                "SettleSelected");
    }

    @Test
    void shouldOpenBillStatus_whenNoBillIsNamed() throws Exception {
        field("lastName", "FAKE-BILL");

        send("GET", PAGE);

        assertThat(response.getForwardedUrl()).isEqualTo(BILL_STATUS);
        assertNothingRead();
    }

    @ParameterizedTest(name = "billingmaster_no=[{0}]")
    @ValueSource(strings = {"", " 41", "41x", "../41", "9999999999"})
    void shouldOpenBillStatus_forBlankOrMalformedClaimNumber(String value) throws Exception {
        field("billingmaster_no", value);

        send("GET", PAGE);

        assertThat(response.getForwardedUrl()).isEqualTo(BILL_STATUS);
        assertNothingRead();
    }

    @ParameterizedTest(name = "close=[{0}]")
    @CsvSource(nullValues = "NULL", value = {"NULL,false", "true,true"})
    void shouldOpenAdjustBillWithoutSaving_forAnEditLink(String close, boolean closes) throws Exception {
        claim.setBillingmasterNo(41);
        claim.setOriginalClaim("12345000012320261105");
        invoice.setDemographicNo(1);
        when(mockBillingmasterDao.invoiceNumberForClaim(41)).thenReturn(7);
        when(mockBillingDao.find(7)).thenReturn(invoice);
        when(mockBillingmasterDao.findClaim(41)).thenReturn(claim);
        field("billingmaster_no", "0000041");
        field("close", close);

        send("GET", PAGE);

        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/billing/CA/BC/adjustBill.jsp");
        var page = (AdjustBillViewModel) request.getAttribute("adjust");
        assertThat(page.claim()).isSameAs(claim);
        assertThat(page.invoice()).isSameAs(invoice);
        assertThat(page.version()).isEqualTo(LegacyBillingCorrectionVersion.bcAdjustment(invoice, claim, "", ""));
        assertThat(page.debit()).isEqualTo(new DebitReference("0000123", "20261105"));
        assertThat(request.getAttribute("close")).isEqualTo(closes);
        verifyNoInteractions(mockBillingHistoryDao);
        verify(mockBillingDao, never()).findForUpdate(anyInt());
    }

    @Test
    void shouldAskForThePatientOfTheInvoice_whenAClaimIsOpened() throws Exception {
        invoice.setDemographicNo(1);
        when(mockBillingmasterDao.invoiceNumberForClaim(41)).thenReturn(7);
        when(mockBillingDao.find(7)).thenReturn(invoice);
        when(rights.isAllowedAccessToPatientRecord(any(), eq(1))).thenReturn(false);
        field("billingmaster_no", "41");

        send("GET", PAGE);

        assertThat(response.getStatus()).isEqualTo(403);
        verify(mockBillingmasterDao, never()).findClaim(41);
    }

    @ParameterizedTest(name = "{0} {1}")
    @CsvSource({"GET,Save", "HEAD,Save", "GET,Resubmit", "GET,ResubmitAndClose", "HEAD,Settle", "GET,RevertToPaidWithExplanation",
            "GET,ResubmitSelected", "HEAD,ResubmitSelected", "GET,SettleSelected"})
    void shouldRefuseASaveWithoutPost_beforeAnythingIsRead(String method, String save) throws Exception {
        field("billingmasterNo", "41");
        field("billCheck", "7_41");

        send(method, PAGE + save);

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        assertNothingRead();
    }

    @ParameterizedTest(name = "[{0}]")
    @EmptySource
    @MethodSource("saves")
    void shouldRefuseWithoutTheRight_beforeAnythingIsRead(String save) throws Exception {
        when(rights.hasPrivilege(any(), eq("_billing"), eq("w"), isNull())).thenReturn(false);
        edit("O");
        Mockito.clearInvocations(mockBillingmasterDao, mockBillingDao, patients);
        field("billCheck", "7_41");

        send(save.isEmpty() ? "GET" : "POST", PAGE + save);

        assertThat(response.getStatus()).isEqualTo(403);
        assertNothingRead();
    }

    /** Neither the tables nor the views of BC exist elsewhere, and a request has no say in it. */
    @ParameterizedTest(name = "billregion=[{0}]")
    @ValueSource(strings = {"ON", "on", "AB", "other", "", " ", "BC-invalid"})
    void shouldNotExist_withoutTheTablesOfBc(String region) throws Exception {
        settings.set("billregion", region);
        field("billregion", "BC");
        field("billRegion", "BC");
        for (String method : List.of("GET", "HEAD")) {
            send(method, PAGE);
            assertThat(response.getStatus()).isEqualTo(404);
            assertThat(response.getForwardedUrl()).isNull();
        }
        assertNothingRead();
    }

    @ParameterizedTest(name = "billregion=[{0}]")
    @ValueSource(strings = {"BC", "bc", " BC "})
    void shouldOpenBillStatus_forEverySpellingOfBc(String region) throws Exception {
        settings.set("billregion", region);

        send("GET", PAGE);

        assertThat(response.getForwardedUrl()).isEqualTo(BILL_STATUS);
    }

    @ParameterizedTest(name = "[{0}]")
    @EmptySource
    @MethodSource("saves")
    void shouldNotExist_inAnotherProvince(String save) throws Exception {
        settings.set("billregion", "ON");
        field("billingmasterNo", "41");
        field("billCheck", "7_41");

        send(save.isEmpty() ? "GET" : "POST", PAGE + save);

        assertThat(response.getStatus()).isEqualTo(404);
        assertNothingRead();
    }

    @Test
    void shouldStoreEveryFieldOfThePage_inItsColumn() throws Exception {
        edit("");
        fields.putAll(Map.ofEntries(one("dependentNo", "66"), one("afterHours", "E"), one("locationVisit", "0123"),
                one("anatomicalArea", "AA"), one("newProgram", "NP"), one("service_code", "00100"), one("billingUnit", "2"),
                one("billingAmount", "25.5"), one("dx1", "250"), one("dx2", "401"), one("dx3", "311"), one("paymentMode", "0"),
                one("submissionCode", "D"), one("serviceToDay", "17"), one("serviceLocation", "A"), one("referalPracCD1", "T"),
                one("referalPrac1", "61235"), one("referalPracCD2", "B"), one("referalPrac2", "61236"), one("timeCallRec", "0901"),
                one("startTime", "0902"), one("finishTime", "0903"), one("correspondenceCode", "C"), one("mvaClaim", "Y"),
                one("shortComment", "FAKE comment"), one("icbcClaim", "LU005213"), one("facilityNum", "12340"),
                one("facilitySubNum", "12341"), one("WCBid", "72")));
        // The patient and the invoice are the stored ones, whatever is sent.
        field("demoNo", "2");
        field("billNumber", "999");
        try (var _ = Mockito.mockConstruction(BillingHistoryDAO.class)) {
            submit();
            assertSaved();
        }

        assertThat(claim).extracting(Billingmaster::getDependentNum, Billingmaster::getAfterHour, Billingmaster::getClarificationCode,
                Billingmaster::getAnatomicalArea, Billingmaster::getNewProgram, Billingmaster::getBillingCode, Billingmaster::getBillingUnit,
                Billingmaster::getBillAmount, Billingmaster::getDxCode1, Billingmaster::getDxCode2, Billingmaster::getDxCode3)
                .containsExactly("66", "E", "01", "AA", "NP", "00100", "2", "25.50", "250", "401", "311");
        assertThat(claim).extracting(Billingmaster::getPaymentMode, Billingmaster::getSubmissionCode, Billingmaster::getServiceToDay,
                Billingmaster::getServiceLocation, Billingmaster::getReferralFlag1, Billingmaster::getReferralNo1,
                Billingmaster::getReferralFlag2, Billingmaster::getReferralNo2, Billingmaster::getTimeCall,
                Billingmaster::getServiceStartTime, Billingmaster::getServiceEndTime)
                .containsExactly("0", "D", "17", "A", "T", "61235", "B", "61236", "0901", "0902", "0903");
        assertThat(claim).extracting(Billingmaster::getCorrespondenceCode, Billingmaster::getMvaClaimCode, Billingmaster::getClaimComment,
                Billingmaster::getIcbcClaimNo, Billingmaster::getFacilityNo, Billingmaster::getFacilitySubNo, Billingmaster::getWcbId,
                Billingmaster::getDatacenter, Billingmaster::getOriginalClaim, Billingmaster::getServiceDate)
                .containsExactly("C", "Y", "FAKE comment", "LU005213", "12340", "12341", 72, "12345", "0".repeat(20), "20261015");
        assertThat(claim.getBillingNo()).isEqualTo(7);
        verify(patients).getDemographic(any(), eq("1"));
        verify(patients, never()).getDemographic(any(), eq("2"));
    }

    private static Map.Entry<String, String[]> one(String name, String value) {
        return Map.entry(name, new String[] {value});
    }

    /** The order of the locks is the one of the Teleplan export and of the WorkSafeBC pages. */
    @Test
    void shouldLockTheInvoiceThenTheClaim_beforeTheyAreCompared() throws Exception {
        edit("O");
        try (var _ = Mockito.mockConstruction(BillingHistoryDAO.class)) {
            submit();
        }
        assertSaved();
        var order = Mockito.inOrder(transactions, mockBillingDao, mockBillingmasterDao, notes, patients);
        order.verify(transactions).getTransaction(any());
        order.verify(mockBillingDao).findForUpdate(7);
        order.verify(mockBillingmasterDao).lockForRemittance(41);
        order.verify(notes).lockSingleNote(41, 1);
        order.verify(notes).lockSingleNote(41, BillingNotes.DEFAULT_NOTE_TYPE);
        order.verify(patients).getDemographic(any(), eq("1"));
        order.verify(transactions).commit(any());
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"number", "invoice", "claim", "moved"})
    void shouldStoreNothing_whenTheClaimDisappearsOrMovesBeforeTheLock(String gone) throws Exception {
        edit("O");
        switch (gone) {
            case "number" -> when(mockBillingmasterDao.invoiceNumberForClaim(41)).thenReturn(null);
            case "invoice" -> when(mockBillingDao.findForUpdate(7)).thenReturn(null);
            case "claim" -> when(mockBillingmasterDao.lockForRemittance(41)).thenReturn(null);
            default -> claim.setBillingNo(8);
        }

        submit();

        assertRefused(404, "billing.billingCorrection.refused.noBill");
        verify(transactions).rollback(any());
        verifyNoInteractions(mockBillingHistoryDao, patients);
    }

    @ParameterizedTest
    @ValueSource(strings = {"absent", "invoice", "claim", "note"})
    void shouldRejectStaleCorrection_beforeEditingLockedRows(String changed) throws Exception {
        edit("O");
        if (!"absent".equals(changed)) {
            String note = "note".equals(changed) ? "previous" : "";
            field("correctionVersion", LegacyBillingCorrectionVersion.bcAdjustment(invoice, claim, "", note));
        }
        if ("invoice".equals(changed)) invoice.setStatus("S");
        if ("claim".equals(changed)) claim.setBillAmount("88.00");

        send();

        assertRefused(409, "billing.billingCorrection.refused.stale");
        assertThat(claim.getBillingstatus()).isEqualTo("R");
        verify(transactions).rollback(any());
        verifyNoInteractions(mockBillingHistoryDao, patients);
    }

    @Test
    void shouldRefuseTheSave_whenThePatientOfTheInvoiceIsLocked() throws Exception {
        edit("O");
        when(rights.isAllowedAccessToPatientRecord(any(), eq(1))).thenReturn(false);

        submit();

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(claim.getBillingstatus()).isEqualTo("R");
        verify(transactions).rollback(any());
        verifyNoInteractions(mockBillingHistoryDao, patients);
    }

    @ParameterizedTest(name = "{0}=[{1}]")
    @CsvSource(nullValues = "NULL", value = {"billingmasterNo,NULL", "billingmasterNo,''", "billingmasterNo,41x", "billingmasterNo,9999999999",
            "locationVisit,NULL", "locationVisit,0", "billingAmount,1E9", "billingAmount,1e9", "billingAmount,twelve", "billingAmount,' '",
            "adjAmount,no amount", "adjAmount,NaN", "adjAmount,Infinity", "adjAmount,1e3"})
    void shouldRefuseUnreadableValues_beforeAnythingIsRead(String name, String value) throws Exception {
        edit("O");
        Mockito.clearInvocations(mockBillingmasterDao, mockBillingDao, patients);
        field(name, value);

        send();

        assertRefused(400, "billing.billingCorrection.refused.values");
        assertNothingRead();
    }

    @ParameterizedTest(name = "[{0}]")
    @NullSource
    @ValueSource(strings = {"", "bad", "2026-11-05", "202611050"})
    void shouldRefuseADebitRequest_withoutItsDay(String day) throws Exception {
        edit("R");
        Mockito.clearInvocations(mockBillingmasterDao, mockBillingDao, patients);
        field("submissionCode", "E");
        field("debitRequestDate", day);

        send();

        assertRefused(400, "billing.billingCorrection.refused.values");
        assertNothingRead();
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"", "41", "1_x", "x_41", "7_41_1", "1_9999999999"})
    void shouldRefuseAMalformedSelection_beforeAnythingIsRead(String box) throws Exception {
        tick("Settle", box);

        send();

        assertRefused(400, "billing.billingCorrection.refused.values");
        assertNothingRead();
    }

    @Test
    void shouldRefuseTheSameClaimTwice_beforeAnythingIsRead() throws Exception {
        tick("Resubmit", "7_41", "7_041");

        send();

        assertRefused(400, "billing.billingCorrection.refused.values");
        assertNothingRead();
    }

    @ParameterizedTest(name = "adjType [{0}]")
    @CsvSource(nullValues = "NULL", value = {"0,12.5", "NULL,12.5", "1,-12.5"})
    void shouldSettleTheLockedClaim_whenAnAdjustmentBalancesTheBill(String direction, double expected) throws Exception {
        edit("");
        field("adjAmount", "12.50");
        field("adjType", direction);
        when(mockBillingDao.findByBillingMasterNo(41)).thenReturn(List.<Object[]>of(new Object[] {claim, invoice}));
        when(mockBillingHistoryDao.getTotalPaidFromHistory(41, false)).thenReturn(12.5);
        try (var histories = Mockito.mockConstruction(BillingHistoryDAO.class)) {
            submit();
            assertSaved();
            verify(archivesUsed(histories).getFirst()).createBillingHistoryArchive("41", expected, MSPReconcile.PAYTYPE_IA);
        }
        assertThat(claim.getBillingstatus()).isEqualTo(MSPReconcile.SETTLED);
        verify(mockBillingmasterDao, never()).update(any(Billingmaster.class));
    }

    /** A bill of invoice 7, ticked on Bill Status for Reprocess And Resubmit. */
    private void editFromBillStatus(String stored) {
        edit("");
        claim.setBillingstatus(stored);
        claim.setClarificationCode("00");
        claim.setBillAmount("12.50");
        claim.setServiceDate("20261015");
        invoice.setBillingtype("ICBC");
        invoice.setStatus("B");
        tick("Resubmit", "7_41");
    }

    /** Bill Status shows no field of a claim, so all of them stay, and the amount too. */
    @ParameterizedTest(name = "payment mode [{0}], amount [{1}]")
    @CsvSource(nullValues = "NULL", value = {"0,12.50,12.50", "NULL,12.5,12.50", "0,12.345,12.35", "E,12.50,0.00", "0,'',0.00", "0,NULL,0.00"})
    void shouldKeepWhatTheClaimHolds_whenBillStatusResubmitsIt(String mode, String amount, String kept) throws Exception {
        editFromBillStatus("R");
        claim.setPaymentMode(mode);
        claim.setBillAmount(amount);
        claim.setBillingCode("00100");
        claim.setBillingUnit("2");
        claim.setDxCode1("250");
        claim.setSubmissionCode("E");
        claim.setOriginalClaim("99999000012320261105");
        claim.setClaimComment("FAKE comment");
        claim.setWcbId(71);
        // Fields of another page have no say here.
        field("billingAmount", "99.99");
        field("WCBid", "72");
        field("messageNotes", "FAKE note");
        try (var histories = Mockito.mockConstruction(BillingHistoryDAO.class);
             var letters = Mockito.mockConstruction(MSPBillingNote.class);
             var messages = Mockito.mockConstruction(BillingNote.class)) {
            send();
            verify(archivesUsed(histories).getFirst()).createBillingHistoryArchive("41");
            assertThat(letters.constructed()).isEmpty();
            assertThat(messages.constructed()).isEmpty();
        }
        assertBackOnBillStatus();
        assertThat(claim).extracting(Billingmaster::getBillAmount, Billingmaster::getBillingCode, Billingmaster::getBillingUnit,
                Billingmaster::getDxCode1, Billingmaster::getOriginalClaim, Billingmaster::getClaimComment, Billingmaster::getWcbId,
                Billingmaster::getPayeeNo, Billingmaster::getPractitionerNo)
                .containsExactly(kept, "00100", "2", "250", "12345000012320261105", "FAKE comment", 71, "81234", "91234");
        assertThat(invoice.getProviderNo()).isEqualTo("BC54");
        assertThat(invoice.getStatus()).isEqualTo("O");
        verify(transactions).commit(any());
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"amount", "debit"})
    void shouldNameTheInvoice_whenAStoredValueOfASelectedClaimIsUnreadable(String broken) throws Exception {
        editFromBillStatus("R");
        if ("amount".equals(broken)) {
            claim.setBillAmount("twelve");
        } else {
            claim.setSubmissionCode("E");
            claim.setOriginalClaim("12345");
        }
        try (var histories = Mockito.mockConstruction(BillingHistoryDAO.class)) {
            send();
            assertThat(archivesUsed(histories)).isEmpty();
        }
        assertBillStatusSays("7", "billing.billingCorrection.refused.values");
        verify(transactions).rollback(any());
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"unknown", "of another invoice"})
    void shouldRollBackTheEarlierClaim_whenTheNextOneIsNotThere(String next) throws Exception {
        editFromBillStatus("R");
        tick("Resubmit", "8_42", "7_41");
        if (!"unknown".equals(next)) {
            var other = new Billingmaster();
            other.setBillingmasterNo(42);
            other.setBillingNo(9);
            var otherInvoice = new Billing();
            otherInvoice.setDemographicNo(1);
            when(mockBillingmasterDao.invoiceNumberForClaim(42)).thenReturn(9);
            when(mockBillingDao.findForUpdate(9)).thenReturn(otherInvoice);
            when(mockBillingmasterDao.lockForRemittance(42)).thenReturn(other);
        } else {
            when(mockBillingmasterDao.invoiceNumberForClaim(42)).thenReturn(null);
        }
        try (var histories = Mockito.mockConstruction(BillingHistoryDAO.class)) {
            send();
            assertThat(archivesUsed(histories)).hasSize(1);
            verify(archivesUsed(histories).getFirst()).createBillingHistoryArchive("41");
        }
        assertRefused(404, "billing.billingCorrection.refused.noBill");
        verify(transactions).rollback(any());
    }

    @ParameterizedTest
    @CsvSource({"O,BC54,MSP,6", "W,'',WCB,6", "A,,Pri,9", "S,BC55,MSP,6", "I,BC55,MSP,6"})
    void shouldApplyEditsToLockedRows_whenSavingAClaim(String status, String physician, String type, int payment)
            throws Exception {
        edit(status);
        field("providerNo", physician);
        var provider = new Provider();
        provider.setBillingNo("84444");
        provider.setOhipNo("94444");
        when(providers.getProvider("BC55")).thenReturn(provider);
        if ("I".equals(status)) button("Reprocess and Resubmit Bill");
        try (var histories = Mockito.mockConstruction(BillingHistoryDAO.class)) {
            submit();
            assertSaved();
            verify(archivesUsed(histories).getFirst()).createBillingHistoryArchive("41");
        }
        assertThat(claim.getBillingstatus()).isEqualTo("I".equals(status) ? "O" : status);
        assertThat(claim.getPaymentMethod()).isEqualTo(payment);
        assertThat(claim.getPayeeNo()).isEqualTo("BC55".equals(physician) ? "84444" : "81234");
        assertThat(invoice.getBillingtype()).isEqualTo(type);
        if ("I".equals(status)) {
            assertThat(invoice.getStatus()).isEqualTo("O");
            assertThat(response.getRedirectedUrl()).endsWith("&close=true");
        }
        verify(transactions).commit(any());
        verify(mockBillingmasterDao, never()).update(any(Billingmaster.class));
        verify(mockBillingmasterDao, never()).update(any(Billing.class));
    }

    @ParameterizedTest
    @CsvSource({"T,'',0,'','',''", "T,61235,B,'',T,''", "B,61235,T,61236,B,T"})
    void shouldStoreNoReferralType_withoutAPractitionerNumber(String type1, String number1, String type2, String number2,
            String stored1, String stored2) throws Exception {
        edit("O");
        field("referalPracCD1", type1);
        field("referalPrac1", number1);
        field("referalPracCD2", type2);
        field("referalPrac2", number2);
        try (var histories = Mockito.mockConstruction(BillingHistoryDAO.class)) {
            submit();
            assertSaved();
        }
        assertThat(claim.getReferralFlag1()).isEqualTo(stored1);
        assertThat(claim.getReferralFlag2()).isEqualTo(stored2);
        assertThat(claim.getReferralNo1()).isEqualTo(number1);
    }

    @ParameterizedTest
    @CsvSource({",12345", "' ',12345", "12345,", "12345,' '"})
    void shouldRejectIncompletePhysician_beforeEditingTheLockedBill(String payee, String practitioner) throws Exception {
        edit("O");
        field("providerNo", "BC55");
        var provider = new Provider();
        provider.setBillingNo(payee);
        provider.setOhipNo(practitioner);
        when(providers.getProvider("BC55")).thenReturn(provider);

        submit();
        assertRefused(400, "billing.billingCorrection.refused.physician");
        assertThat(claim.getBillingstatus()).isEqualTo("R");
        assertThat(invoice.getProviderNo()).isEqualTo("BC54");
        verifyNoInteractions(mockBillingHistoryDao);
    }

    @ParameterizedTest
    @CsvSource({"10.00,2026-10-15,true,10.50", "10.00,2026-10-15,false,10.00", "' 10.00 ',2026-10-15,true,10.50",
            "10.00,,false,10.00", ",2026-10-15,false,12.50", "10.00,2026-09-30,true,8.00"})
    void shouldKeepThePrivateFeeAndTaxRules_whenSwitchingTheLockedInvoiceToPrivate(
            String fee, String date, boolean taxable, String amount) throws Exception {
        when(taxes.getCurrentPercent()).thenReturn(new BigDecimal("5"));
        edit("P");
        field("serviceDate", date);
        var earlier = privateFee("8.00", false, "2025-01-01");
        when(fees.findByServiceCode("A12345"))
                .thenReturn(fee == null ? List.of() : List.of(privateFee(fee, taxable, "2026-10-01"), earlier));
        try (var histories = Mockito.mockConstruction(BillingHistoryDAO.class)) {
            submit();
            assertSaved();
            verify(archivesUsed(histories).getFirst()).createBillingHistoryArchive("41");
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

    @ParameterizedTest
    @CsvSource({"R,MSP,Settle Bill,S", "R,MSP,Revert to PWE,E", "R,MSP,Resubmit Bill,O",
            "W,WCB,Resubmit Bill,W", "'',ICBC,Resubmit Bill,O", "O,MSP,Resubmit Bill,O"})
    void shouldApplyTheSelectedOperation_whenReprocessingDifferentClaimTypes(
            String status, String type, String submit, String expected) throws Exception {
        edit(status);
        invoice.setBillingtype(type);
        button(submit);
        field("adjAmount", "");
        try (var histories = Mockito.mockConstruction(BillingHistoryDAO.class)) {
            submit();
            assertSaved();
            verify(archivesUsed(histories).getFirst()).createBillingHistoryArchive("41");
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
        edit(changeType);
        claim.setBillingstatus(stored);
        invoice.setBillingtype("ICBC");
        invoice.setStatus("B");
        field("icbcClaim", "LU005213");
        button(button);
        try (var _ = Mockito.mockConstruction(BillingHistoryDAO.class)) {
            submit();
            assertSaved();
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
        edit("");
        claim.setMvaClaimCode(stored);
        field("mvaClaim", posted);
        try (var _ = Mockito.mockConstruction(BillingHistoryDAO.class)) {
            submit();
            assertSaved();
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
            send();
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
        edit(changeType);
        claim.setBillingstatus(stored);
        invoice.setBillingtype("WCB");
        invoice.setStatus("B");
        button(button);
        try (var _ = Mockito.mockConstruction(BillingHistoryDAO.class)) {
            submit();
            assertSaved();
        }
        assertThat(claim.getBillingstatus()).isEqualTo(claimStatus);
        assertThat(invoice.getStatus()).isEqualTo(invoiceStatus);
        assertThat(invoice.getBillingtype()).isEqualTo(billingType);
        assertThat(workSafeForm.getStatus()).isEqualTo(formStatus);
        verify(transactions).commit(any());
    }

    /** A waiting claim counts too: a corrected service code that its form does not have would stop the next file. */
    @ParameterizedTest(name = "claim status [{0}], change type [{1}], button [{2}]")
    @CsvSource({"R,'',Resubmit Bill", "O,'',Reprocess Bill", "R,W,Reprocess Bill"})
    void shouldStoreNothing_whenTheWorkSafeFormIsForAnotherServiceCode(String stored, String changeType, String button)
            throws Exception {
        edit(changeType);
        claim.setBillingstatus(stored);
        invoice.setBillingtype("WCB");
        button(button);
        field("service_code", "12346");
        try (var history = Mockito.mockConstruction(BillingHistoryDAO.class)) {
            submit();
            assertThat(archivesUsed(history)).isEmpty();
        }
        assertRefused(400, "billing.billingCorrection.alert.wcbForm");
        assertThat(workSafeForm.getStatus()).isEqualTo("B");
        verify(transactions).rollback(any());
    }

    /** P102 of a WorkSafeBC record is the BC health number of the chart, and no record is for a dependent. */
    @ParameterizedTest(name = "chart number [{0}], dependent [{1}], change type [{2}], button [{3}]")
    @CsvSource(nullValues = "NULL", value = {"NULL,00,'',Resubmit Bill", "9411800007,00,'',Resubmit Bill",
            "9411800006,66,'',Resubmit Bill", "123456789,00,W,Reprocess Bill"})
    void shouldStoreNothing_whenTheWorkSafeRecordCannotNameTheWorker(String number, String dependent, String changeType,
            String button) throws Exception {
        edit(changeType);
        invoice.setBillingtype("WCB");
        patient.setHin(number);
        field("dependentNo", dependent);
        button(button);
        try (var history = Mockito.mockConstruction(BillingHistoryDAO.class)) {
            submit();
            assertThat(archivesUsed(history)).isEmpty();
        }
        assertRefused(400, "billing.billingCorrection.alert.wcbHealthNumber");
        verify(transactions).rollback(any());
    }

    /** A claim that is only settled or corrected after its payment goes to nobody. Its form keeps what was sent. */
    @ParameterizedTest(name = "claim status [{0}], button [{1}]")
    @CsvSource({"R,Settle Bill", "S,Reprocess Bill"})
    void shouldLeaveTheNumberOnTheForm_whenTheClaimIsNotSentAgain(String stored, String button) throws Exception {
        edit("");
        claim.setBillingstatus(stored);
        invoice.setBillingtype("WCB");
        workSafeForm.setW_phn("9012372173");
        button(button);
        try (var _ = Mockito.mockConstruction(BillingHistoryDAO.class)) {
            submit();
            assertSaved();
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
            send();
        }
        assertBackOnBillStatus();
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
            send();
            assertBillStatusSays("7", "billing.billingCorrection.alert.validServiceDate");

            claim.setServiceDate("20261015");
            patient.setHcType("AB");
            patient.setHin(null);
            send();
            assertBillStatusSays("7", "error.refusal.healthNumberMissing");
            archivesUsed(history).forEach(archive -> verify(archive, never()).createBillingHistoryArchive("41"));
        }
        assertThat(claim.getBillingstatus()).isEqualTo("R");
        assertThat(invoice.getStatus()).isEqualTo("B");
    }

    @ParameterizedTest
    @ValueSource(strings = {"P", "A"})
    void shouldKeepSubmittedFees_whenTheLineWasAlreadyPrivate(String previous) throws Exception {
        edit("P");
        claim.setBillingstatus(previous);
        try (var histories = Mockito.mockConstruction(BillingHistoryDAO.class)) {
            submit();
            assertSaved();
            verify(archivesUsed(histories).getFirst()).createBillingHistoryArchive("41");
        }
        verifyNoInteractions(fees);
        assertThat(claim.getBillAmount()).isEqualTo("12.50");
        assertThat(claim.getBillingCode()).isEqualTo("12345");
    }

    @Test
    void shouldArchiveTheOriginalReferenceAndBothNotes_whenEditingAnOutOfProvinceDebit() throws Exception {
        edit("R");
        patient.setHcType("AB");
        patient.setHin("12345");
        patient.setVer("XY");
        field("submissionCode", "E");
        field("debitRequestSeqNum", "0000123");
        field("debitRequestDate", " 20261105 ");
        field("correspondenceCode", "B");
        field("notes", "Test correspondence");
        field("messageNotes", "Test message");
        field("WCBid", "72");
        try (var histories = Mockito.mockConstruction(BillingHistoryDAO.class);
             var letters = Mockito.mockConstruction(MSPBillingNote.class);
             var messages = Mockito.mockConstruction(BillingNote.class)) {
            submit();
            assertSaved();
            verify(archivesUsed(histories).getFirst()).createBillingHistoryArchive("41");
            verify(letters.constructed().getFirst()).addNote("41", "999998", "Test correspondence");
            verify(messages.constructed().getFirst()).addNote("41", "999998", "Test message");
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
        edit("O");
        patient.setHcType(cardType);
        patient.setHin("9411800006");
        field("insurerCode", "");
        try (var _ = Mockito.mockConstruction(BillingHistoryDAO.class)) {
            submit();
            assertSaved();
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
        edit("O");
        claim.setServiceDate("20251231");
        field("serviceDate", typed);
        try (var _ = Mockito.mockConstruction(BillingHistoryDAO.class)) {
            submit();
            assertSaved();
        }
        assertThat(claim.getServiceDate()).isEqualTo("20260105");
        assertThat(invoice.getBillingDate()).isEqualTo("2026-01-05");
    }

    @ParameterizedTest(name = "[{0}]")
    @ValueSource(strings = {"2026/2/30", "20260230", "2026-02-30", "260105", "26/1/5", "1/5/2026", "2026-1", "", "today"})
    void shouldRefuseTheEdit_whenTheTypedDateNamesNoCertainDay(String typed) throws Exception {
        edit("O");
        claim.setServiceDate("20251231");
        java.util.Date billed = java.sql.Date.valueOf("2025-12-31");
        invoice.setBillingDate(billed);
        field("serviceDate", typed);
        try (var history = Mockito.mockConstruction(BillingHistoryDAO.class)) {
            submit();
            assertThat(archivesUsed(history)).isEmpty();
        }
        assertRefused(400, "billing.billingCorrection.alert.validServiceDate");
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
        edit("S");
        claim.setServiceDate(stored);
        java.util.Date billed = java.sql.Date.valueOf("2025-12-31");
        invoice.setBillingDate(billed);
        field("serviceDate", posted);
        try (var _ = Mockito.mockConstruction(BillingHistoryDAO.class)) {
            submit();
            assertSaved();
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
        refuseTheUncertainDate("ICBC", stored, status, button, changeType);
    }

    private void refuseTheUncertainDate(String type, String stored, String status, String button, String changeType)
            throws Exception {
        edit(changeType);
        invoice.setBillingtype(type);
        claim.setBillingstatus(status);
        claim.setServiceDate(stored);
        field("serviceDate", stored);
        button(button);
        try (var history = Mockito.mockConstruction(BillingHistoryDAO.class)) {
            submit();
            assertThat(archivesUsed(history)).isEmpty();
        }
        assertRefused(400, "billing.billingCorrection.alert.validServiceDate");
        assertThat(claim.getServiceDate()).isEqualTo(stored);
        assertThat(claim.getBillingstatus()).isEqualTo(status);
        assertThat(claim.getBillingCode()).isNotEqualTo("12345");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"Resubmit,R,R", "Settle,S,S"})
    void shouldCommitOnlyACompleteSelection_whenReprocessingSeveralBills(
            String operation, String unclear, String clear) throws Exception {
        edit("");
        tick(operation, "7_41", "8_42");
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
            send();
        }
        assertThat(claim.getBillingstatus()).isEqualTo(unclear);
        assertThat(claim.getServiceDate()).isEqualTo("20260230");
        assertThat(other.getBillingstatus()).isEqualTo(clear);
        if ("S".equals(unclear)) {
            verify(transactions).commit(any());
            assertBackOnBillStatus();
        } else {
            verify(transactions).rollback(any());
            assertBillStatusSays("7", "billing.billingCorrection.alert.validServiceDate");
        }
    }

    @ParameterizedTest(name = "[{0}]")
    @CsvSource({"2026/1/5,2026/1/5,20260105", "2026/1/1,20260101,20260101", "2026/1/1,2026/1/15,20260115"})
    void shouldBringAnOldDateIntoTheStandardForm_whenItsDayIsCertain(String stored, String posted, String saved)
            throws Exception {
        edit("S");
        claim.setServiceDate(stored);
        field("serviceDate", posted);
        try (var _ = Mockito.mockConstruction(BillingHistoryDAO.class)) {
            submit();
            assertSaved();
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
        tick("Resubmit", "7_41");
        try (var _ = Mockito.mockConstruction(BillingHistoryDAO.class);
             var _ = Mockito.mockConstruction(MSPBillingNote.class);
             var _ = Mockito.mockConstruction(BillingNote.class)) {
            send();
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
        edit("O");
        patient.setHcType(cardType);
        patient.setHin(chartNumber);
        field("insurerCode", posted);
        claim.setOinInsurerCode("AB");
        claim.setOinRegistrationNo("123456789");
        try (var _ = Mockito.mockConstruction(BillingHistoryDAO.class)) {
            submit();
            assertSaved();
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
        edit("O");
        patient.setHcType(cardType);
        patient.setHin(number);
        field("insurerCode", posted);
        claim.setOinInsurerCode(billed);
        claim.setOinRegistrationNo(number);
        try (var _ = Mockito.mockConstruction(BillingHistoryDAO.class)) {
            submit();
            assertSaved();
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
        edit("O");
        patient.setHcType(cardType);
        patient.setHin(chartNumber);
        claim.setPhn("0000000000");
        claim.setOinInsurerCode(billed);
        claim.setOinRegistrationNo(registration);
        claim.setServiceDate("20261014");

        try (var _ = Mockito.mockConstruction(BillingHistoryDAO.class)) {
            submit();
            assertRefused(400, "error.refusal.healthNumberMissing");
            assertThat(claim.getBillingstatus()).isEqualTo("R");
            assertThat(claim.getServiceDate()).isEqualTo("20261014");

            field("status", "");
            button("Settle Bill");
            submit();
            assertSaved();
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
        tick("Resubmit", "7_41");
        try (var _ = Mockito.mockConstruction(BillingHistoryDAO.class);
             var _ = Mockito.mockConstruction(MSPBillingNote.class);
             var _ = Mockito.mockConstruction(BillingNote.class)) {
            send();
        }
        assertBillStatusSays("7", "error.refusal.healthNumberMissing");
        assertThat(claim.getBillingstatus()).isEqualTo("R");
        assertThat(claim.getOinInsurerCode()).isEqualTo("AB");
        assertThat(claim.getOinRegistrationNo()).isEqualTo("123456789");
    }

    @Test
    void shouldNameNoInsurer_whenNeitherTheChartNorTheClaimHoldsANumber() throws Exception {
        edit("O");
        patient.setHcType("");
        field("insurerCode", "AB");
        claim.setOinInsurerCode("AB");
        claim.setOinRegistrationNo("");
        try (var _ = Mockito.mockConstruction(BillingHistoryDAO.class)) {
            submit();
            assertSaved();
        }
        assertThat(claim.getOinInsurerCode()).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"true,''", "false,invalid"})
    void shouldOnlyClearAnExistingNote_whenABlankMessageIsSubmitted(boolean existing, String wcbId) throws Exception {
        edit("O");
        field("messageNotes", " ");
        patient.setHin(" 1234567890 ");
        patient.setVer(" Z ");
        field("WCBid", wcbId);
        claim.setWcbId(71);
        try (var _ = Mockito.mockConstruction(BillingHistoryDAO.class);
             var messages = Mockito.mockConstruction(BillingNote.class,
                     (note, context) -> when(note.hasNote("41")).thenReturn(existing))) {
            submit();
            assertSaved();
            verify(messages.constructed().getFirst(), times(existing ? 1 : 0))
                    .addNote(eq("41"), any(), eq(" "));
        }
        assertThat(claim.getPhn()).isEqualTo("1234567890");
        assertThat(claim.getNameVerify()).isEqualTo("F TE");
        assertThat(claim.getWcbId()).isEqualTo(71);
    }

    @Test
    void shouldStoreTheNameCheckInPlainLetters_whenTheChartNameHasAccents() throws Exception {
        edit("O");
        patient.setFirstName("\u00c9MILE-FAKE");
        patient.setLastName("E\u0301THIER-FAKE");
        try (var _ = Mockito.mockConstruction(BillingHistoryDAO.class)) {
            submit();
            assertSaved();
        }
        assertThat(claim.getNameVerify()).isEqualTo("E ET");
    }

    @Test
    void shouldReopenAnExistingClaim_whenTheStoredStatusIsBlank() throws Exception {
        edit("O");
        claim.setBillingstatus(null);
        try (var histories = Mockito.mockConstruction(BillingHistoryDAO.class)) {
            submit();
            assertSaved();
            verify(archivesUsed(histories).getFirst()).createBillingHistoryArchive("41");
        }
        assertThat(claim.getBillingstatus()).isEqualTo("O");
        verify(transactions).commit(any());
    }

    @Test
    void shouldKeepInstitutionalRegistration_whenInsurerIsUnchanged() throws Exception {
        edit("O");
        field("insurerCode", "IN");
        claim.setOinInsurerCode("IN");
        claim.setOinRegistrationNo("12345678");

        try (var _ = Mockito.mockConstruction(BillingHistoryDAO.class)) {
            submit();
            assertSaved();
        }

        assertThat(claim.getOinInsurerCode()).isEqualTo("IN");
        assertThat(claim.getOinRegistrationNo()).isEqualTo("12345678");
    }

    @ParameterizedTest
    @CsvSource({"IN,''", "IN,000000000000", "AB,9411800006"})
    void shouldRefuseInstitutionalSubmission_whenThereIsNoInstitutionalNumber(String insurer, String number)
            throws Exception {
        edit("O");
        patient.setHcType("");
        field("insurerCode", "IN");
        claim.setOinInsurerCode(insurer);
        claim.setOinRegistrationNo(number);
        try (var histories = Mockito.mockConstruction(BillingHistoryDAO.class)) {
            submit();
            assertRefused(400, "billing.billingCorrection.alert.institutionalNumber");
            assertThat(archivesUsed(histories)).isEmpty();
        }
        assertThat(claim.getBillingstatus()).isEqualTo("R");
        assertThat(claim.getOinInsurerCode()).isEqualTo(insurer);
        assertThat(claim.getOinRegistrationNo()).isEqualTo(number);
    }

    @Test
    void shouldFlushChangesBeforeArchiving_whenSavingBillWithoutAdjustment() throws Exception {
        edit("O");
        try (var histories = Mockito.mockConstruction(BillingHistoryDAO.class)) {
            submit();
            assertSaved();
            BillingHistoryDAO archive = archivesUsed(histories).getFirst();
            var order = Mockito.inOrder(mockBillingDao, archive);
            order.verify(mockBillingDao).flush();
            order.verify(archive).createBillingHistoryArchive("41");
        }
    }

    @Test
    void shouldFlushChangesBeforeArchiving_whenSavingBillWithAdjustment() throws Exception {
        edit("");
        field("adjAmount", "12.50");
        field("adjType", "0");
        when(mockBillingDao.findByBillingMasterNo(41)).thenReturn(List.<Object[]>of(new Object[] {claim, invoice}));
        when(mockBillingHistoryDao.getTotalPaidFromHistory(41, false)).thenReturn(12.5);
        try (var histories = Mockito.mockConstruction(BillingHistoryDAO.class)) {
            submit();
            assertSaved();
            BillingHistoryDAO archive = archivesUsed(histories).getFirst();
            var order = Mockito.inOrder(mockBillingDao, archive);
            order.verify(mockBillingDao).flush();
            order.verify(archive).createBillingHistoryArchive("41", 12.5, MSPReconcile.PAYTYPE_IA);
        }
    }

    @Test
    void shouldFlushChangesBeforeArchiving_whenResubmittingSelectedBill() throws Exception {
        editFromBillStatus("R");
        try (var histories = Mockito.mockConstruction(BillingHistoryDAO.class);
             var _ = Mockito.mockConstruction(MSPBillingNote.class);
             var _ = Mockito.mockConstruction(BillingNote.class)) {
            send();
            assertBackOnBillStatus();
            BillingHistoryDAO archive = archivesUsed(histories).getFirst();
            var order = Mockito.inOrder(mockBillingDao, archive);
            order.verify(mockBillingDao).flush();
            order.verify(archive).createBillingHistoryArchive("41");
        }
    }
}
