/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.billings.ca.bc.MSP;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.billing.CA.BC.model.BillingNotes;
import io.github.carlos_emr.carlos.billings.ca.bc.Teleplan.TeleplanSequenceDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.BillingReProcessBill2Action;
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.GenerateTeleplanFile2Action;
import io.github.carlos_emr.carlos.billings.ca.bc.service.TeleplanExportErrors;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.demographic.data.DemographicData;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import io.github.carlos_emr.carlos.entities.WCB;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.providers.data.ProviderData;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.RefusalNotice;
import jakarta.persistence.EntityManager;
import jakarta.persistence.FlushModeType;
import jakarta.persistence.PersistenceContext;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Date;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import org.apache.struts2.ActionContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Fictional H2 invoices through the production BC DAOs, writer and disk output.
 * Expected fields follow Teleplan 4.8 §§2.4–2.6. No submission is committed or sent.
 */
@Tag("integration")
@Tag("billing")
@DisplayName("BC Teleplan files from fictional H2 bills")
class BcTeleplanOutgoingSyntheticIntegrationTest extends CarlosTestBase {
    private static final String[] FEES = {
            "00100", "00101", "00102", "00103", "00120", "00190", "00110", "00123", "00122", "03333"
    };
    private static final String CENTRE = "A1234";
    private static final String PAYEE = "81234";
    private static final int START = 9_999_997;

    @Autowired @Qualifier("billingmasterDAO") private BillingmasterDAO masters;
    @Autowired private PlatformTransactionManager transactionManager;
    @PersistenceContext private EntityManager em;

    /** The health number and its version on the chart of the FAKE patient. */
    private String chartNumber = "9012372173";
    private String chartVersion = "";

    @Test
    void shouldSelectActivePractitionersRegardlessOfProviderType_forIndividualAndAllExports() {
        em.createNativeQuery("""
                INSERT INTO provider (provider_no, provider_type, first_name, last_name, sex, status, ohip_no, specialty)
                VALUES ('987612','nurse','Test','Nurse','F','1','94212','00'),
                       ('987613','doctor','Test','Doctor','F','1','94213','00'),
                       ('987614','doctor','Test','Inactive','F','0','94214','00'),
                       ('987615','nurse','Test','Unassigned','F','1',' ','00')
                """).executeUpdate();
        em.clear();

        assertThat(GenerateTeleplanFile2Action.selectedProviders("94212")).singleElement().satisfies(p -> {
            assertThat(p.getProviderNo()).isEqualTo("987612");
            assertThat(p.getLast_name()).isEqualTo("Nurse");
        });
        assertThat(GenerateTeleplanFile2Action.selectedProviders("all")).extracting(ProviderData::getOhip_no)
                .contains("94212", "94213").doesNotContain("94214", " ");
        assertThat(GenerateTeleplanFile2Action.selectedProviders("94214")).isEmpty();
    }

    @Test
    void shouldExportLegacyClaim_withoutRewritingItsNullAppointment() throws Exception {
        em.createNativeQuery("INSERT INTO billingvisit (visittype, visit_desc, region) VALUES ('E','TEST','BC')").executeUpdate();
        Billing bill = invoice("91001", LocalDate.of(2026, 4, 1), "MSP", "O");
        Billingmaster claim = line(bill, 0, 1, 1234, "O");
        claim.setAppointmentNo(123);
        int folio = claim.getBillingmasterNo();
        em.flush();
        em.clear();
        assertThat(em.find(Billingmaster.class, folio).getAppointmentNo()).isEqualTo(123);
        em.clear();
        em.createNativeQuery("UPDATE billingmaster SET appointment_no = NULL WHERE billingmaster_no = ?1")
                .setParameter(1, folio).executeUpdate();

        assertThat(export("91001").getNumClaims()).isOne();
        assertThat(em.find(Billingmaster.class, folio).getAppointmentNo()).isZero();
        em.flush();
        assertThat(em.createNativeQuery("SELECT appointment_no FROM billingmaster WHERE billingmaster_no = ?1")
                .setParameter(1, folio).getSingleResult()).isNull();
    }

    @ParameterizedTest
    @CsvSource(quoteCharacter = '"', value = {
            // The last column is what SQL escaping, cut to name_verify's four characters, left in a stored claim.
            "SEAN-FAKE, O'NEIL-FAKE, S O', S O\\",
            "LIAM-FAKE, D'ARCY-FAKE, L D', L D\\",
            // Tablets and word processors type these for the apostrophe. A claim stored with one stays as typed.
            "SEAN-FAKE, O’NEIL-FAKE, S O', S O’",
            "SEAN-FAKE, O‘NEIL-FAKE, S O', S O‘",
            "SEAN-FAKE, OʼNEIL-FAKE, S O', S Oʼ",
            "LIAM-FAKE, D´ARCY-FAKE, L D', L D´"})
    void shouldSendTheApostrophe_whenItIsTheSecondCharacterOfTheSurname(String first, String last, String sent,
                                                                       String stored) throws Exception {
        assertNameCheck(first, last, sent, stored);
    }

    @ParameterizedTest
    @CsvSource({
            "ÉMILE-FAKE, ÉTHIER-FAKE, E ET, É ÉT",
            "MARC-FAKE, LÉVESQUE-FAKE, M LE, M LÉ",
            // A separate accent mark takes a place of its own in the four characters.
            "E\u0301MILE-FAKE, E\u0301THIER-FAKE, E ET, E ET"})
    void shouldSendTheNameCheckInPlainLetters_whenANameHasAccents(String first, String last, String sent,
                                                                  String stored) throws Exception {
        assertNameCheck(first, last, sent, stored);
    }

    /** P14, P16 and P18 of a new claim, then of a claim stored earlier with {@code stored} as its name check. */
    private void assertNameCheck(String first, String last, String sent, String stored) throws Exception {
        em.createNativeQuery("INSERT INTO billingvisit (visittype, visit_desc, region) VALUES ('E','TEST','BC')").executeUpdate();
        LocalDate date = LocalDate.of(2026, 4, 1);
        line(invoice("91002", date, "MSP", "O"), 0, 1, 1234, "O").setNameVerify(first, last);
        line(invoice("91003", date, "MSP", "O"), 0, 1, 1234, "O").setNameVerify(stored);
        em.flush();
        em.clear();
        for (String practitioner : List.of("91002", "91003")) {
            String claim = export(practitioner).getMspFile().lines().filter(row -> row.startsWith("C02"))
                    .findFirst().orElseThrow();
            assertThat(claim).hasSize(424);
            assertThat(claim.substring(25, 41)).isEqualTo("9012372173" + sent + "00");
        }
    }

    @Test
    void shouldNameTheInvoice_whenAPatientNameCannotBeWritten() throws Exception {
        em.createNativeQuery("INSERT INTO billingvisit (visittype, visit_desc, region) VALUES ('E','TEST','BC')").executeUpdate();
        LocalDate date = LocalDate.of(2026, 4, 1);
        line(invoice("91004", date, "MSP", "O"), 0, 1, 1234, "O");
        Billing unwritable = invoice("91004", date, "MSP", "O");
        line(unwritable, 0, 1, 1234, "O").setNameVerify("FAKE", "李-FAKE");
        em.flush();
        em.clear();

        assertThatThrownBy(() -> export("91004")).satisfies(failure -> {
            assertThat(TeleplanExportErrors.describe(failure).status()).isEqualTo(400);
            assertThat(TeleplanExportErrors.operatorMessage(failure)).isEqualTo("Invoice " + unwritable.getId()
                    + " — Teleplan records require printable ASCII characters");
        });
    }

    @ParameterizedTest(name = "{0}{1} and {2}{3}")
    @CsvSource({"T,'',T,'',000000,000000", "B,,B,,000000,000000", "T,61235,T,'',T61235,000000", "T,00000,B,' ',000000,000000",
            "B,61235,T,61236,B61235,T61236", "'','','','',000000,000000"})
    void shouldSendNoReferralIndicator_forStoredClaimsWithoutAPractitionerNumber(String flag1, String number1,
            String flag2, String number2, String wire1, String wire2) throws Exception {
        em.createNativeQuery("INSERT INTO billingvisit (visittype, visit_desc, region) VALUES ('E','TEST','BC')").executeUpdate();
        Billingmaster claim = line(invoice("91001", LocalDate.of(2026, 4, 1), "MSP", "O"), 0, 1, 1234, "O");
        claim.setReferralFlag1(flag1);
        claim.setReferralNo1(number1);
        claim.setReferralFlag2(flag2);
        claim.setReferralNo2(number2);
        em.flush();
        em.clear();

        TeleplanSubmission batch = export("91001");

        assertThat(batch.getNumClaims()).isOne();
        String record = batch.getMspFile().split("\\r\\n")[1].replaceFirst("^[\\r\\n]+", "");
        // P41 to P46: two indicators, each in front of the practitioner number that it describes.
        assertThat(record.substring(107, 113)).isEqualTo(wire1);
        assertThat(record.substring(113, 119)).isEqualTo(wire2);
        // The simulation reports on the record that is sent, so it has no referral to complain about.
        assertThat(batch.getHtmlFile()).doesNotContain("P41P42");
    }

    /**
     * An ICBC claim that is resubmitted without a choice of another type, on either page. The action and the billing
     * DAO use transactions of their own, so the bill is committed first and removed afterwards.
     */
    @ParameterizedTest(name = "from Bill Status {0}, claim status {1}")
    @CsvSource({"true,R", "false,R", "true,I", "false,I"})
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void shouldSendTheIcbcClaimAgain_afterItWasResubmitted(boolean fromBillStatus, String stored) throws Exception {
        TransactionTemplate committed = new TransactionTemplate(transactionManager);
        Billingmaster claim = committed.execute(_ -> {
            em.createNativeQuery("INSERT INTO billingvisit (visittype, visit_desc, region) VALUES ('E','TEST','BC')").executeUpdate();
            Billingmaster line = line(invoice("91005", LocalDate.of(2026, 4, 1), "ICBC", "B"), 3, 1, 1234, stored);
            line.setClarificationCode("00");
            return line;
        });
        try {
            assertThat(nextFile(committed).getNumClaims()).isZero();

            assertThat(resubmit(claim, fromBillStatus, "", "").getAttribute("billsNotSaved")).isEqualTo(Map.of());

            TeleplanSubmission batch = nextFile(committed);
            assertThat(batch.getNumClaims()).isOne();
            String record = batch.getMspFile().lines().filter(row -> row.startsWith("C02")).findFirst().orElseThrow();
            assertThat(record).hasSize(424);
            assertThat(record.substring(25, 41)).isEqualTo("9012372173A FA00");
            // P30, P34, P54, then P60 and P62: the claim keeps what makes it an ICBC claim.
            assertThat(record.substring(64, 72)).isEqualTo("20260401");
            assertThat(record.substring(74, 75)).isEqualTo("0");
            assertThat(record.substring(139, 146)).isEqualTo(digits(claim.getBillingmasterNo()));
            assertThat(record.substring(167, 176)).isEqualTo("YLU005213");
            // P100 to P112 describe a patient of another province. Teleplan has no insurer code for ICBC there.
            assertThat(record.substring(264)).isBlank();
            assertThat(batch.getHtmlFile()).doesNotContain("C02:");
            assertThat(em.find(Billing.class, claim.getBillingNo()).getBillingtype()).isEqualTo("ICBC");
        } finally {
            removeCommittedBills(committed);
        }
    }

    /**
     * A WorkSafeBC claim that went out ({@code B}) or was refused ({@code R}). The link to its form is the number on
     * the claim, or the invoice number on the form of an older bill. Older versions also closed the form.
     */
    @ParameterizedTest(name = "from Bill Status {0}, claim status {1}, form status {2}, form on the claim {3}")
    @CsvSource({"true,R,W,true", "false,R,W,true", "true,B,O,true", "false,B,B,true", "true,R,B,false", "false,R,O,false"})
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void shouldSendTheWorkSafeClaimAgain_afterItWasResubmitted(boolean fromBillStatus, String stored,
            String formStatus, boolean linked) throws Exception {
        TransactionTemplate committed = new TransactionTemplate(transactionManager);
        Billingmaster claim = committed.execute(_ -> {
            Billingmaster line = workSafeClaim(stored);
            WCB form = workSafeForm(line, formStatus);
            if (linked) {
                line.setWcbId(form.getId());
            } else {
                form.setBilling_no(line.getBillingNo());
            }
            return line;
        });
        try {
            assertThat(nextFile(committed).getNumClaims()).isZero();

            assertThat(resubmit(claim, fromBillStatus, "", "").getAttribute("billsNotSaved")).isEqualTo(Map.of());

            TeleplanSubmission batch = nextFile(committed);
            assertThat(batch.getNumClaims()).isOne();
            List<String> records = batch.getMspFile().lines().filter(row -> !row.isBlank()).toList();
            assertThat(records).extracting(row -> row.substring(0, 3))
                    .containsExactly("VS1", "C02", "N01", "C02", "N01", "C02", "N01", "C02", "N01");
            List<String> claims = records.stream().filter(row -> row.startsWith("C02")).toList();
            assertThat(claims).extracting(row -> row.substring(51, 56)).containsExactly("19937", "19333", "19334", "19335");
            assertThat(claims).allSatisfy(record -> {
                assertThat(record).hasSize(424);
                assertThat(record.substring(139, 146)).isEqualTo(digits(claim.getBillingmasterNo()));
                // P34, then P100 and P102: a WorkSafeBC record, which holds no health number in P14.
                assertThat(record.substring(74, 75)).isEqualTo("W");
                assertThat(record.substring(25, 35)).isEqualTo("0000000000");
                assertThat(record.substring(264, 278)).isEqualTo("WC901237217300");
            });
            Billing invoice = em.find(Billing.class, claim.getBillingNo());
            assertThat(invoice.getBillingtype()).isEqualTo("WCB");
            assertThat(invoice.getStatus()).isEqualTo("O");
            assertThat(em.find(Billingmaster.class, claim.getBillingmasterNo()).getBillingstatus()).isEqualTo("O");
        } finally {
            removeCommittedBills(committed);
        }
    }

    /**
     * The claim was refused for its health number, and the clinic corrected the chart since. The form still has the old
     * number, or none, or the right one with a version code.
     */
    @ParameterizedTest(name = "from Bill Status {0}, number on the form [{1}], version on the chart [{2}]")
    @CsvSource({"true,9698658215,''", "false,9698658215,''", "true,'',''", "true,9698658215,AB", "false,9012372173AB,AB"})
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void shouldSendTheWorkSafeClaimWithTheChartNumber_whenItsFormHasAnother(boolean fromBillStatus, String formNumber,
            String version) throws Exception {
        chartVersion = version;
        TransactionTemplate committed = new TransactionTemplate(transactionManager);
        int[] form = {0};
        Billingmaster claim = committed.execute(_ -> {
            Billingmaster line = workSafeClaim("R");
            line.setPhn("9698658215");
            WCB report = workSafeForm(line, "W");
            report.setW_phn(formNumber);
            form[0] = report.getId();
            line.setWcbId(report.getId());
            line(invoice("91005", LocalDate.of(2026, 4, 1), "MSP", "O"), 0, 1, 1234, "O");
            return line;
        });
        try {
            assertThat(resubmit(claim, fromBillStatus, "", "").getAttribute("billsNotSaved")).isEqualTo(Map.of());

            TeleplanSubmission batch = nextFile(committed);
            assertThat(batch.getNumClaims()).isEqualTo(2);
            // P100 and P102 of the four records of the WorkSafeBC claim. The other claim is for MSP.
            assertThat(batch.getMspFile().lines().filter(row -> row.startsWith("C02")).map(row -> row.substring(264, 278))
                    .filter(insurer -> !insurer.isBlank())).hasSize(4).containsOnly("WC901237217300");
            assertThat(em.find(WCB.class, form[0]).getW_phn()).isEqualTo("9012372173");
        } finally {
            removeCommittedBills(committed);
        }
    }

    /** One claim that the writer cannot take stops the whole file, so such a claim stays as it was. */
    @ParameterizedTest(name = "{0}, from Bill Status {1}")
    @CsvSource({"no form,true", "no form,false", "a form that is gone,true", "two open forms,true",
            "form of another patient,true", "form of another patient,false", "form of another invoice,true",
            "form for another fee code,true", "form for another fee code,false", "another waiting claim,true",
            "number missing on the chart,true", "number missing on the chart,false", "number of another province,true",
            "number with a wrong check digit,true", "number of a newborn,true"})
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void shouldRefuseTheWorkSafeClaimAndKeepTheFile_whenItsFormDoesNotFit(String fault, boolean fromBillStatus)
            throws Exception {
        TransactionTemplate committed = new TransactionTemplate(transactionManager);
        Billingmaster claim = committed.execute(_ -> {
            Billingmaster line = workSafeClaim("R");
            if (!fault.equals("no form")) {
                WCB form = workSafeForm(line, "B");
                line.setWcbId(form.getId());
                switch (fault) {
                    case "a form that is gone" -> em.remove(form);
                    case "two open forms" -> {
                        line.setWcbId(null);
                        for (WCB open : List.of(form, workSafeForm(line, "W"))) {
                            open.setStatus("W");
                            open.setBilling_no(line.getBillingNo());
                        }
                    }
                    case "form of another patient" -> form.setDemographic_no(710001);
                    case "form of another invoice" -> form.setBilling_no(line.getBillingNo() + 1000);
                    case "form for another fee code" -> form.setW_feeitem("19938");
                    case "another waiting claim" ->
                            line(em.find(Billing.class, line.getBillingNo()), 0, 1, 100, "O").setBillingCode("19937");
                    case "number missing on the chart" -> chartNumber = "";
                    case "number of another province" -> chartNumber = "123456789";
                    case "number with a wrong check digit" -> chartNumber = "9012372174";
                    case "number of a newborn" -> line.setDependentNum("66");
                    default -> throw new IllegalArgumentException(fault);
                }
            }
            // A claim that waits already. It has to go out whatever happens to the other one.
            line(invoice("91005", LocalDate.of(2026, 4, 1), "MSP", "O"), 0, 1, 1234, "O");
            return line;
        });
        try {
            MockHttpServletRequest answer = resubmit(claim, fromBillStatus, "", "");

            String reason = "billing.billingCorrection.alert." + (fault.startsWith("number") ? "wcbHealthNumber" : "wcbForm");
            if (fromBillStatus) {
                assertThat(answer.getAttribute("billsNotSaved")).isEqualTo(Map.of(
                        String.valueOf(claim.getBillingNo()), reason));
            } else {
                assertThat(answer.getAttribute(RefusalNotice.KEY_ATTRIBUTE)).isEqualTo(reason);
            }
            Billing invoice = em.find(Billing.class, claim.getBillingNo());
            assertThat(invoice.getBillingtype()).isEqualTo("WCB");
            assertThat(invoice.getStatus()).isEqualTo("B");
            Billingmaster line = em.find(Billingmaster.class, claim.getBillingmasterNo());
            assertThat(line.getBillingstatus()).isEqualTo("R");
            assertThat(line.getNameVerify()).as("nothing of the refused edit is stored").isEqualTo("ABTE");
            assertThat(em.createQuery("select count(h) from BillingHistory h where h.billingMasterNo = :folio", Long.class)
                    .setParameter("folio", claim.getBillingmasterNo()).getSingleResult()).isZero();
            assertThat(em.createQuery("select count(w) from WCB w where w.w_reporttype = 'F' and w.status = 'O'", Long.class)
                    .getSingleResult()).as("no form was opened").isZero();
            TeleplanSubmission batch = nextFile(committed);
            assertThat(batch.getNumClaims()).isOne();
            assertThat(batch.getMspFile().lines().filter(row -> row.startsWith("C02")).toList()).singleElement()
                    .satisfies(record -> assertThat(record.substring(51, 56)).isEqualTo("00100"));
        } finally {
            removeCommittedBills(committed);
        }
    }

    /** The way out of a refusal: the page lists the patient's forms, and the posted choice replaces the old link. */
    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void shouldSendTheWorkSafeClaim_whenAFittingFormIsChosenOnAdjustBill() throws Exception {
        TransactionTemplate committed = new TransactionTemplate(transactionManager);
        int[] fitting = {0};
        Billingmaster claim = committed.execute(_ -> {
            Billingmaster line = workSafeClaim("R");
            WCB wrong = workSafeForm(line, "W");
            wrong.setW_feeitem("19938");
            line.setWcbId(wrong.getId());
            fitting[0] = workSafeForm(line, "W").getId();
            return line;
        });
        try {
            resubmit(claim, false, "", String.valueOf(fitting[0]));

            TeleplanSubmission batch = nextFile(committed);
            assertThat(batch.getNumClaims()).isOne();
            assertThat(batch.getMspFile().lines().filter(row -> row.startsWith("C02")).toList()).hasSize(4)
                    .allSatisfy(record -> assertThat(record.substring(264, 266)).isEqualTo("WC"));
            assertThat(em.find(Billingmaster.class, claim.getBillingmasterNo()).getWcbId()).isEqualTo(fitting[0]);
        } finally {
            removeCommittedBills(committed);
        }
    }

    /** Only a user who picks "Bill MSP" makes another insurer's claim an MSP one. No WorkSafeBC form matters then. */
    @ParameterizedTest(name = "{0} claim, change type [{1}]")
    @CsvSource({"MSP,''", "MSP,O", "WCB,O", "ICBC,O"})
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void shouldSendTheClaimToMsp_whenItIsAnMspClaimOrTheUserPicksMsp(String type, String changeType) throws Exception {
        TransactionTemplate committed = new TransactionTemplate(transactionManager);
        Billingmaster claim = committed.execute(_ -> {
            Billingmaster line = workSafeClaim("R");
            em.find(Billing.class, line.getBillingNo()).setBillingtype(type);
            return line;
        });
        try {
            resubmit(claim, false, changeType, "");

            TeleplanSubmission batch = nextFile(committed);
            assertThat(batch.getNumClaims()).isOne();
            String record = batch.getMspFile().lines().filter(row -> row.startsWith("C02")).findFirst().orElseThrow();
            assertThat(record.substring(25, 35)).isEqualTo("9012372173");
            assertThat(record.substring(264)).isBlank();
            assertThat(em.find(Billing.class, claim.getBillingNo()).getBillingtype()).isEqualTo("MSP");
        } finally {
            removeCommittedBills(committed);
        }
    }

    /** P34: a claim over 90 days old goes out as an ICBC claim with submission code I, and then P60 has to be Y. */
    @ParameterizedTest(name = "stored {0}, chosen {1}")
    @CsvSource({"N,Y", "Y,N"})
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void shouldSendTheMvaChoice_whenItWasChangedOnAdjustBill(String stored, String chosen) throws Exception {
        TransactionTemplate committed = new TransactionTemplate(transactionManager);
        Billingmaster claim = committed.execute(_ -> {
            em.createNativeQuery("INSERT INTO billingvisit (visittype, visit_desc, region) VALUES ('E','TEST','BC')").executeUpdate();
            Billingmaster line = line(invoice("91005", LocalDate.of(2026, 4, 1), "ICBC", "B"), 3, 1, 1234, "R");
            line.setMvaClaimCode(stored);
            return line;
        });
        try {
            resubmit(claim, false, "", action -> {
                action.setMvaClaim(chosen);
                action.setSubmissionCode("I");
            });

            assertThat(em.find(Billingmaster.class, claim.getBillingmasterNo()).getMvaClaimCode()).isEqualTo(chosen);
            assertThat(nextFile(committed).getMspFile().lines().filter(row -> row.startsWith("C02")).toList())
                    .singleElement().satisfies(record -> {
                        assertThat(record.substring(74, 75)).isEqualTo("I");
                        assertThat(record.substring(167, 176)).isEqualTo(chosen + "LU005213");
                    });
        } finally {
            removeCommittedBills(committed);
        }
    }

    /** A claim of a WorkSafeBC invoice that was sent, for a fee code that needs the report. */
    private Billingmaster workSafeClaim(String status) {
        em.createNativeQuery("INSERT INTO billingvisit (visittype, visit_desc, region) VALUES ('E','TEST','BC')").executeUpdate();
        Billingmaster line = line(invoice("91005", LocalDate.of(2026, 4, 1), "WCB", "B"), 0, 1, 1234, status);
        line.setBillingCode("19937");
        line.setClarificationCode("00");
        line.setClaimComment("");
        return line;
    }

    /** A complete report for that claim, not linked to it yet. */
    private WCB workSafeForm(Billingmaster claim, String status) {
        WCB form = new WCB();
        form.setDemographic_no(claim.getDemographicNo());
        form.setProvider_no("BCFIX");
        form.setFormCreated(Date.valueOf("2026-04-01"));
        form.setFormEdited(Date.valueOf("2026-04-01"));
        form.setStatus(status);
        form.setW_reporttype("F");
        form.setW_phn("9012372173");
        form.setW_feeitem("19937");
        form.setW_problem("");
        form.setW_clinicinfo("FAKE CLINICAL ENTRY");
        form.setW_doi(Date.valueOf("2026-03-31"));
        form.setW_estimatedate(Date.valueOf("2026-04-10"));
        form.setW_workdate(Date.valueOf("2026-04-02"));
        em.persist(form);
        return form;
    }

    /** Everything that a test of the resubmit action committed for the FAKE patients. */
    private void removeCommittedBills(TransactionTemplate committed) {
        committed.executeWithoutResult(_ -> {
            em.createNativeQuery("DELETE FROM billing_history WHERE billingmaster_no IN "
                    + "(SELECT billingmaster_no FROM billingmaster WHERE demographic_no = 710000)").executeUpdate();
            em.createNativeQuery("DELETE FROM billingmaster WHERE demographic_no = 710000").executeUpdate();
            em.createNativeQuery("DELETE FROM billing WHERE demographic_no = 710000").executeUpdate();
            em.createNativeQuery("DELETE FROM wcb WHERE demographic_no IN (710000, 710001)").executeUpdate();
            em.createNativeQuery("DELETE FROM billingvisit WHERE visittype = 'E' AND visit_desc = 'TEST'").executeUpdate();
        });
    }

    /** The claims that wait now, without keeping what the export writes. */
    private TeleplanSubmission nextFile(TransactionTemplate transaction) {
        return transaction.execute(status -> {
            status.setRollbackOnly();
            try {
                return export("91005");
            } catch (Exception failure) {
                throw new IllegalStateException("The Teleplan file was not written", failure);
            }
        });
    }

    private MockHttpServletRequest resubmit(Billingmaster claim, boolean fromBillStatus, String changeType,
                                            String chosenForm) throws Exception {
        return resubmit(claim, fromBillStatus, chosenForm, action -> action.setStatus(changeType));
    }

    /**
     * Resubmits the claim from Bill Status, or from Adjust Bill with the chosen WorkSafeBC form and other choices.
     *
     * @return the request, which holds what the action tells the user
     */
    private MockHttpServletRequest resubmit(Billingmaster claim, boolean fromBillStatus, String chosenForm,
                                            Consumer<BillingReProcessBill2Action> choices) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/billing/CA/BC/reprocessBill");
        LoggedInInfo login = new LoggedInInfo();
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);
        request.getSession().setAttribute("user", "BCFIX");
        MockHttpServletResponse response = new MockHttpServletResponse();
        Demographic patient = new Demographic();
        patient.setFirstName("ALPHA");
        patient.setLastName("FAKE");
        patient.setHin(chartNumber);
        patient.setVer(chartVersion);
        patient.setHcType("BC");
        patient.setYearOfBirth("1980");
        patient.setMonthOfBirth("02");
        patient.setDateOfBirth("29");
        CarlosProperties properties = CarlosProperties.getInstance();
        String region = properties.getProperty("billregion");
        properties.setProperty("billregion", "BC");
        ActionContext previous = ActionContext.getContext();
        ActionContext.of().withServletRequest(request).withServletResponse(response).bind();
        try (var _ = mockConstruction(DemographicData.class,
                (charts, _) -> when(charts.getDemographic(login, "710000")).thenReturn(patient))) {
            BillingReProcessBill2Action action = new BillingReProcessBill2Action();
            SecurityInfoManager security = mock(SecurityInfoManager.class);
            when(security.hasPrivilege(login, "_billing", "w", null)).thenReturn(true);
            when(security.hasPrivilege(org.mockito.Mockito.eq(login), org.mockito.Mockito.eq("_billing"), org.mockito.Mockito.eq("w"), org.mockito.Mockito.anyString())).thenReturn(true);
            when(security.isAllowedAccessToPatientRecord(org.mockito.Mockito.eq(login), org.mockito.Mockito.anyInt())).thenReturn(true);
            ReflectionTestUtils.setField(action, "securityInfoManager", security);
            if (fromBillStatus) {
                request.setParameter("billCheck", claim.getBillingNo() + "_" + claim.getBillingmasterNo());
                request.setParameter("submitOperation", "Reprocess and Resubmit Bill");
                assertThat(action.execute()).as(response::getErrorMessage).isEqualTo("save");
                return request;
            }
            String number = String.valueOf(claim.getBillingmasterNo());
            request.setParameter("billingmasterNo", number);
            request.setParameter("correctionVersion", io.github.carlos_emr.carlos.billings.ca.service.LegacyBillingCorrectionVersion
                    .bcAdjustment(masters.getBilling(claim.getBillingNo()), masters.getBillingmaster(number),
                            new MSPBillingNote().getNote(number),
                            new io.github.carlos_emr.carlos.billings.ca.bc.data.BillingNote().getNote(number)));
            request.setParameter("WCBid", chosenForm);
            action.setBillingmasterNo(String.valueOf(claim.getBillingmasterNo()));
            action.setSubmit("Resubmit Bill");
            action.setStatus("");
            action.setInsurerCode("");
            action.setProviderNo("BCFIX");
            action.setDependentNo("00");
            action.setAfterHours("0");
            action.setService_code(claim.getBillingCode());
            action.setBillingUnit("1");
            action.setBillingAmount("12.34");
            action.setDx1("010");
            action.setSubmissionCode("0");
            action.setServiceDate("20260401");
            action.setServiceLocation("E");
            action.setLocationVisit("00");
            action.setCorrespondenceCode("0");
            action.setMvaClaim(claim.getMvaClaimCode());
            action.setIcbcClaim(claim.getIcbcClaimNo());
            choices.accept(action);
            assertThat(action.execute()).as(response::getErrorMessage)
                    .isEqualTo(request.getAttribute(RefusalNotice.KEY_ATTRIBUTE) == null ? "success" : "none");
            return request;
        } finally {
            if (previous == null) ActionContext.clear(); else previous.bind();
            if (region == null) properties.remove("billregion"); else properties.setProperty("billregion", region);
        }
    }

    @Test
    // The large CI fixture flushes 16,000 lines in a single rollback transaction.
    @Transactional(timeout = 300)
    void shouldExportOnlyEligibleClaims_whenMixedBillsAreStoredInH2(@TempDir Path temp) throws Exception {
        em.unwrap(org.hibernate.Session.class).doWork(connection ->
                assertThat(connection.getMetaData().getDatabaseProductName()).isEqualTo("H2"));
        boolean large = "true".equals(System.getenv("BC_TELEPLAN_SYNTHETIC_LARGE"));
        Path output = large ? Files.createDirectory(Path.of("target", "bc-teleplan-synthetic")) : temp;
        // Explicitly flush fixtures before reading. Avoid dirty-checking every bill on each DAO query.
        em.setFlushMode(FlushModeType.COMMIT);
        em.createNativeQuery("INSERT INTO billingvisit (visittype, visit_desc, region) VALUES ('E','TEST','BC')")
                .executeUpdate();
        int last = START;
        for (int day = 1; day <= (large ? 10 : 1); day++) {
            last = exerciseBatch(output, day, large ? 1000 : 20, last);
        }
    }

    private int exerciseBatch(Path output, int day, int count, int last) throws Exception {
        LocalDate date = LocalDate.of(2026, 4, day);
        String stamp = date.format(DateTimeFormatter.BASIC_ISO_DATE);
        String practitioner = Integer.toString(91000 + day);
        TeleplanSequenceDAO sequences = new TeleplanSequenceDAO();
        sequences.saveUpdateSequence(last);
        Map<Integer, PlannedClaim> expected = new HashMap<>();
        long cents = 0;
        Billing invoice = null;
        for (int n = 0; n < count; n++) {
            int type = n % 10;
            // Each cycle starts with one two-line invoice.
            if (type != 1) {
                invoice = invoice(practitioner, date, type == 3 ? "ICBC" : "MSP", type == 8 ? "W" : "O");
            }
            int units = type == 8 ? 999 : type == 1 ? 2 : 1;
            int amount = type == 9 ? 0 : (100 + day + n) * units;
            Billingmaster row = line(invoice, n, units, amount, type == 8 ? "W" : "O");
            String note = type == 1 || type == 5 ? "TEST NOTE " + day + " " + n : "";
            if (!note.isEmpty()) {
                em.persist(new BillingNotes(row.getBillingmasterNo(), Date.valueOf(date), "BCFIX", note, 1));
            }
            expected.put(row.getBillingmasterNo(), new PlannedClaim(n, units, amount, note));
            cents += amount;
            if (type == 0) {
                // Same provider and date, but ineligible parents or children. The other provider
                // has an otherwise identical open MSP invoice.
                line(invoice, 0, 1, 1, "B");
                line(invoice, 0, 1, 1, "D");
                for (String status : List.of("B", "D")) {
                    line(invoice(practitioner, date, "MSP", status), 0, 1, 1, "O");
                }
                line(invoice(practitioner, date, "Pri", "O"), 0, 1, 1, "O");
                line(invoice("99998", date, "MSP", "O"), 0, 1, 1, "O");
            }
        }
        em.flush();
        em.clear();
        assertThat(expected).hasSize(count);
        assertThat(em.createQuery("select count(b) from Billing b where b.creator = 'BCFIX' and b.billingDate = :date",
                        Long.class).setParameter("date", Date.valueOf(date)).getSingleResult()).isEqualTo(count / 10 * 13L);
        assertThat(em.createQuery("select count(m) from Billingmaster m where m.demographicNo = 710000"
                        + " and m.serviceDate = :stamp", Long.class)
                .setParameter("stamp", stamp).getSingleResult()).isEqualTo(count / 10 * 16L);
        TeleplanSubmission batch = export(practitioner);
        assertThat(batch.getNumClaims()).isEqualTo(count);
        assertThat(batch.getBigTotal()).isEqualByComparingTo(BigDecimal.valueOf(cents, 2));
        assertThat(batch.getCoveredPractitioners()).containsExactly(practitioner);
        assertThat(batch.getHtmlFile().contains("C02:")).as("C02 validation error").isFalse();
        assertThat(batch.getHtmlFile().contains("VS1:")).as("VS1 validation error").isFalse();
        Path file = output.resolve(String.format(Locale.ROOT, "batch-%02d.msp", day));
        batch.writeFile(file.toFile());
        assertThat(sequences.getLastSequenceNumber()).isEqualTo(last);
        em.clear();
        return verifyFile(file, expected, practitioner, stamp, last);
    }

    @SuppressWarnings("deprecation") // TeleplanFileWriter's public API takes ProviderData.
    private TeleplanSubmission export(String practitioner) throws Exception {
        ProviderData provider = new ProviderData();
        provider.setOhip_no(practitioner);
        TeleplanFileWriter writer = new TeleplanFileWriter();
        writer.setBillingmasterDAO(masters);
        Demographic worker = new Demographic();
        worker.setFirstName("ALPHA");
        worker.setLastName("FAKE");
        worker.setHin(chartNumber);
        worker.setVer(chartVersion);
        worker.setSex("F");
        DemographicManager charts = mock(DemographicManager.class);
        when(charts.getDemographic(any(), eq("710000"))).thenReturn(worker);
        writer.setDemographicManager(charts);
        return writer.getSubmission(new LoggedInInfo(), false, new ProviderData[]{provider}, CENTRE);
    }

    private Billing invoice(String practitioner, LocalDate date, String type, String status) {
        Billing bill = new Billing();
        bill.setProviderNo("BCFIX");
        bill.setCreator("BCFIX");
        bill.setProviderOhipNo(practitioner);
        bill.setBillingDate(Date.valueOf(date));
        bill.setVisitDate(Date.valueOf(date));
        bill.setDemographicNo(710000);
        bill.setDemographicName("TEST,ALPHA");
        bill.setBillingtype(type);
        bill.setStatus(status);
        em.persist(bill);
        return bill;
    }

    private Billingmaster line(Billing invoice, int index, int units, int amount, String status) {
        int type = index % 10;
        int example = index % 50;
        boolean newborn = type == 4 || example == 22;
        Billingmaster row = new Billingmaster();
        row.setBillingNo(invoice.getId());
        row.setDemographicNo(710000);
        row.setBillingstatus(status);
        row.setDatacenter(CENTRE);
        row.setClaimcode("C02");
        row.setPractitionerNo(invoice.getProviderOhipNo());
        row.setPayeeNo(PAYEE);
        row.setServiceDate(new Date(invoice.getBillingDate().getTime()).toLocalDate()
                .format(DateTimeFormatter.BASIC_ISO_DATE));
        row.setPhn("9012372173"); // §1.14.2 worked example
        row.setNameVerify("ABTE");
        row.setDependentNum(newborn ? "66" : "00");
        row.setBillingUnit(Integer.toString(units));
        row.setAfterHour(type == 6 ? "E" : "0");
        row.setBillingCode(FEES[type]);
        row.setBillAmount(BigDecimal.valueOf(amount, 2).toPlainString());
        row.setSubmissionCode("0");
        row.setDxCode1("010");
        row.setServiceLocation("E");
        row.setBirthDate(newborn ? "20260401" : "19800229");
        row.setCorrespondenceCode(type == 1 ? "N" : type == 5 ? "B" : "0");
        row.setClaimComment(type == 0 ? "TEST COMMENT" : "");
        row.setMvaClaimCode(type == 3 ? "Y" : "N");
        if (type == 3) {
            row.setIcbcClaimNo("LU005213"); // §1.14.5
        }
        if (type == 6 || type == 9) {
            row.setReferralFlag1("T");
            row.setReferralNo1("99996");
        }
        if (type == 2 || type == 7) {
            // Include a local reprocessed PP claim, a newborn and a WC registration.
            String insurer = switch (example) {
                case 12, 22 -> "PP";
                case 32 -> "WC";
                default -> type == 2 ? "AB" : "NU";
            };
            boolean local = insurer.equals("PP") || insurer.equals("WC");
            row.setOinInsurerCode(insurer);
            row.setOinRegistrationNo(local ? (example == 12 ? "" : "9012372173") : "12345678");
            row.setOinBirthdate(row.getBirthDate());
            row.setOinFirstName("ALPHA");
            row.setOinSurname("TEST");
            row.setOinSexCode("F");
            row.setOinAddress("1 TEST ST");
            row.setOinAddress3("TEST CITY");
            row.setOinAddress4(local ? "BC" : type == 2 ? "ALBERTA" : "NUNAVUT");
            row.setOinPostalcode(local ? "V8V8V8" : type == 2 ? "T2T2T2" : "X0A0H0");
        }
        em.persist(row);
        return row;
    }

    private static int verifyFile(Path file, Map<Integer, PlannedClaim> expected, String practitioner,
                                  String stamp, int last) throws Exception {
        String[] records = Files.readString(file, StandardCharsets.US_ASCII).split("\\r\\n", -1);
        assertThat(records.length).as("record count including final CRLF").isEqualTo(2 + expected.size() + expected.size() / 5);
        assertThat(records[records.length - 1]).as("final CRLF").isEmpty();
        int sequence = last % 9_999_999 + 1;
        String header = "VS1A1234" + digits(sequence) + "V6242OSCAR_MCMASTER" + " ".repeat(11)
                + "V1.1      20030930OSCAR MCMASTER" + " ".repeat(26) + "(905) 575-1300 " + " ".repeat(82);
        assertThat(records[0]).isEqualTo(header);
        // The DAO does not guarantee invoice order. Use the returned P54 folio exactly once.
        for (int i = 1; i < records.length - 1; i++) {
            String record = records[i];
            assertThat(record).as("record %d", i).hasSize(424);
            int folio = Integer.parseInt(record.substring(139, 146));
            PlannedClaim claim = expected.remove(folio);
            assertThat(claim).as("eligible, unique folio at record %d", i).isNotNull();
            sequence = sequence % 9_999_999 + 1;
            assertThat(record).as("C02 record %d", i).isEqualTo("C02A1234" + digits(sequence)
                    + PAYEE + practitioner + claim.fields(stamp, folio));
            if (!claim.note().isEmpty()) {
                sequence = sequence % 9_999_999 + 1;
                assertThat(records[++i]).as("N01 at record %d", i).isEqualTo("N01A1234" + digits(sequence)
                        + PAYEE + practitioner + "A" + pad(claim.note(), 400));
            }
        }
        assertThat(expected).isEmpty();
        return sequence;
    }

    private static String pad(String text, int width) {
        return text + " ".repeat(width - text.length());
    }

    private static String digits(int value) {
        return String.format(Locale.ROOT, "%07d", value);
    }

    private record PlannedClaim(int index, int units, int cents, String note) {
        String fields(String stamp, int folio) {
            int type = index % 10;
            boolean reciprocal = type == 2 || type == 7;
            String birthDate = type == 4 || index % 50 == 22 ? "20260401" : "19800229";
            String registration = switch (index % 50) {
                case 12 -> "PP901237217300";
                case 22 -> "PP901237217366";
                case 32 -> "WC901237217300";
                default -> (type == 2 ? "AB" : "NU") + "000012345678";
            };
            boolean bc = registration.startsWith("PP") || registration.startsWith("WC");
            String identity = reciprocal ? "0".repeat(16) : "9012372173ABTE" + (type == 4 ? "66" : "00");
            String extension = reciprocal ? registration + birthDate
                    + pad("ALPHA", 12) + " " + pad("TEST", 18) + "F"
                    + pad("1 TEST ST", 25) + " ".repeat(25) + pad("TEST CITY", 25)
                    + pad(bc ? "BC" : type == 2 ? "ALBERTA" : "NUNAVUT", 25) + (bc ? "V8V8V8" : type == 2 ? "T2T2T2" : "X0A0H0")
                    : " ".repeat(160);
            return identity + String.format(Locale.ROOT, "%03d", units) + "00  " + (type == 6 ? "E" : "0")
                    + "00" + FEES[type] + digits(cents) + "0" + stamp + "000 " + pad("010", 30)
                    + "E" + (type == 6 || type == 9 ? "T99996" : "000000") + "0".repeat(18)
                    + birthDate + digits(folio)
                    + (type == 1 ? "N" : type == 5 ? "B" : "0") + pad(type == 0 ? "TEST COMMENT" : "", 20)
                    + (type == 3 ? "YLU005213" : "N00000000") + "0".repeat(30) + " ".repeat(58) + extension;
        }
    }
}
