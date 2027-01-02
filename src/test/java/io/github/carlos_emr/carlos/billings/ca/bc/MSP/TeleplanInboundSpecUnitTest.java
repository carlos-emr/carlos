/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.billings.ca.bc.MSP;

import static java.nio.charset.StandardCharsets.US_ASCII;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.ResultSet;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.billing.CA.BC.dao.BillingNoteDao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.BillingNotes;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.service.TeleplanExportErrors;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import io.github.carlos_emr.carlos.entities.WCB;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.providers.data.ProviderData;
import io.github.carlos_emr.carlos.test.mocks.MockInvocationReleaseExtension;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * BC Teleplan 4.8 (June 2022), §§2.2 and 2.4–2.6. Positions are one-based, summed from
 * the published field widths. The writer is checked against the same external layout.
 * All data is fictional or from the Ministry's worked examples.
 *
 * @see <a href="https://www2.gov.bc.ca/assets/gov/health/practitioner-pro/medical-services-plan/teleplan_specifications_version_48_-_full_manual.pdf">BC Teleplan record specifications</a>
 */
@Tag("unit")
@Tag("billing")
@DisplayName("Teleplan 4.8 inbound records to MSP")
@ExtendWith(MockInvocationReleaseExtension.class)
class TeleplanInboundSpecUnitTest extends CarlosUnitTestBase {

    private BillingmasterDAO masters;
    private PropertyDao properties;

    @BeforeEach
    void registerDaos() {
        masters = createAndRegisterMock(BillingmasterDAO.class);
        properties = createAndRegisterMock(PropertyDao.class);
    }

    private static Billingmaster claim() {
        Billingmaster bill = new Billingmaster();
        bill.setBillingNo(41);
        bill.setBillingmasterNo(123);
        bill.setBillingstatus("O");
        bill.setClaimcode("C02");
        bill.setDatacenter("A1234");
        bill.setPayeeNo("81234");
        bill.setPractitionerNo("91234");
        bill.setPhn("9012372173"); // §1.14.2
        bill.setNameVerify("ABTE");
        bill.setDependentNum("00");
        bill.setBillingUnit("2");
        bill.setAfterHour("E");
        bill.setBillingCode("100");
        bill.setBillAmount("234.67"); // §2.4.1 P27
        bill.setServiceDate("20260421");
        bill.setSubmissionCode("0");
        bill.setDxCode1("010");
        bill.setDxCode2("V104");
        bill.setDxCode3("10251");
        bill.setServiceLocation("E");
        bill.setReferralFlag1("B");
        bill.setReferralNo1("12345");
        bill.setReferralFlag2("T");
        bill.setReferralNo2("54321");
        bill.setTimeCall("1815");
        bill.setServiceStartTime("1830");
        bill.setServiceEndTime("1910");
        bill.setBirthDate("20000229");
        bill.setCorrespondenceCode("0");
        bill.setMvaClaimCode("N");
        bill.setOinInsurerCode("");
        bill.setOinBirthdate("");
        bill.setOinSexCode("");
        return bill;
    }

    private static String format(Billingmaster bill) {
        return new TeleplanFileWriter(mock(BillingmasterDAO.class), null, mock(BillingDao.class),
                mock(BillingNoteDao.class), mock(BillingServiceDao.class), mock(PropertyDao.class))
                .getClaimDetailRecord(bill, "42");
    }

    private static void field(String record, String id, int start, String expected) {
        int end = start - 1 + expected.length();
        assertThat(record.substring(start - 1, end))
                .as("%s, positions %d–%d", id, start, end).isEqualTo(expected);
    }

    @Test
    void shouldPlaceEachBasicField_atTheSpecifiedC02Positions() {
        Billingmaster bill = claim();
        bill.setClaimComment("FOLLOW UP");
        bill.setMvaClaimCode("Y");
        bill.setIcbcClaimNo("L1005213"); // §1.14.5.1
        bill.setOriginalClaim("A1234123456720070628");
        bill.setFacilityNo("15243");
        bill.setFacilitySubNo("96182");

        String line = format(bill);

        assertThat(US_ASCII.newEncoder().canEncode(line)).isTrue();
        assertThat(line.length()).isIn(264, 424);
        field(line, "P00–P08", 1, "C02A123400000428123491234");
        field(line, "P14–P18", 26, "9012372173ABTE00");
        field(line, "P20", 42, "002");
        field(line, "P22–P25", 45, "00  E00");
        field(line, "P26", 52, "00100");
        field(line, "P27", 57, "0023467");
        field(line, "P28–P35", 64, "020260421000 ");
        field(line, "P36–P38", 77, "010  V104 10251");
        field(line, "P39", 92, " ".repeat(15));
        field(line, "P40–P46", 107, "EB12345T54321");
        field(line, "P47–P50", 120, "181518301910");
        field(line, "P52–P56", 132, "2000022900001230");
        field(line, "P58", 148, "FOLLOW UP" + " ".repeat(11));
        field(line, "P60–P62", 168, "YL1005213");
        field(line, "P64", 177, "A1234123456720070628");
        field(line, "P70–P72", 197, "1524396182");
        field(line, "P80", 207, " ".repeat(58));
    }

    @Test
    void shouldOmitOrBlankFillTheExtension_forRegularMspClaims() {
        // §2.4.1, p. 61 permits stopping after P80 or blank-filling all of P100–P122.
        Billingmaster bill = claim();
        bill.setOinSurname("STALE"); // A previous insurer's details must not leak into an MSP claim.
        String line = format(bill);
        assertThat(line.substring(264)).as("unused C02 P100–P122").isIn("", " ".repeat(160));
    }

    @Test
    void shouldWriteTheCompleteInsurerExtension_forReciprocalClaims() {
        Billingmaster bill = claim();
        bill.setPhn("");
        bill.setNameVerify("0000");
        bill.setOinInsurerCode("AB");
        bill.setOinRegistrationNo("12345678");
        bill.setOinBirthdate("20000229");
        bill.setOinFirstName("ALICE");
        bill.setOinSecondName("B");
        bill.setOinSurname("TEST");
        bill.setOinSexCode("F");
        bill.setOinAddress("1 TEST ST");
        bill.setOinAddress2("UNIT 2");
        bill.setOinAddress3("TEST CITY");
        bill.setOinAddress4("ALBERTA");
        bill.setOinPostalcode("T2T2T2");

        String line = format(bill);

        assertThat(line).hasSize(424);
        field(line, "P14–P18", 26, "0".repeat(16));
        field(line, "P100–P104", 265, "AB00001234567820000229");
        field(line, "P106–P112", 287, "ALICE       BTEST              F");
        field(line, "P114", 319, "1 TEST ST" + " ".repeat(16));
        field(line, "P116", 344, "UNIT 2" + " ".repeat(19));
        field(line, "P118", 369, "TEST CITY" + " ".repeat(16));
        field(line, "P120", 394, "ALBERTA" + " ".repeat(18));
        field(line, "P122", 419, "T2T2T2");
    }

    /** P122 has six characters in the format ANANAN and stays blank for an address outside Canada. */
    @ParameterizedTest(name = "[{0}] is sent as [{1}]")
    @CsvSource({"S4P 3Y2,S4P3Y2", "s4p 3y2,S4P3Y2", "S4P-3Y2,S4P3Y2", "' S4P3Y2 ',S4P3Y2", "S4P3Y2,S4P3Y2",
            "90210-1234,'      '", "90210,'      '", "S4P 3Y,'      '", "'','      '", ",'      '"})
    void shouldSendTheWholePostalCodeWithoutItsSpace_forReciprocalClaims(String stored, String sent) {
        Billingmaster bill = claim();
        bill.setOinInsurerCode("SK");
        bill.setOinRegistrationNo("123456789");
        bill.setOinPostalcode(stored);

        String line = format(bill);

        assertThat(line).hasSize(424);
        field(line, "P122", 419, sent);
    }

    @Test
    void shouldKeepThePostalCodeAtByte419_whenAReciprocalNameHasAccents(@TempDir Path directory) throws Exception {
        var row = claim();
        row.setOinInsurerCode("AB");
        row.setOinRegistrationNo("12345678");
        row.setOinFirstName("RENÉE");
        row.setOinSurname("TEST");
        row.setOinAddress("12 RUE DE L'E\u0301COLE");
        row.setOinPostalcode("T2T2T2");
        row.setCorrespondenceCode("N");
        var note = new BillingNotes();
        note.setNote("CAFÉ");
        when(createAndRegisterMock(BillingNoteDao.class).lockSingleNote(123, 1)).thenReturn(note);

        Path output = directory.resolve("reciprocal.msp");
        submission(false, row).writeFile(output.toFile());

        // Decode the saved bytes strictly so UTF-8 multi-byte characters cannot hide a shifted column.
        var lines = Files.readAllLines(output, US_ASCII);
        assertThat(lines).hasSize(3);
        assertThat(lines.get(1)).hasSize(424);
        field(lines.get(1), "P106", 287, "RENEE       ");
        field(lines.get(1), "P114", 319, "12 RUE DE L'ECOLE");
        field(lines.get(1), "P122", 419, "T2T2T2");
        assertThat(lines.get(2)).hasSize(426).contains("CAFE");
        assertThat(row.getOinFirstName()).isEqualTo("RENÉE");
    }

    @Test
    void shouldSkipAnUnencodableNoteAndItsClaimTogether_onlyInPreview() throws Exception {
        var invalid = claim();
        invalid.setCorrespondenceCode("N");
        var note = new BillingNotes();
        note.setNote("Unsupported \u2265");
        var notes = createAndRegisterMock(BillingNoteDao.class);
        when(notes.findSingleNote(123, 1)).thenReturn(note);
        when(notes.lockSingleNote(123, 1)).thenReturn(note);
        var valid = claim();
        valid.setBillingmasterNo(124);
        var preview = submission(true, invalid, valid);
        assertThat(preview.getHtmlFile()).contains("billingmaster_no=123", "printable ASCII");
        assertThat(preview.getMspFile()).containsOnlyOnce("C02").contains("C02A12349999999", "0000124")
                .doesNotContain("N01", "0000123");
        assertThatThrownBy(() -> submission(false, invalid, valid)).hasMessageContaining("printable ASCII");
    }

    /** The row of such a claim stands under the claim before it, where that claim's own errors would stand too. */
    @Test
    void shouldNameTheClaimAndItsPatient_whenTheSimulationLeavesItOut() throws Exception {
        var valid = claim();
        valid.setBillingmasterNo(122);
        var invalid = claim();
        invalid.setIcbcClaimNo("L1005214");
        String report = submissionFor("ICBC", null, true, valid, invalid).getHtmlFile();
        assertThat(report).contains("Invoice 41 \u2014 Local ID 0000123 \u2014 TEST,ALICE \u2014 not in the file: "
                + TeleplanExportErrors.INVALID_ICBC_NUMBER + "</a>");
        assertThat(report.indexOf("not in the file")).isGreaterThan(report.indexOf("billingmaster_no=0000122"));

        var workSafe = workSafeClaim("19937", "1", 123, "12.345");
        assertThat(compensation(workSafe, true).getHtmlFile()).contains("Invoice 41 \u2014 Local ID 0000123 \u2014 "
                + "TEST,ALICE \u2014 not in the file: Teleplan claim amount must use whole cents</a>");
    }

    @Test
    void shouldKeepAllWorkSafeClaimsFixedWidth_whenAWorkerNameHasAccents() throws Exception {
        var fixture = workSafeClaim("19937", "1", 123, "12.34");
        fixture.worker().setFirstName("RENÉE");
        var batch = compensation(fixture, false);
        assertThat(batch.getMspFile().lines().filter(line -> line.startsWith("C02"))).hasSize(4).allSatisfy(line -> {
            assertThat(line.getBytes(java.nio.charset.StandardCharsets.UTF_8)).hasSize(424);
            field(line, "P106", 287, "RENEE       ");
        });
        fixture.worker().setFirstName("李");
        var preview = compensation(fixture, true);
        assertThat(preview.getMspFile()).doesNotContain("C02", "N01");
        assertThat(preview.getHtmlFile()).contains("billing_no=0000123", "printable ASCII");
        assertThatThrownBy(() -> compensation(fixture, false)).hasMessageContaining("printable ASCII");
    }

    @Test
    void shouldSendThePlainApostrophe_whenAWorkerNameHasATypographicOne() throws Exception {
        var fixture = workSafeClaim("19937", "1", 123, "12.34");
        fixture.worker().setLastName("O\u2019FAKE");
        assertThat(compensation(fixture, false).getMspFile().lines().filter(line -> line.startsWith("C02"))).hasSize(4)
                .allSatisfy(line -> field(line, "P110", 300, "O'FAKE            "));
    }

    @Test
    void shouldZeroBcIdentification_whenAnOtherInsurerClaimStillHasLocalIdentifiers() {
        // §2.4.1 P14, P16 and P18 override the patient's local identifiers for other insurers.
        for (String insurer : List.of("NU", "IN")) {
            Billingmaster bill = claim();
            bill.setDependentNum("66");
            bill.setOinInsurerCode(insurer);
            bill.setOinRegistrationNo("12345678");
            String line = format(bill);
            field(line, "P14–P18 " + insurer, 26, "0".repeat(16));
            field(line, "P100–P102", 265, insurer + "000012345678");
        }
    }

    @Test
    void shouldSendTheDigitsOnly_whenASavedRegistrationEndsInPartOfTheWordNull() {
        // Bills saved for a patient whose card had no version hold "null" after the number, cut to twelve
        // characters. §2.4.1 P102 takes twelve digits, zero filled on the left.
        for (String saved : List.of("12345678null", "123456789nul", "1234567890nu", "12345678901n")) {
            Billingmaster bill = claim();
            bill.setOinInsurerCode("AB");
            bill.setOinRegistrationNo(saved);
            String digits = saved.replaceAll("[a-z]", "");
            field(format(bill), "P102", 267, "0".repeat(12 - digits.length()) + digits);
            assertThat(TeleplanClaimFields.reportHealthNumber(bill)).isEqualTo(digits);
        }
        Billingmaster payPatient = claim();
        payPatient.setOinInsurerCode("PP");
        payPatient.setOinRegistrationNo("9012372173nu");
        field(format(payPatient), "P102", 267, "901237217300");
        // Quebec's numbers start with letters and are sent as they are.
        Billingmaster quebec = claim();
        quebec.setOinInsurerCode("QC");
        quebec.setOinRegistrationNo("NULL12345678");
        field(format(quebec), "P102", 267, "NULL12345678");
    }

    @ParameterizedTest
    @ValueSource(strings = {"N1234567", "D1234567", "H1234567", "M1234567", "T1234567", "n1234567"})
    void shouldSendTheLetterAndDigitsOnly_whenASavedNorthwestTerritoriesNumberEndsInNull(String number) {
        // The number is one letter and seven digits, so the whole word fits the twelve characters after it.
        Billingmaster bill = claim();
        bill.setOinInsurerCode("NT");
        for (String saved : List.of(number + "null", number)) {
            bill.setOinRegistrationNo(saved);
            field(format(bill), "P100–P102", 265, "NT0000" + number);
            assertThat(TeleplanClaimFields.reportHealthNumber(bill)).isEqualTo(number);
        }
    }

    @Test
    void shouldUseTheBcPhnAndSuffix_whenFormattingPayPatientOrWorkSafe() {
        // §2.4.1 P102. A BC resident's reprocessed claim can have a blank registration.
        for (String insurer : List.of("PP", "WC")) {
            Billingmaster bill = claim();
            bill.setOinInsurerCode(insurer);
            for (String registration : List.of("", "9012372173", "901237217300")) {
                bill.setOinRegistrationNo(registration);
                String line = format(bill);
                field(line, "P14–P18", 26, "0".repeat(16));
                field(line, "P100–P102", 265, insurer + "901237217300");
            }
            bill.setPhn("");
            bill.setDependentNum("");
            bill.setOinRegistrationNo("9012372173");
            field(format(bill), "P102", 267, "901237217300");
        }
        Billingmaster newborn = claim();
        newborn.setOinInsurerCode("PP");
        newborn.setDependentNum("66");
        for (String registration : List.of("", "9012372173", "901237217366")) {
            newborn.setOinRegistrationNo(registration);
            field(format(newborn), "P102", 267, "901237217366");
        }
        newborn.setDependentNum("");
        field(format(newborn), "P102", 267, "901237217366");
    }

    @Test
    void shouldRejectConflictingPhns_whenBothSourcesIdentifyABcResident() {
        for (String insurer : List.of("PP", "WC")) {
            Billingmaster bill = claim();
            bill.setOinInsurerCode(insurer);
            for (String registration : List.of("9012372198", "901237219800")) {
                bill.setOinRegistrationNo(registration);
                assertThatThrownBy(() -> format(bill))
                        .isInstanceOf(IllegalArgumentException.class)
                        .hasMessage("Teleplan P102 conflicts with the claim PHN");
            }
            // The original form uses ten zeros, the reprocessing form can save nine.
            for (String placeholder : List.of("", "000000000", "0000000000")) {
                bill.setPhn(placeholder);
                field(format(bill), "P102", 267, "901237219800");
            }
        }
    }

    @Test
    void shouldRefuseInvalidOrAmbiguousBcIdentities_beforeEmittingP102() {
        for (String insurer : List.of("WC", "PP")) {
            Billingmaster bill = claim();
            bill.setOinInsurerCode(insurer);
            bill.setPhn("");
            for (String invalid : List.of("", "12345678", "009012372173", "9012372174",
                    "901237217311", "9012372173000", "901237217366")) {
                bill.setOinRegistrationNo(invalid);
                assertThatThrownBy(() -> format(bill)).as("%s %s", insurer, invalid)
                        .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("P102");
            }
            bill.setOinRegistrationNo("9012372173");
            bill.setDependentNum("99");
            assertThatThrownBy(() -> format(bill)).hasMessageContaining("P102");
        }
        Billingmaster bill = claim();
        bill.setOinInsurerCode("WC");
        bill.setDependentNum("66");
        assertThatThrownBy(() -> format(bill)).hasMessageContaining("P102");
        bill.setOinRegistrationNo("901237217366");
        assertThatThrownBy(() -> format(bill)).hasMessageContaining("P102");
    }

    @Test
    void shouldKeepMothersPhnAndDependentCode_forAnUnregisteredNewborn() {
        Billingmaster bill = claim();
        bill.setDependentNum("66");
        bill.setBirthDate("20260401");
        String line = format(bill);
        field(line, "P14–P18", 26, "9012372173ABTE66");
        field(line, "P52", 132, "20260401");
    }

    @Test
    void shouldNeverTruncateTheFolioIntoAnotherClaimsIdentifier_whenFormattingP54() {
        Billingmaster bill = claim();
        bill.setBillingmasterNo(9999999);
        field(format(bill), "P54", 140, "9999999");
        for (int invalid : List.of(-1, 10000123)) {
            bill.setBillingmasterNo(invalid);
            assertThatThrownBy(() -> format(bill)).isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("folio");
        }
    }

    @Test
    void shouldRejectSimultaneousP58AndN01Text_whenBothAreRequested() {
        Billingmaster bill = claim();
        bill.setClaimComment("SHORT COMMENT");
        for (String code : List.of("N", "B")) {
            bill.setCorrespondenceCode(code);
            assertThatThrownBy(() -> format(bill)).isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("comment");
        }
        bill.setCorrespondenceCode("C");
        field(format(bill), "P58", 148, "SHORT COMMENT       ");
    }

    @ParameterizedTest
    @CsvSource({"PP,false", "WC,false", "AB,false", "'',true", "' ',true"})
    void shouldValidateWirePatientFields_forBothC02Reports(String insurer, boolean regular) throws Exception {
        when(createAndRegisterMock(BillingServiceDao.class).findVisitTypes()).thenReturn(List.of("E"));
        Billingmaster bill = claim();
        bill.setOinInsurerCode(insurer);
        bill.setOinRegistrationNo("901237217300");
        bill.setPhn("");
        bill.setDependentNum("");
        ResultSet row = mock(ResultSet.class);
        when(row.getString("oin_insurer_code")).thenReturn(insurer);
        when(row.getString("phn")).thenReturn("");
        when(row.getString("dependent_num")).thenReturn("");
        CheckBillingData checks = new CheckBillingData();
        for (String result : List.of(checks.checkC02("123", bill), checks.checkC02("123", row))) {
            assertThat(result.contains("C02:P14")).isEqualTo(regular);
            assertThat(result.contains("C02:P18")).isEqualTo(regular);
        }
    }

    /** §2.4.1 P14 and P102. With another insurer the registration is the only number that names the patient. */
    @ParameterizedTest(name = "insurer [{0}], registration [{1}]")
    @CsvSource({"AB,'',true", "AB,,true", "AB,000000000000,true", "AB,null,true", "IN,'',true", "AB,123456789,false",
            "NT,N1234567,false", "'','',false", "PP,'',false", "WC,'',false"})
    void shouldReportAMissingRegistration_forBothC02Reports(String insurer, String registration, boolean missing)
            throws Exception {
        when(createAndRegisterMock(BillingServiceDao.class).findVisitTypes()).thenReturn(List.of("E"));
        Billingmaster bill = claim();
        bill.setOinInsurerCode(insurer);
        bill.setOinRegistrationNo(registration);
        ResultSet row = mock(ResultSet.class);
        when(row.getString("oin_insurer_code")).thenReturn(insurer);
        when(row.getString("oin_registration_no")).thenReturn(registration);
        CheckBillingData checks = new CheckBillingData();
        for (String result : List.of(checks.checkC02("123", bill), checks.checkC02("123", row))) {
            assertThat(result.contains("C02:P102")).isEqualTo(missing);
        }
    }

    /** §§1.13.2 Y9 and 1.14.4–1.14.5. L and LU are both Ministry examples. */
    @ParameterizedTest
    @CsvSource({"L1005213,true", "LU005213,true", "00000000,true", "'',true", ",true",
            "L1005214,false", "LU005214,false", "LU00521-3,false", "12345678,false",
            "A10052X3,false", "LLL05213,false", "l1005213,false", "L100521,false"})
    void shouldCheckNonzeroIcbcClaimNumbers_forBothP62ValidationPaths(String number, boolean valid) throws Exception {
        when(createAndRegisterMock(BillingServiceDao.class).findVisitTypes()).thenReturn(List.of("E"));
        Billingmaster bill = claim();
        bill.setIcbcClaimNo(number);
        ResultSet row = mock(ResultSet.class);
        when(row.getString("icbc_claim_no")).thenReturn(number);
        CheckBillingData checks = new CheckBillingData();
        for (String result : List.of(checks.checkC02("123", bill), checks.checkC02("123", row))) {
            assertThat(result.contains("C02:P62")).as("P62 validation of %s", number).isEqualTo(!valid);
        }
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "  ", "\t", "0", "00000000"})
    void shouldWriteEightZeros_whenIcbcClaimNumberIsUnused(String number) {
        Billingmaster bill = claim();
        bill.setIcbcClaimNo(number);
        assertThat(CheckBillingData.checkIcbcClaimNumber(number)).isEmpty();
        field(format(bill), "P62", 169, "00000000");
    }

    @ParameterizedTest
    @ValueSource(strings = {"L1005214", "LU00521-3", "12345678", " L1005213"})
    void shouldSkipInvalidIcbcNumbersInPreview_andRefuseTheWholeInvoiceOnExport(String number) throws Exception {
        Billingmaster invalid = claim();
        invalid.setIcbcClaimNo(number);
        invalid.setCorrespondenceCode("N");
        Billingmaster valid = claim();
        valid.setBillingmasterNo(124);
        valid.setIcbcClaimNo("LU005213");

        var preview = submissionFor("ICBC", null, true, invalid, valid);
        assertThat(preview.getHtmlFile()).contains("billingmaster_no=123", "P62").doesNotContain(number);
        assertThat(preview.getMspFile()).containsOnlyOnce("C02").contains("C02A12349999999", "LU005213")
                .doesNotContain(number, "N01");
        assertThat(preview.getNumClaims()).isOne();
        assertThatThrownBy(() -> submissionFor("ICBC", null, false, valid, invalid))
                .isInstanceOf(IllegalArgumentException.class).hasMessage(TeleplanExportErrors.INVALID_ICBC_NUMBER);
    }

    @Test
    void shouldRejectInvalidUnits_beforeFormattingP20() {
        // §1.13.2 VE/VF and §2.4.1 P20. A four-digit quantity must never wrap to three.
        for (String units : List.of("0", "-1", "999.1", "1001", "invalid")) {
            Billingmaster bill = claim();
            bill.setBillingUnit(units);
            assertThatThrownBy(() -> format(bill)).as("P20 units %s", units)
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void shouldAllowTheP20Limits_afterRoundingUp() {
        Billingmaster bill = claim();
        bill.setBillingUnit("1");
        field(format(bill), "P20", 42, "001");
        bill.setBillingUnit("998.1");
        field(format(bill), "P20", 42, "999");
    }

    @Test
    void shouldRejectTruncatedOrControlCharacterRecords_beforePublishing() {
        String truncated = format(claim()).substring(0, 423);
        assertThatThrownBy(() -> TeleplanClaimFields.wireRecord(truncated, 424))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("length");
        String embeddedSeparator = truncated + "\r";
        assertThatThrownBy(() -> TeleplanClaimFields.wireRecord(embeddedSeparator, 424))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("printable ASCII");
    }

    @Test
    void shouldKeepTheNoteSlotInPreview_whenNoBillingNoteIsStored() throws Exception {
        Billingmaster row = claim();
        row.setCorrespondenceCode("N");
        createAndRegisterMock(BillingNoteDao.class);
        var preview = submission(true, row);
        assertThat(preview.getNumClaims()).isOne();
        assertThat(preview.getMspFile().lines().toList()).hasSize(3)
                .last().isEqualTo("N01A123400000018123491234A" + " ".repeat(400));
    }

    @Test
    void shouldKeepTheLastNoteCharacter_atTheFourHundredCharacterLimit() {
        String body = "A".repeat(399) + "Z";
        String note = MSPBillingNote.getN01("A1234", "44", "81234", "91234", "A", body);
        assertThat(note).isEqualTo("N01A123400000448123491234A" + body);
    }

    @ParameterizedTest
    @ValueSource(strings = {"N", "B"})
    void shouldWriteSequentialCrLfRecords_whenTheNoteRollsOverToOne(String correspondence, @TempDir Path dir)
            throws Exception {
        Billingmaster first = claim();
        first.setCorrespondenceCode(correspondence);
        BillingNotes note = new BillingNotes();
        note.setNote("FIRST\r\nSECOND");
        when(createAndRegisterMock(BillingNoteDao.class).findSingleNote(123, 1)).thenReturn(note);
        Billingmaster second = claim();
        second.setBillingmasterNo(124);
        second.setBillAmount("0.01");
        second.setCorrespondenceCode("C");
        TeleplanSubmission batch = submission(true, second, first);
        Path file = dir.resolve("synthetic.msp");
        batch.writeFile(file.toFile());

        // §2.2.5 includes the last CR/LF. Reading lines would hide incorrect terminators.
        String wire = Files.readString(file, US_ASCII);
        String[] records = wire.split("\r\n", -1);
        assertThat(records).hasSize(5).endsWith("");
        // §2.6 field widths, with CARLOS's configured vendor and software identity.
        assertThat(records[0]).hasSize(200).isEqualTo("VS1A12349999998V6242"
                + "OSCAR_MCMASTER" + " ".repeat(11) + "V1.1" + " ".repeat(6) + "20030930"
                + "OSCAR MCMASTER" + " ".repeat(26) + "(905) 575-1300 " + " ".repeat(25 + 57));
        assertThat(records[1]).hasSize(424).startsWith("C02A123499999998123491234");
        field(records[1], "C02 P54–P58", 140, "0000123" + correspondence + " ".repeat(20));
        assertThat(records[2]).hasSize(426)
                .isEqualTo("N01A123400000018123491234AFIRST SECOND" + " ".repeat(388));
        assertThat(records[3]).hasSize(424).startsWith("C02A12340000002");
        field(records[3], "C02 P54–P56", 140, "0000124C");
        assertThat(batch.getNumClaims()).isEqualTo(2);
        assertThat(batch.getBigTotal()).isEqualByComparingTo("234.68");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"invalid", "0", "-1", "999.1", "1001"})
    void shouldReportBadUnitsWithoutConsumingASequence_whenPreviewingMixedClaims(String units) throws Exception {
        Billingmaster invalid = claim();
        invalid.setBillingUnit(units);
        invalid.setPractitionerNo("91111");
        invalid.setCorrespondenceCode("N");
        Billingmaster valid = claim();
        valid.setBillingmasterNo(124);
        valid.setBillAmount("0.01");

        TeleplanSubmission preview = submission(true, invalid, valid);

        assertThat(preview.getHtmlFile()).contains("billingmaster_no=123", "billing unit", "billingmaster_no=124");
        assertThat(preview.getMspFile()).containsOnlyOnce("C02").contains("C02A12349999999", "0000124")
                .doesNotContain("N01", "91111");
        assertThat(preview.getNumClaims()).isOne();
        assertThat(preview.getBigTotal()).isEqualByComparingTo("0.01");
        assertThat(preview.getCoveredPractitioners()).containsExactly("91234");
    }

    @Test
    void shouldExplainP102WithoutEchoingPatientData_whenAnIdentityIsInvalid() throws Exception {
        Billingmaster invalid = claim();
        invalid.setOinInsurerCode("PP");
        invalid.setOinRegistrationNo("INVALID-PHN");
        Billingmaster valid = claim();
        valid.setBillingmasterNo(124);
        var preview = submission(true, invalid, valid);
        assertThat(preview.getHtmlFile()).contains("billingmaster_no=123", "P102", "ten-digit BC PHN")
                .doesNotContain("INVALID-PHN", "Teleplan export failed");
        assertThat(preview.getMspFile()).containsOnlyOnce("C02").contains("C02A12349999999", "0000124");
        invalid.setOinRegistrationNo("901237217366");
        assertThat(submission(true, invalid).getHtmlFile()).contains("P102 conflicts with the dependent code");
        invalid.setOinInsurerCode("WC");
        invalid.setDependentNum("66");
        assertThatThrownBy(() -> submission(false, invalid)).satisfies(failure ->
                assertThat(TeleplanExportErrors.describe(failure)).isEqualTo(new TeleplanExportErrors.Failure(
                        400, "Teleplan P102 has an invalid dependent code")));
    }

    @Test
    void shouldRefuseTheWholeInvoiceWithAnActionableError_whenExportingMixedClaims() {
        Billingmaster invalid = claim();
        invalid.setBillingmasterNo(124);
        invalid.setBillingUnit("1000");

        assertThatThrownBy(() -> submission(false, claim(), invalid))
                .isInstanceOf(IllegalArgumentException.class)
                .satisfies(failure -> {
                    var error = TeleplanExportErrors.describe(failure);
                    assertThat(error.status()).isEqualTo(400);
                    assertThat(error.message()).contains("billing units", "999");
                });
    }

    @Test
    void shouldCountHeaderAndNotes_whenEnforcingTheTransmissionLimit() throws Exception {
        var rows = new Billingmaster[8_999];
        for (int index = 0; index < rows.length; index++) {
            rows[index] = claim();
            rows[index].setBillingmasterNo(index + 1);
        }
        assertThat(submission(false, rows).getMspFile().lines().count()).isEqualTo(9_000);
        rows[0].setCorrespondenceCode("N");
        BillingNotes note = new BillingNotes();
        note.setNote("TEST NOTE");
        when(createAndRegisterMock(BillingNoteDao.class).lockSingleNote(1, 1)).thenReturn(note);
        assertThatThrownBy(() -> submission(false, rows)).satisfies(failure -> {
            var error = TeleplanExportErrors.describe(failure);
            assertThat(error.status()).isEqualTo(400);
            assertThat(error.message()).contains("9,000 records");
        });
    }

    @Test
    void shouldLeaveTheNextInvoiceIntact_whenOnlyItsClaimWouldFitInTheFirstBatch() {
        when(createAndRegisterMock(BillingServiceDao.class).findVisitTypes()).thenReturn(List.of("E"));
        var first = mock(Billing.class);
        when(first.getId()).thenReturn(41);
        when(first.getBillingtype()).thenReturn("MSP");
        when(first.getDemographicName()).thenReturn("TEST,ALICE");
        var next = mock(Billing.class);
        when(next.getId()).thenReturn(42);
        when(next.getBillingtype()).thenReturn("MSP");
        when(next.getDemographicName()).thenReturn("TEST,BOB");
        var lines = new java.util.ArrayList<Billingmaster>();
        for (int i = 1; i <= 8_998; i++) {
            var line = claim();
            line.setBillingmasterNo(i);
            lines.add(line);
        }
        var withNote = claim();
        withNote.setBillingNo(42);
        withNote.setBillingmasterNo(8999);
        withNote.setCorrespondenceCode("N");
        var note = new BillingNotes();
        note.setNote("STAY WITH CLAIM");
        var notes = createAndRegisterMock(BillingNoteDao.class);
        when(notes.lockSingleNote(8999, 1)).thenReturn(note);
        when(masters.lockTeleplanInvoices("91234", 9_000)).thenReturn(List.of(first, next)).thenReturn(List.of(next));
        when(masters.lockTeleplanClaims(41, 9_000)).thenReturn(lines);
        when(masters.lockTeleplanClaims(42, 9_000)).thenReturn(List.of(withNote));
        var provider = new ProviderData();
        provider.setOhip_no("91234");

        var writer = new TeleplanFileWriter(masters, null, mock(BillingDao.class), notes, mock(BillingServiceDao.class), properties);
        var batch = writer.getSubmission(new LoggedInInfo(), false, new ProviderData[]{provider}, "A1234");
        assertThat(writer.hasMoreInvoices()).isTrue();
        assertThat(batch.getNumClaims()).isEqualTo(8_998);
        assertThat(batch.getMspFile().lines().count()).isEqualTo(8_999);
        assertThat(writer.billingToBeMarkedAsBilled).containsExactly("41");
        assertThat(writer.billingmasterToBeMarkedAsBilled).doesNotContain("8999");
        org.mockito.Mockito.verifyNoInteractions(notes);

        Property last = new Property();
        last.setValue("8999");
        when(properties.findByName("teleplan_sequence")).thenReturn(List.of(last));
        var remainder = new TeleplanFileWriter(masters, null, mock(BillingDao.class), notes, mock(BillingServiceDao.class), properties);
        var second = remainder.getSubmission(new LoggedInInfo(), false, new ProviderData[]{provider}, "A1234");
        assertThat(remainder.hasMoreInvoices()).isFalse();
        assertThat(remainder.billingToBeMarkedAsBilled).containsExactly("42");
        assertThat(second.getMspFile().lines()).hasSize(3);
        assertThat(second.getMspFile()).contains("VS1A12340009000", "C02A12340009001", "N01A12340009002", "STAY WITH CLAIM");
    }

    @ParameterizedTest
    @CsvSource({"19937, 7", "19950, 0"})
    void shouldDeferTheWholeWorkSafeInvoice_whenTheReportCannotFit(String fee, int remaining) {
        var fixture = workSafeClaim(fee, "1", 123, "12.34");
        var invoice = mock(Billing.class);
        when(invoice.getId()).thenReturn(41);
        when(invoice.getBillingtype()).thenReturn("WCB");
        when(masters.lockTeleplanInvoices("91234", 9_000)).thenReturn(List.of(invoice));
        when(masters.lockTeleplanClaims(41, 9_000)).thenReturn(List.of(fixture.row()));
        when(masters.lockTeleplanForm(41, 12)).thenReturn(fixture.form());
        var provider = new ProviderData();
        provider.setOhip_no("91234");
        var other = new ProviderData();
        other.setOhip_no("91235");

        // Account for VS1 before testing capacity for either eight records or one.
        var prior = java.util.Collections.<TeleplanLog>nCopies(8_999 - remaining, null);
        var writer = new TeleplanFileWriter(masters, null, mock(BillingDao.class), mock(BillingNoteDao.class),
                mock(BillingServiceDao.class), properties);
        writer.logList.addAll(prior);
        var batch = writer.getSubmission(new LoggedInInfo(), false, new ProviderData[]{provider}, "A1234");
        assertThat(writer.hasMoreInvoices()).isTrue();
        assertThat(batch.getMspFile()).doesNotContain("C02", "N01");
        assertThat(writer.billingmasterToBeMarkedAsBilled).isEmpty();
        assertThat(writer.billingToBeMarkedAsBilled).isEmpty();

        var combined = new TeleplanFileWriter(masters, null, mock(BillingDao.class), mock(BillingNoteDao.class),
                mock(BillingServiceDao.class), properties);
        combined.logList.addAll(prior);
        var login = new LoggedInInfo();
        var providers = new ProviderData[]{provider, other};
        assertThatThrownBy(() -> combined.getSubmission(login, false, providers, "A1234"))
                .hasMessage(TeleplanExportErrors.BATCH_LIMIT);
    }

    private TeleplanSubmission submission(boolean preview, Billingmaster... rows) throws Exception {
        return submissionFor("MSP", null, preview, rows);
    }

    private TeleplanSubmission submissionFor(String type, DemographicManager charts, boolean preview,
                                             Billingmaster... rows) throws Exception {
        Property last = new Property();
        last.setValue("9999997");
        when(properties.findByName("teleplan_sequence")).thenReturn(List.of(last));
        var services = createAndRegisterMock(BillingServiceDao.class);
        when(services.findVisitTypes()).thenReturn(List.of("E"));
        Billing invoice = mock(Billing.class);
        when(invoice.getId()).thenReturn(41);
        when(invoice.getBillingtype()).thenReturn(type);
        when(invoice.getDemographicName()).thenReturn("TEST,ALICE");
        var invoices = createAndRegisterMock(BillingDao.class);
        when(invoices.findByProviderStatusForTeleplanFileWriter("91234"))
                .thenReturn(List.of(invoice));
        when(masters.getBillingMasterByBillingNo("41")).thenReturn(List.of(rows));
        when(masters.lockTeleplanInvoices("91234", 9_000)).thenReturn(List.of(invoice));
        when(masters.lockTeleplanClaims(41, 9_000)).thenReturn(List.of(rows));
        ProviderData provider = new ProviderData();
        provider.setOhip_no("91234");

        BillingNoteDao notes;
        try {
            notes = io.github.carlos_emr.carlos.utility.SpringUtils.getBean(BillingNoteDao.class);
        } catch (IllegalStateException unregistered) {
            notes = mock(BillingNoteDao.class);
        }
        TeleplanFileWriter writer = new TeleplanFileWriter(masters, charts, invoices, notes,
                services, properties);
        // Repeated provider selections must not bill the same invoice twice.
        return writer.getSubmission(new LoggedInInfo(), preview, new ProviderData[]{provider, provider}, "A1234");
    }

    @ParameterizedTest
    @ValueSource(strings = {"PP", "WC"})
    void shouldShowTheTransmittedRegistration_whenReportingLocalInsurers(String insurer) throws Exception {
        Billingmaster row = claim();
        row.setOinInsurerCode(insurer);
        boolean newborn = insurer.equals("PP");
        row.setOinRegistrationNo(newborn ? "" : "9012372173");
        row.setDependentNum(newborn ? "66" : "00");
        String expected = newborn ? "901237217366" : "901237217300";
        for (boolean preview : List.of(true, false)) {
            var batch = submission(preview, row);
            assertThat(batch.getMspFile()).contains(insurer + expected);
            assertThat(batch.getHtmlFile()).contains(">" + expected + "</td>");
        }
    }

    @Test
    void shouldDisplayTheRegistrationInsteadOfTheLocalPhn_forAnOtherInsurerInvoice() throws Exception {
        Billingmaster row = claim();
        row.setOinInsurerCode("AB");
        row.setOinRegistrationNo("001234567890");
        var batch = submission(false, row);
        assertThat(batch.getHtmlFile()).contains("001234567890").doesNotContain("9012372173");
        assertThat(batch.getNumClaims()).isOne();
    }

    @ParameterizedTest
    @ValueSource(strings = {"Pri", "OTHER"})
    void shouldLeaveUnrecognizedInvoicesOutOfTheBatch_whenReturnedByTheDao(String type) throws Exception {
        var batch = submissionFor(type, null, false, claim());
        assertThat(batch.getNumClaims()).isZero();
        assertThat(batch.getBigTotal()).isZero();
        assertThat(batch.getMspFile()).doesNotContain("C02", "N01");
    }

    @Test
    void shouldSkipAClosedWorkSafeInvoice_whenPreviewFindsNoOpenClaim() throws Exception {
        var closed = claim();
        closed.setBillingstatus("S");
        var preview = submissionFor("WCB", null, true, closed);
        assertThat(preview.getNumClaims()).isZero();
        assertThat(preview.getMspFile()).doesNotContain("C02", "N01");
        assertThat(preview.getHtmlFile()).doesNotContain("billingTeleplanCorrectionWCB");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(ints = 0)
    void shouldPreviewASingleLegacyWorkSafeForm_whenTheClaimHasNoFormId(Integer id) throws Exception {
        var fixture = workSafeClaim("19950", "1", 123, "12.34");
        fixture.row().setWcbId(id);
        fixture.row().setBillingstatus("W");
        fixture.form().setBilling_no(41);
        fixture.form().setStatus("W");
        when(masters.findSingleOpenWcbForm(41)).thenReturn(fixture.form());

        var preview = compensation(fixture, true);

        assertThat(preview.getNumClaims()).isOne();
        assertThat(preview.getMspFile()).containsOnlyOnce("C02").doesNotContain("N01");
        assertThat(preview.getBigTotal()).isEqualByComparingTo("12.34");
    }

    @Test
    void shouldRefuseAnUnlinkedWcbLine_beforeReadingAnyForm() {
        assertThatThrownBy(() -> submissionFor("WCB", null, false, claim()))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("one open form");
        org.mockito.Mockito.verify(masters, org.mockito.Mockito.never()).getWCBForm(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void shouldRefuseMultipleOpenWcbClaimLines_onSingleInvoice() {
        var first = workSafeClaim("19950", "1", 123, "12.34").row();
        var second = workSafeClaim("19950", "1", 124, "12.34").row();
        assertThatThrownBy(() -> submissionFor("WCB", null, false, first, second))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("one open form and one eligible claim");
    }

    @ParameterizedTest
    @CsvSource({
            "closed form, one open form and one eligible claim",
            "wrong invoice, one open form and one eligible claim",
            "blank fee code, fee codes do not match",
            "mismatched fee code, fee codes do not match"
    })
    void shouldRejectIneligibleWorkSafeFormOrFeeMismatch_whenExporting(String defect, String expectedMessage) {
        var fixture = workSafeClaim("19950", "1", 123, "12.34");
        switch (defect) {
            case "closed form" -> fixture.form().setStatus("S");
            case "wrong invoice" -> fixture.form().setBilling_no(99);
            case "blank fee code" -> fixture.row().setBillingCode(" ");
            case "mismatched fee code" -> fixture.row().setBillingCode("19999");
            default -> throw new AssertionError(defect);
        }
        assertThatThrownBy(() -> compensation(fixture, false))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining(expectedMessage);
    }

    private TeleplanSubmission compensation(String fee, String units, int folio, boolean preview) throws Exception {
        return compensation(fee, units, folio, preview, "234.67");
    }

    private TeleplanSubmission compensation(String fee, String units, int folio, boolean preview, String amount) throws Exception {
        return compensation(workSafeClaim(fee, units, folio, amount), preview);
    }

    private TeleplanSubmission compensation(String fee, String units, int folio, boolean preview, String amount,
                                             java.util.function.Consumer<WCB> customize) throws Exception {
        var fixture = workSafeClaim(fee, units, folio, amount);
        customize.accept(fixture.form());
        return compensation(fixture, preview);
    }

    private record WorkSafeClaim(Billingmaster row, WCB form, Demographic worker) { }

    private WorkSafeClaim workSafeClaim(String fee, String units, int folio, String amount) {
        Billingmaster row = claim();
        row.setDemographicNo(42);
        row.setBillAmount(amount);
        row.setWcbId(12);
        row.setBillingCode(fee);
        row.setBillingUnit(units);
        row.setBillingmasterNo(folio);
        WCB form = new WCB();
        form.setStatus("O");
        form.setDemographic_no(42);
        form.setW_feeitem(fee);
        form.setW_servicedate(java.sql.Date.valueOf("2026-04-21"));
        form.setW_doi(java.sql.Date.valueOf("2026-04-20"));
        form.setW_estimatedate(java.sql.Date.valueOf("2026-04-27"));
        form.setW_workdate(java.sql.Date.valueOf("2026-04-28"));
        form.setW_reporttype("P");
        form.setW_problem("TEST PROBLEM");
        form.setW_clinicinfo("A".repeat(400) + "CONTINUATION");
        form.setW_wcbno("12345678");
        Demographic worker = new Demographic();
        worker.setFirstName("ALPHA");
        worker.setLastName("TEST");
        worker.setHin("9012372173");
        worker.setSex("F");
        return new WorkSafeClaim(row, form, worker);
    }

    private TeleplanSubmission compensation(WorkSafeClaim claim, boolean preview) throws Exception {
        when(masters.getWCBForm("12")).thenReturn(claim.form());
        when(masters.lockTeleplanForm(41, 12)).thenReturn(claim.form());
        DemographicManager charts = mock(DemographicManager.class);
        when(charts.getDemographic(org.mockito.ArgumentMatchers.any(LoggedInInfo.class),
                org.mockito.ArgumentMatchers.eq("42"))).thenReturn(claim.worker());
        return submissionFor("WCB", charts, preview, claim.row());
    }

    @ParameterizedTest
    @CsvSource({
            "different worker, different patients",
            "missing chart, valid ten-digit BC PHN",
            "missing PHN, valid ten-digit BC PHN",
            "invalid PHN, valid ten-digit BC PHN",
            "form PHN, WCB form PHN conflicts",
            "claim PHN, conflicts with the claim PHN",
            "registration, conflicts with the claim PHN",
            "newborn, invalid dependent code"
    })
    void shouldRouteUnsafeWorkSafeClaimsToCorrection_beforeWritingAnyRecords(String issue, String message) throws Exception {
        var fixture = workSafeClaim("19937", "1", 123, "12.34");
        fixture.form().setW_phn("9012372173");
        switch (issue) {
            case "different worker" -> fixture.form().setDemographic_no(43);
            case "missing chart" -> fixture = new WorkSafeClaim(fixture.row(), fixture.form(), null);
            case "missing PHN" -> fixture.worker().setHin("");
            case "invalid PHN" -> fixture.worker().setHin("9012372174");
            case "form PHN" -> fixture.form().setW_phn("9000000000");
            case "claim PHN" -> fixture.row().setPhn("9000000000");
            case "registration" -> fixture.row().setOinRegistrationNo("900000000000");
            case "newborn" -> fixture.row().setDependentNum("66");
            default -> throw new AssertionError(issue);
        }
        var invalid = fixture;
        var preview = compensation(invalid, true);
        assertThat(preview.getNumClaims()).isZero();
        assertThat(preview.getBigTotal()).isZero();
        assertThat(preview.getMspFile()).doesNotContain("C02", "N01");
        assertThat(preview.getHtmlFile()).contains("Invoice 41", "billingTeleplanCorrectionWCB?billing_no=0000123", message)
                .doesNotContain("9012372173", "9000000000");
        assertThatThrownBy(() -> compensation(invalid, false)).satisfies(failure -> {
            var error = TeleplanExportErrors.describe(failure);
            assertThat(error.status()).isEqualTo(400);
            assertThat(error.message()).contains(message);
            assertThat(TeleplanExportErrors.operatorMessage(failure)).isEqualTo("Invoice 41 \u2014 " + error.message());
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"9012372173", "901237217300"})
    void shouldUseTheSameWorkerRegistrationForEveryLine_whenTheClaimPhnIsZeroFilled(String registration) throws Exception {
        var fixture = workSafeClaim("19937", "1", 123, "12.34");
        fixture.worker().setHin(" 9012372173 ");
        fixture.form().setW_phn("9012372173");
        fixture.row().setPhn("0000000000");
        fixture.row().setOinRegistrationNo(registration);
        var batch = compensation(fixture, false);
        assertThat(batch.getHtmlFile()).contains("901237217300");
        assertThat(batch.getMspFile().lines().filter(line -> line.startsWith("C02")))
                .hasSize(4).allSatisfy(line -> field(line, "P102", 267, "901237217300"));
    }

    @Test
    void shouldAcceptTheChartVersionStoredByCorrection_withoutChangingTheWorkSafeSuffix() throws Exception {
        var fixture = workSafeClaim("19937", "1", 123, "12.34");
        fixture.worker().setVer("AB");
        fixture.form().setW_phn("9012372173AB");
        assertThat(compensation(fixture, false).getMspFile()).contains("WC901237217300");
        fixture.form().setW_phn("9012372173AC");
        assertThatThrownBy(() -> compensation(fixture, false)).hasMessageContaining("WCB form PHN conflicts");
    }

    /** The correction page once joined the number with a missing version as "null", cut to the column's twelve characters. */
    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "AB"})
    void shouldSendTheWaitingWorkSafeClaim_whenItsFormEndsWithTheWordNull(String chartVersion) throws Exception {
        var fixture = workSafeClaim("19937", "1", 123, "12.34");
        fixture.worker().setVer(chartVersion);
        fixture.form().setW_phn("9012372173nu");
        assertThat(compensation(fixture, false).getMspFile()).contains("WC901237217300");
        assertThat(compensation(fixture, true).getNumClaims()).isEqualTo(1);
        fixture.form().setW_phn("9000000000nu");
        assertThatThrownBy(() -> compensation(fixture, false)).hasMessageContaining("WCB form PHN conflicts");
    }

    @Test
    void shouldNeverDropTheEndOfAClinicalReport_whenTheTwoNotesAreFull() throws Exception {
        var fixture = workSafeClaim("19937", "1", 123, "12.34");
        String clinical = "A".repeat(400) + "B".repeat(397) + "END";
        fixture.form().setW_clinicinfo(clinical);
        assertThat(compensation(fixture, false).getMspFile()).contains("B".repeat(397) + "END");
        // The two notes carry one blank for each line break, so this one fits as well.
        fixture.form().setW_clinicinfo("A".repeat(399) + "\r\n" + clinical.substring(400));
        assertThat(compensation(fixture, false).getMspFile()).contains("A".repeat(399) + " ", "B".repeat(397) + "END");
        fixture.form().setW_clinicinfo(clinical + "!");
        var preview = compensation(fixture, true);
        assertThat(preview.getMspFile()).doesNotContain("C02", "N01");
        assertThat(preview.getHtmlFile()).contains("billingTeleplanCorrectionWCB?billing_no=0000123", "800");
        assertThatThrownBy(() -> compensation(fixture, false)).hasMessageContaining("800");
        fixture.row().setBillingCode("19950");
        fixture.form().setW_extrafeeitem("19950");
        assertThat(compensation(fixture, false).getMspFile()).contains("C02").doesNotContain("N01");
    }

    @Test
    void shouldCountALineBreakAsOneCharacter_whenAStoredReportFillsBothNotes() throws Exception {
        // The form's box counts 800 characters with one for each line end. A browser posts two (CR LF).
        var fixture = workSafeClaim("19937", "1", 123, "12.34");
        String typed = "A".repeat(399) + "\n" + "B".repeat(397) + "END";
        fixture.form().setW_clinicinfo(typed.replace("\n", "\r\n"));
        assertThat(compensation(fixture, false).getMspFile())
                .contains("W" + "A".repeat(399) + " \r", "W" + "B".repeat(397) + "END\r");
        fixture.form().setW_clinicinfo(typed.replace("\n", "\r\n") + "!");
        assertThatThrownBy(() -> compensation(fixture, false)).hasMessageContaining("800");
    }

    @Test
    void shouldAllowMissingNotes_whenOnlyTheFeeIsTransmitted() throws Exception {
        var fixture = workSafeClaim("19950", "1", 123, "12.34");
        fixture.form().setW_reporttype(null);
        fixture.form().setW_problem(null);
        fixture.form().setW_clinicinfo(null);
        assertThat(compensation(fixture, false).getMspFile()).contains("C02").doesNotContain("N01");
    }

    @ParameterizedTest
    @ValueSource(strings = {"report", "problem", "clinical", "empty report", "blank report", "empty clinical", "blank clinical"})
    void shouldLinkTheIncompleteWorkSafeReport_withoutSendingPartialNotes(String missing) throws Exception {
        java.util.function.Consumer<WCB> incomplete = switch (missing) {
            case "report" -> form -> form.setW_reporttype(null);
            case "problem" -> form -> form.setW_problem(null);
            case "clinical" -> form -> form.setW_clinicinfo(null);
            case "empty report" -> form -> form.setW_reporttype("");
            case "blank report" -> form -> form.setW_reporttype(" ");
            case "empty clinical" -> form -> form.setW_clinicinfo("");
            case "blank clinical" -> form -> form.setW_clinicinfo(" \r\n\t ");
            default -> throw new AssertionError(missing);
        };
        var preview = compensation("19937", "1", 123, true, "23.00", incomplete);
        assertThat(preview.getHtmlFile()).contains("billingTeleplanCorrectionWCB?billing_no=0000123", "Incomplete WCB report");
        assertThat(preview.getMspFile()).doesNotContain("C02", "N01");
        assertThat(preview.getNumClaims()).isZero();
        assertThat(preview.getBigTotal()).isZero();
        assertThatThrownBy(() -> compensation("19937", "1", 123, false, "23.00", incomplete))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Incomplete WCB report");
    }

    @Test
    void shouldKeepTheExistingPlaceholder_whenPriorProblemsWereExplicitlyLeftEmpty() throws Exception {
        var batch = compensation("19937", "1", 123, false, "23.00", form -> form.setW_problem(""));
        assertThat(batch.getNumClaims()).isOne();
    }

    @Test
    void shouldAlternateClaimsAndWorkSafeNotes_whenTheFeeRequiresAForm() throws Exception {
        var batch = compensation("19937", "1.01", 123, false);
        assertThat(batch.getNumClaims()).isOne();
        assertThat(batch.getBigTotal()).isEqualByComparingTo("234.67");
        String[] lines = (batch.getMspFile() + "\n").split("\r\n");
        assertThat(lines).hasSize(9);
        assertThat(lines[0]).startsWith("VS1A12349999998");
        assertThat(lines[1].substring(41, 44)).isEqualTo("002");
        assertThat(lines[1].substring(56, 63)).isEqualTo("0023467");
        for (int i = 1; i <= 8; i++) {
            String sequence = i == 1 ? "9999999" : "000000" + (i - 1);
            assertThat(lines[i].substring(8, 25)).isEqualTo(sequence + "8123491234");
        }
        assertWorkSafePairs(lines, 1, "19937", "0000123");
    }

    /** Teleplan §§2.4–2.5 and Appendix B. A WSBC note has type W and a 400-byte body. */
    static void assertWorkSafePairs(String[] records, int start, String firstFee, String folio) {
        String[] fees = {firstFee, "19333", "19334", "19335"};
        for (int i = 0; i < fees.length; i++) {
            String claim = records[start + 2 * i];
            String note = records[start + 2 * i + 1];
            assertThat(claim).hasSize(424).startsWith("C02");
            assertThat(claim.substring(51, 56)).isEqualTo(fees[i]);
            if (i > 0) {
                assertThat(claim.substring(41, 44)).isEqualTo("001");
                assertThat(claim.substring(56, 63)).isEqualTo("0000000");
            }
            assertThat(claim.substring(139, 147)).isEqualTo(folio + "N");
            assertThat(claim.substring(264, 266)).isEqualTo("WC");
            assertThat(note).hasSize(426).startsWith("N01");
            assertThat(note.substring(15, 26)).isEqualTo(claim.substring(15, 25) + "W");
        }
        assertThat(records[start + 3].substring(26)).startsWith("TEST PROBLEM");
        assertThat(records[start + 5].substring(26)).isEqualTo("A".repeat(400));
        assertThat(records[start + 7].substring(26).stripTrailing()).isEqualTo("CONTINUATION");
    }

    @ParameterizedTest
    @ValueSource(strings = {"bad", "0", "1000", "999.1"})
    void shouldRejectInvalidQuantities_whenExportingWorkSafeClaims(String units) {
        assertThatThrownBy(() -> compensation("19950", units, 123, false))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("billing unit");
    }

    @Test
    void shouldRefuseAnOversizedWorkSafeFolio_beforeExportingTheForm() {
        assertThatThrownBy(() -> compensation("19937", "1", 10_000_001, false))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("office folio");
    }

    @ParameterizedTest
    @ValueSource(strings = {"19937", "19950"})
    void shouldValidateWorkSafeAmountsBeforeAdvancingTheSequence_whenCentsAreFractional(String fee) throws Exception {
        var preview = compensation(fee, "1", 123, true, "12.345");
        assertThat(preview.getNumClaims()).isZero();
        assertThat(preview.getBigTotal()).isZero();
        assertThat(preview.getHtmlFile()).contains("billing_no=0000123", "whole cents");
        assertThat(preview.getMspFile()).doesNotContain("C02", "N01");
        assertThatThrownBy(() -> compensation(fee, "1", 123, false, "12.345"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("whole cents");
    }

    @Test
    void shouldReportTheInvalidLineWithoutWritingAClaim_whenPreviewingBadWorkSafeUnits() throws Exception {
        var preview = compensation("19937", "1000", 123, true);
        assertThat(preview.getNumClaims()).isZero();
        assertThat(preview.getBigTotal()).isZero();
        assertThat(preview.getHtmlFile()).contains("billing_no=0000123", "between 1 and 999");
        assertThat(preview.getMspFile()).doesNotContain("C02", "N01");
    }

    @Test
    void shouldPreserveTheMaximumUnitsAndFolio_whenNoWorkSafeFormIsRequired() throws Exception {
        var batch = compensation("19950", "999", 9_999_999, false);
        String[] records = (batch.getMspFile() + "\n").split("\r\n");
        assertThat(records).hasSize(2);
        assertThat(records[1]).hasSize(424);
        field(records[1], "P20", 42, "999");
        field(records[1], "P54/P56", 140, "99999990");
    }

    @ParameterizedTest
    @ValueSource(strings = {"19937", "19950"})
    void shouldUseTheRoundedQuantity_whenExportingWorkSafeClaimsWithOrWithoutNotes(String fee) throws Exception {
        var submission = compensation(fee, "2.1", 123, false);
        String[] lines = (submission.getMspFile() + "\n").split("\r\n");
        field(lines[1], "P20", 42, "003");
        if ("19937".equals(fee)) assertWorkSafePairs(lines, 1, fee, "0000123");
        else assertThat(lines).hasSize(2);
        assertThat(submission.getHtmlFile()).contains("billingTeleplanCorrectionWCB?billing_no=0000123");
    }

    @Test
    void shouldUseTheStandardServiceLocations_whenTheClinicHasNoVisitTypeOverrides() {
        var services = createAndRegisterMock(BillingServiceDao.class);
        when(services.findVisitTypes()).thenReturn(List.of());
        var validator = new CheckBillingData(services);
        assertThat(validator.checkSrvLocation("E")).isEmpty();
        assertThat(validator.checkSrvLocation("X")).contains("P40");
    }

    @Test
    void shouldFilterOnlySimulations_whenTheBillingDateRangeIsInclusive() throws Exception {
        var date = java.time.LocalDate.of(2026, 11, 1);
        Billing invoice = mock(Billing.class);
        when(invoice.getId()).thenReturn(41);
        when(invoice.getBillingDate()).thenReturn(java.sql.Date.valueOf(date));
        when(invoice.getBillingtype()).thenReturn("MSP");
        when(invoice.getDemographicName()).thenReturn("TEST,ALICE");
        var invoices = createAndRegisterMock(BillingDao.class);
        when(invoices.findByProviderStatusForTeleplanFileWriter("91234"))
                .thenReturn(List.of(invoice));
        var services = createAndRegisterMock(BillingServiceDao.class);
        when(services.findVisitTypes()).thenReturn(List.of("E"));
        when(masters.getBillingMasterByBillingNo("41")).thenReturn(List.of(claim()));
        ProviderData provider = new ProviderData();
        provider.setOhip_no("91234");
        ProviderData[] selection = {provider};
        var writer = new TeleplanFileWriter(masters, null, invoices, mock(BillingNoteDao.class), services, properties);
        assertThat(writer.preview(null, selection, "A1234", date.plusDays(1), null).getNumClaims()).isZero();
        org.mockito.Mockito.verify(masters, org.mockito.Mockito.never()).getBillingMasterByBillingNo("41");
        writer = new TeleplanFileWriter(masters, null, invoices, mock(BillingNoteDao.class), services, properties);
        assertThat(writer.preview(null, selection, "A1234", date, date).getNumClaims()).isOne();
        assertThat(TeleplanFileWriter.inPeriod(invoice.getBillingDate(), null, date.minusDays(1))).isFalse();
        assertThat(TeleplanFileWriter.inPeriod(invoice.getBillingDate(), date, null)).isTrue();
        assertThat(TeleplanFileWriter.inPeriod(null, date, null)).isFalse();
        assertThat(TeleplanFileWriter.inPeriod(null, null, null)).isTrue();
    }
}
