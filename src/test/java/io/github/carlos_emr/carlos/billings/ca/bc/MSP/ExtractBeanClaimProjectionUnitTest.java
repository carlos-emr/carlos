/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.billings.ca.bc.MSP;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.Date;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import io.github.carlos_emr.carlos.billing.CA.BC.dao.BillingNoteDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.LogTeleplanTxDao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.BillingNotes;
import io.github.carlos_emr.carlos.billing.CA.BC.model.Wcb;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BcBillingRows.ExtractBillRow;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BcBillingRows.ExtractClaimRow;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.DateRange;

/**
 * The legacy group Teleplan export ({@code NEW_BC_TELEPLAN=no}) formats each C02 claim record from a
 * column projection, not from the {@link Billingmaster} entity. A column the projection does not load
 * goes out blank without any error, as the claim comment (P58) did. These tests build the record through
 * the projection path and compare it, field for field, with the record the entity produces.
 */
@Tag("unit")
@Tag("billing")
@DisplayName("Legacy Teleplan export claim projection")
class ExtractBeanClaimProjectionUnitTest extends CarlosUnitTestBase {
    private static final int INVOICE = 41;
    /** Zero-based offset and width of P58, after P00 to P56 (147 characters). */
    private static final int P58_OFFSET = 147;
    private static final int P58_WIDTH = 20;

    private BillingmasterDAO masters;
    private LogTeleplanTxDao logs;
    private BillingServiceDao services;

    @BeforeEach
    void registerExtractDaos() {
        logs = createAndRegisterMock(LogTeleplanTxDao.class);
        createAndRegisterMock(BillingDao.class);
        // The C02 checker validates the service location against the configured visit types.
        services = createAndRegisterMock(BillingServiceDao.class);
        when(services.findVisitTypes()).thenReturn(List.of("A", "O"));
        masters = createAndRegisterMock(BillingmasterDAO.class);
        when(masters.hasBcExtractInvoices()).thenReturn(true);
        when(masters.findBcExtractBills(eq("91234"), any(), any()))
                .thenReturn(List.of(new ExtractBillRow(INVOICE, "FAKE,PATIENT", "MSP")));
    }

    /** One claim with a different, recognisable value in every column the C02 record uses. */
    private static ExtractClaimRow claim(String claimComment) {
        return claim(claimComment, "0");
    }

    private static ExtractClaimRow claim(String claimComment, String correspondence) {
        return claim(claimComment, correspondence, 7654321, "00100", "2");
    }

    private static ExtractClaimRow claim(String claimComment, String correspondence, int folio, String fee, String units) {
        return new ExtractClaimRow("123.45", folio, "9876543210", "20261015", fee, "250", "401", "4660",
                "C02", "T1234", "81234", "91234", "FAPA", "66", units, "07", "LT", "E", "09", "0", "17", "D", "A",
                "1", "11111", "2", "22222", "0815", "0830", "0915", "19700131", correspondence, claimComment, "Y", "12345678",
                "00000000000000000042", "33333", "44444", "AB", "000123456789", "19600229", "FAKEFIRST", "M",
                "FAKESURNAME", "F", "1 FAKE STREET", "UNIT 2", "FAKETOWN", "ALBERTA", "T2T2T2");
    }

    /** The same claim as the entity the export formatted before it read a projection. */
    private static Billingmaster entity(String claimComment) {
        Billingmaster bm = new Billingmaster();
        bm.setBillingNo(INVOICE);
        bm.setBillAmount("123.45");
        bm.setBillingmasterNo(7654321);
        bm.setPhn("9876543210");
        bm.setServiceDate("20261015");
        bm.setBillingCode("00100");
        bm.setDxCode1("250");
        bm.setDxCode2("401");
        bm.setDxCode3("4660");
        bm.setClaimcode("C02");
        bm.setDatacenter("T1234");
        bm.setPayeeNo("81234");
        bm.setPractitionerNo("91234");
        bm.setNameVerify("FAPA");
        bm.setDependentNum("66");
        bm.setBillingUnit("2");
        bm.setClarificationCode("07");
        bm.setAnatomicalArea("LT");
        bm.setAfterHour("E");
        bm.setNewProgram("09");
        bm.setPaymentMode("0");
        bm.setServiceToDay("17");
        bm.setSubmissionCode("D");
        bm.setServiceLocation("A");
        bm.setReferralFlag1("1");
        bm.setReferralNo1("11111");
        bm.setReferralFlag2("2");
        bm.setReferralNo2("22222");
        bm.setTimeCall("0815");
        bm.setServiceStartTime("0830");
        bm.setServiceEndTime("0915");
        bm.setBirthDate("19700131");
        bm.setCorrespondenceCode("0");
        bm.setClaimComment(claimComment);
        bm.setMvaClaimCode("Y");
        bm.setIcbcClaimNo("12345678");
        bm.setOriginalClaim("00000000000000000042");
        bm.setFacilityNo("33333");
        bm.setFacilitySubNo("44444");
        bm.setOinInsurerCode("AB");
        bm.setOinRegistrationNo("000123456789");
        bm.setOinBirthdate("19600229");
        bm.setOinFirstName("FAKEFIRST");
        bm.setOinSecondName("M");
        bm.setOinSurname("FAKESURNAME");
        bm.setOinSexCode("F");
        bm.setOinAddress("1 FAKE STREET");
        bm.setOinAddress2("UNIT 2");
        bm.setOinAddress3("FAKETOWN");
        bm.setOinAddress4("ALBERTA");
        bm.setOinPostalcode("T2T2T2");
        return bm;
    }

    private static ExtractBean preview() {
        ExtractBean bean = new ExtractBean();
        bean.seteFlag("0");
        bean.setVSFlag(1);
        bean.setProviderNo("91234");
        return bean;
    }

    @Test
    void shouldOmitAnUnlinkedNote_whenTheClaimOrCorrespondenceCodeIsAbsent() {
        ExtractBean bean = preview();
        assertThat(bean.hasNoteRecord(null)).isFalse();
        assertThat(bean.hasNoteRecord(new Billingmaster())).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"N", "B"})
    void shouldAttachTheProjectedNote_whenCorrespondenceRequiresIt(String correspondence) {
        when(masters.findBcExtractClaims(INVOICE)).thenReturn(List.of(claim("", correspondence)));
        BillingNotes note = new BillingNotes();
        note.setNote("NOTE FOR MSP");
        when(createAndRegisterMock(BillingNoteDao.class).findSingleNote(7654321, 1)).thenReturn(note);
        ExtractBean bean = preview();
        bean.dbQuery();

        String[] records = bean.getValue().substring(1).split("\r\n");
        assertThat(records).hasSize(2);
        assertThat(records[0]).hasSize(424).startsWith("C02T1234");
        assertThat(records[0].substring(146, 147)).isEqualTo(correspondence);
        assertThat(records[1]).isEqualTo("N01T123400000018123491234ANOTE FOR MSP" + " ".repeat(388) + "\r");
        assertThat(bean.getOhipRecord()).isEqualTo("1");
        assertThat(bean.getMasterIdsToMark()).isEmpty();
    }

    @Test
    void shouldApplyTheRequestedInvoicePeriod_whenPreviewingClaims() {
        ExtractBean bean = preview();
        bean.setDateRange(new DateRange(Date.valueOf("2026-10-01"), Date.valueOf("2026-10-31")));
        bean.dbQuery();
        verify(masters).findBcExtractBills("91234", " AND billing_date >= ? AND billing_date <= ?",
                new String[]{"2026-10-01", "2026-10-31"});

        ExtractBean unbounded = preview();
        unbounded.setDateRange(new DateRange(null, null));
        unbounded.dbQuery();
        verify(masters).findBcExtractBills("91234", "", new String[0]);
    }

    @Test
    void shouldRefusePublication_whenNoTransactionCanRollBackClaimChanges() {
        ExtractBean bean = preview();
        bean.seteFlag("1");
        assertThatThrownBy(bean::dbQuery).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("transaction is required");
    }

    @Test
    void shouldLeaveAnInvoiceOpen_whenNoClaimIsExportable() {
        ExtractBean bean = preview();
        bean.seteFlag("1");
        try (var transaction = mockStatic(TransactionSynchronizationManager.class)) {
            transaction.when(TransactionSynchronizationManager::isActualTransactionActive).thenReturn(true);
            bean.dbQuery();
        }
        assertThat(bean.getBillIdsToMark()).isEmpty();
        assertThat(bean.getMasterIdsToMark()).isEmpty();
        assertThat(bean.getValue()).isEmpty();
    }

    @Test
    void shouldReportAndOmitATruncatedRecord_whenTheFormatterReturnsAnIncompleteClaim() {
        when(masters.findBcExtractClaims(INVOICE)).thenReturn(List.of(claim("")));
        ExtractBean bean = spy(preview());
        doReturn("C02").when(bean).getClaimDetailRecord(any(), any());
        bean.dbQuery();

        assertThat(bean.getHtmlCode()).contains("Claim cannot be exported", "7654321");
        assertThat(bean.getValue()).isEmpty();
        assertThat(bean.getTotalAmount()).isEqualTo("0.00");
    }

    @Test
    void shouldReportAnUnmatchedForm_whenTheWcbClaimIsMissing() {
        when(masters.findBcExtractBills(eq("91234"), any(), any()))
                .thenReturn(List.of(new ExtractBillRow(INVOICE, "FAKE,PATIENT", "WCB")));
        Wcb form = new Wcb();
        form.setId(12);
        when(services.findOpenWcbFormsByBillingId(INVOICE)).thenReturn(List.of(form));
        ExtractBean bean = preview();
        bean.dbQuery();

        assertThat(bean.getHtmlCode()).contains("WCB invoice 41", "cannot be exported");
        assertThat(bean.getValue()).isEmpty();
    }

    /** The one C02 record the simulation builds for the invoice, without its line terminators. */
    private String exportedRecord(ExtractClaimRow claim) {
        when(masters.findBcExtractClaims(INVOICE)).thenReturn(List.of(claim));
        ExtractBean bean = preview();
        bean.dbQuery();

        String value = bean.getValue();
        assertThat(value).startsWith("\n").endsWith("\r");
        return value.substring(1, value.length() - 1);
    }

    @Test
    @DisplayName("should write the claim comment in P58 of a record built from the projection")
    void shouldCarryClaimCommentInP58_whenRecordIsBuiltFromTheProjection() {
        String record = exportedRecord(claim("FAKE COMMENT 123"));

        assertThat(record).hasSize(424);
        assertThat(record.substring(P58_OFFSET, P58_OFFSET + P58_WIDTH)).isEqualTo("FAKE COMMENT 123    ");
        // Its neighbours are where they were: correspondence code (P56) before, MVA code (P60) after.
        assertThat(record.charAt(P58_OFFSET - 1)).isEqualTo('0');
        assertThat(record.charAt(P58_OFFSET + P58_WIDTH)).isEqualTo('Y');
    }

    @Test
    @DisplayName("should build the same record from the projection as from the claim entity, field for field")
    void shouldMatchTheEntityRecord_forEveryFieldOfTheClaim() {
        String fromProjection = exportedRecord(claim("FAKE COMMENT 123"));
        String fromEntity = new ExtractBean().getClaimDetailRecord(entity("FAKE COMMENT 123"), "1");

        assertThat(fromEntity).hasSize(424);
        assertThat(fromProjection).isEqualTo(fromEntity);
        assertThat(fromProjection.substring(8, 15)).isEqualTo("0000001");
    }

    @Test
    @DisplayName("should keep the record length for a missing, short or over-long comment")
    void shouldKeepRecordLength_whateverTheCommentLength() {
        String none = exportedRecord(claim(null));
        assertThat(none).hasSize(424);
        assertThat(none.substring(P58_OFFSET, P58_OFFSET + P58_WIDTH)).isEqualTo(" ".repeat(20));

        String exact = exportedRecord(claim("12345678901234567890"));
        assertThat(exact).hasSize(424);
        assertThat(exact.substring(P58_OFFSET, P58_OFFSET + P58_WIDTH)).isEqualTo("12345678901234567890");

        // The entity path cut an over-long comment to the field width; the projection path does the same.
        String tooLong = exportedRecord(claim("12345678901234567890-OVERFLOW"));
        assertThat(tooLong).isEqualTo(
                new ExtractBean().getClaimDetailRecord(entity("12345678901234567890-OVERFLOW"), "1"));
        assertThat(tooLong).hasSize(424);
        assertThat(tooLong.substring(P58_OFFSET, P58_OFFSET + P58_WIDTH)).isEqualTo("12345678901234567890");
        assertThat(tooLong.charAt(P58_OFFSET + P58_WIDTH)).isEqualTo('Y');
    }

    @Test
    void shouldUseTheDefaultLocationsOnlyWhenTheVisitTableIsEmpty_forP40() {
        CheckBillingData edits = new CheckBillingData();
        when(services.findVisitTypes()).thenReturn(List.of("O"));
        assertThat(edits.checkSrvLocation("O")).isEmpty();
        assertThat(edits.checkSrvLocation("E")).contains("C02:P40");
        when(services.findVisitTypes()).thenReturn(List.of());
        assertThat(edits.checkSrvLocation("E")).isEmpty();
        assertThat(edits.checkSrvLocation("Q")).contains("C02:P40");
        assertThat(edits.checkSrvLocation(null)).contains("C02:P40");
    }

    @Test
    void shouldKeepTheConfiguredHeaderAndLeaveThePreviewEmpty_whenThereAreNoBills() {
        when(masters.hasBcExtractInvoices()).thenReturn(false);
        ExtractBean bean = preview();
        bean.setOscarHome("test");
        bean.setOhipCenter("A1234");
        bean.setOhipVer("V1.1");
        bean.dbQuery();
        assertThat(bean.getOhipCenter()).isEqualTo("A1234");
        assertThat(bean.getOhipVer()).isEqualTo("V1.1");
        assertThat(bean.getHtmlValue()).isEmpty();
        assertThat(bean.getValue()).isNull();
        assertThat(bean.getInvNo()).isNull();
        assertThat(bean.getTotalAmount()).isEqualTo("0.00");
    }

    @Test
    void shouldLeaveMissingLogsAlone_whenAnExportLogRowIsAbsent() {
        ExtractBean bean = preview();
        bean.seteFlag("1");
        bean.setLog("42", "TEST");
        verify(logs).find(42);
        org.mockito.Mockito.verifyNoMoreInteractions(logs);
    }

    @Test
    void shouldUseLocalCoverage_whenTheInsurerIsAbsent() {
        Billingmaster row = org.mockito.Mockito.mock(Billingmaster.class);
        when(row.getOinInsurerCode()).thenReturn(null, " ", "AB");
        ExtractBean bean = preview();
        assertThat(bean.isMSPInsurer(row)).isTrue();
        assertThat(bean.isMSPInsurer(row)).isTrue();
        assertThat(bean.isMSPInsurer(row)).isFalse();
    }

    @Test
    void shouldReadOnlyIcbcDetails_whenAnUnsupportedBillFollowsAnIcbcBill() {
        when(masters.findBcExtractBills(eq("91234"), any(), any())).thenReturn(List.of(
                new ExtractBillRow(INVOICE, "TEST", "ICBC"), new ExtractBillRow(42, "TEST", "OTHER")));
        when(masters.findBcExtractClaims(INVOICE)).thenReturn(List.of(claim("")));
        ExtractBean bean = preview();
        bean.dbQuery();
        assertThat(bean.getValue()).startsWith("\nC02").hasSize(426);
        assertThat(bean.getTotalAmount()).isEqualTo("123.45");
        assertThat(bean.getOhipRecord()).isEqualTo("1");
        assertThat(bean.getOhipReciprocal()).isEmpty();
        org.mockito.Mockito.verify(masters, org.mockito.Mockito.never()).findBcExtractClaims(42);
    }

    private void stubWorkSafeInvoice(int folio, String units, int formNeeded) {
        when(masters.findBcExtractBills(eq("91234"), any(), any()))
                .thenReturn(List.of(new ExtractBillRow(INVOICE, "TEST", "WCB")));
        Wcb form = new Wcb();
        form.setId(12);
        form.setFeeItem("19937");
        form.setFormNeeded(formNeeded);
        form.setReportType("P");
        form.setProblem("TEST PROBLEM");
        form.setClinicInfo("A".repeat(400) + "CONTINUATION");
        form.setPhn("9012372173");
        when(services.findOpenWcbFormsByBillingId(INVOICE)).thenReturn(List.of(form));
        when(masters.findBcPendingExtractClaims(INVOICE)).thenReturn(List.of(claim("", "0", folio, "19937", units)));
    }

    private ExtractBean workSafePreview(int folio, String units, int formNeeded) {
        stubWorkSafeInvoice(folio, units, formNeeded);
        ExtractBean bean = preview();
        bean.dbQuery();
        return bean;
    }

    @Test
    void shouldOmitAnOversizedFolio_whenPreviewingAWorkSafeForm() {
        ExtractBean bean = workSafePreview(10_000_001, "1", 1);
        assertThat(bean.getValue()).isEmpty();
        assertThat(bean.getHtmlCode()).contains("WCB invoice 41", "cannot be exported");
        assertThat(bean.getTotalAmount()).isEqualTo("0.00");
    }

    @Test
    void shouldProjectAllWorkSafeNotePairs_whenTheLinkedFormIsRequired() {
        ExtractBean bean = workSafePreview(7654321, "2.1", 1);
        assertThat(bean.getTotalAmount()).isEqualTo("123.45");
        assertThat(bean.getInvNo()).isEqualTo("41");
        assertThat(bean.getOhipRecord()).isEqualTo("1");
        String[] lines = (bean.getValue().substring(1) + "\n").split("\r\n");
        assertThat(lines).hasSize(8);
        assertThat(lines[0].substring(41, 44)).isEqualTo("003");
        for (int i = 2; i < lines.length; i += 2) {
            assertThat(lines[i].substring(41, 44)).isEqualTo("001");
        }
        TeleplanInboundSpecUnitTest.assertWorkSafePairs(lines, 0, "19937", "7654321");
    }

    @Test
    void shouldKeepOneUnit_whenALegacyWorkSafeFormHasNoClaimQuantity() {
        Wcb form = new Wcb();
        form.setBillingNo(INVOICE);
        form.setFeeItem("19937");
        form.setBillAmount("12.34");
        form.setPhn("9012372173");
        when(services.findOpenWcbFormsByBillingId(INVOICE)).thenReturn(List.of(form));

        WcbSb formOnly = new WcbSb(String.valueOf(INVOICE));
        assertThat(formOnly.Line1("1").substring(41, 44)).isEqualTo("001");
        assertThat(formOnly.Line9("2").substring(41, 44)).isEqualTo("001");
    }

    @Test
    void shouldUseTheSavedUnits_whenNoWorkSafeNotesAreRequired() {
        String record = workSafePreview(7654321, "3", 0).getValue().stripLeading();
        assertThat(record).startsWith("C02").doesNotContain("N01");
        assertThat(record.substring(41, 44)).isEqualTo("003");
    }

    @ParameterizedTest
    @ValueSource(strings = {"bad", "0", "1000", "999.1"})
    void shouldOmitTheClaimAndNotes_whenWorkSafeUnitsAreInvalid(String units) {
        ExtractBean bean = workSafePreview(7654321, units, 1);
        assertThat(bean.getValue()).isEmpty();
        assertThat(bean.getHtmlCode()).contains("WCB invoice 41", "cannot be exported");
        assertThat(bean.getTotalAmount()).isEqualTo("0.00");
    }

    @Test
    void shouldStopBeforeMarkingTheInvoiceBilled_whenWorkSafeUnitsOverflow() {
        stubWorkSafeInvoice(7654321, "1000", 1);
        ExtractBean bean = preview();
        bean.seteFlag("1");
        try (var transaction = mockStatic(TransactionSynchronizationManager.class)) {
            transaction.when(TransactionSynchronizationManager::isActualTransactionActive).thenReturn(true);
            assertThatThrownBy(bean::dbQuery).isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("billing units");
        }
        assertThat(bean.getBillIdsToMark()).isEmpty();
        assertThat(bean.getMasterIdsToMark()).isEmpty();
        assertThat(bean.getValue()).isEmpty();
    }
}
