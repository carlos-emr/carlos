/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.billings.ca.bc;

import java.util.List;
import static org.assertj.core.api.Assertions.assertThat;
import io.github.carlos_emr.carlos.billings.ca.bc.Teleplan.WCBTeleplanSubmission;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import io.github.carlos_emr.carlos.entities.WCB;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@Tag("unit")
class WcbContactPhoneUnitTest {
    @ParameterizedTest
    @ValueSource(strings = {"+14165550100;ext=22", "416-555-0100 ext. 22", "(416) 555-0100 x22"})
    void shouldKeepTheSubscriberNumber_notTheExtension(String value) {
        assertThat(WcbContactPhone.read(value)).isEqualTo(new WcbContactPhone("416", "5550100"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"+442079460100", "+44 20 7946 0100", ""})
    void shouldLeaveTeleplanNumberBlank_whenUnsupported(String value) {
        assertThat(WcbContactPhone.read(value)).isEqualTo(new WcbContactPhone("", ""));
    }

    @Test
    void shouldKeepClaimBytesAndBilledCentsUnchanged_whenCorrectingTheWorkerPhone() {
        var patient = new Demographic();
        patient.setFirstName("Synthetic");
        patient.setLastName("Worker");

        var submission = new WCBTeleplanSubmission(patient, "901237217300");
        var billing = new Billingmaster();
        billing.setDemographicNo(42);
        billing.setBillingUnit("1");
        billing.setBillingCode("19950");
        billing.setBillAmount("12.34");
        billing.setServiceDate("20260101");
        var correction = new WCB();
        correction.setW_doi(new java.util.Date(0));

        String claim = submission.Line1("1", billing, correction);
        var worker = WcbContactPhone.home("+16045550123;ext=001");
        correction.setW_area(worker.area());
        correction.setW_phone(worker.number());
        assertThat(submission.Line1("1", billing, correction)).isEqualTo(claim);
        assertThat(claim.substring(51, 63)).isEqualTo("199500001234");
    }

    @Test
    void shouldKeepWorkerAndEmployerFields_inTheTeleplanNote() {
        var worker = WcbContactPhone.home("604-555-0123 ext. 001");
        var employer = WcbContactPhone.read("+12505550199;ext=002");
        WCB correction = new WCB();
        correction.setW_reporttype("F");
        correction.setW_estimatedate(new java.util.Date(0));
        correction.setW_workdate(new java.util.Date(0));
        correction.setW_area(worker.area());
        correction.setW_phone(worker.number());
        correction.setW_emparea(employer.area());
        correction.setW_empphone(employer.number());

        String note = new WCBTeleplanSubmission(new Demographic(), "901237217300")
                .Line2("1", new Billingmaster(), correction);
        assertThat(note).hasSize(426);
        assertThat(note.substring(208, 218)).isEqualTo("6045550123");
        assertThat(note.substring(269, 279)).isEqualTo("2505550199");
    }

    /** Reports that CARLOS saved before the save itself took the line breaks out. */
    @Test
    void shouldSendOneBlank_forEachLineBreakOfASavedReport() {
        WCB report = new WCB();
        report.setW_problem("FAKE first line\r\nsecond line");
        report.setW_capreason("FAKE lifting\r\nbending");
        report.setW_clinicinfo("a\r\n" + "b".repeat(398) + "SECOND PART");
        report.setW_reporttype("F");
        report.setW_estimatedate(new java.util.Date(0));
        report.setW_workdate(new java.util.Date(0));
        report.setW_ftreatment("FAKE\r\nice");
        report.setW_diagnosis("FAKE strain\r\nleft knee");
        var submission = new WCBTeleplanSubmission(new Demographic(), "901237217300");

        String first = submission.Line2("1", new Billingmaster(), report);
        String problem = submission.Line4("1", new Billingmaster(), report);
        String clinical = submission.Line6("1", new Billingmaster(), report);
        String rest = submission.Line8("1", new Billingmaster(), report);

        assertThat(first).contains("FAKE ice".concat(" ".repeat(17)) + "FAKE strain left knee".concat(" ".repeat(99)));
        assertThat(List.of(first, problem, clinical, rest)).isNotEmpty()
                .allSatisfy(note -> assertThat(note).hasSize(426).isNotEmpty().doesNotContain("?"));
        assertThat(problem.substring(26, 186)).isEqualTo("FAKE first line second line".concat(" ".repeat(133)));
        assertThat(problem.substring(186).stripTrailing()).isEqualTo("FAKE lifting bending");
        assertThat(clinical.substring(26)).isEqualTo("a " + "b".repeat(398));
        assertThat(rest.substring(26).stripTrailing()).isEqualTo("SECOND PART");

        report.setW_clinicinfo("FAKE short\r\nnote");
        assertThat(submission.Line8("1", new Billingmaster(), report).substring(26).stripTrailing())
                .isEqualTo("Clinical Information Complete");
    }

    @Test
    void shouldPreserveOriginalFieldFallbacks_whenLegacyContactCannotBeParsed() {
        assertThat(WcbContactPhone.read(null)).isEqualTo(new WcbContactPhone(null, null));
        assertThat(WcbContactPhone.read("unknown")).isEqualTo(new WcbContactPhone("unknown", "unknown"));
        assertThat(WcbContactPhone.read("1-2")).isEqualTo(new WcbContactPhone("1-2", "1-2"));
        assertThat(WcbContactPhone.home("1-2")).isEqualTo(new WcbContactPhone("1-2", "12"));
        assertThat(WcbContactPhone.home("604-555-0123 office")).isEqualTo(new WcbContactPhone("604", "5550123"));
        assertThat(WcbContactPhone.read("555-0123")).isEqualTo(new WcbContactPhone("555", "0123"));
        assertThat(WcbContactPhone.read("310-0123")).isEqualTo(new WcbContactPhone("", "3100123"));
    }
}
