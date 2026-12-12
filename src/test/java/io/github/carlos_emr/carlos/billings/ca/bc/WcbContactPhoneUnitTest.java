/* Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later. */
package io.github.carlos_emr.carlos.billings.ca.bc;

import static org.assertj.core.api.Assertions.assertThat;
import io.github.carlos_emr.carlos.billing.CA.BC.model.Wcb;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.WcbSb;
import io.github.carlos_emr.carlos.billings.ca.bc.Teleplan.WCBTeleplanSubmission;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import io.github.carlos_emr.carlos.entities.WCB;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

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
        var manager = mock(DemographicManager.class);
        var info = mock(LoggedInInfo.class);
        var patient = new Demographic();
        patient.setFirstName("Synthetic");
        patient.setLastName("Worker");
        when(manager.getDemographic(info, "42")).thenReturn(patient);

        var submission = new WCBTeleplanSubmission();
        submission.setDemographicManager(manager);
        var billing = new Billingmaster();
        billing.setDemographicNo(42);
        billing.setBillingUnit("1");
        billing.setBillingCode("19950");
        billing.setBillAmount("12.34");
        billing.setServiceDate("20260101");
        var correction = new WCB();
        correction.setW_doi(new java.util.Date(0));

        String claim = submission.Line1(info, "1", billing, correction);
        var worker = WcbContactPhone.home("+16045550123;ext=001");
        correction.setW_area(worker.area());
        correction.setW_phone(worker.number());
        assertThat(submission.Line1(info, "1", billing, correction)).isEqualTo(claim);
        assertThat(claim.substring(51, 63)).isEqualTo("199500001234");
    }

    @Test
    void shouldKeepWorkerAndEmployerFields_inBothTeleplanNoteLayouts() {
        var worker = WcbContactPhone.home("604-555-0123 ext. 001");
        var employer = WcbContactPhone.read("+12505550199;ext=002");
        Wcb form = new Wcb();
        form.setBillAmount("12.34");
        form.setReportType("F");
        form.setArea(worker.area());
        form.setPhone(worker.number());
        form.setEmpArea(employer.area());
        form.setEmpPhone(employer.number());

        WCB correction = new WCB();
        correction.setW_reporttype("F");
        correction.setW_estimatedate(new java.util.Date(0));
        correction.setW_workdate(new java.util.Date(0));
        correction.setW_area(worker.area());
        correction.setW_phone(worker.number());
        correction.setW_emparea(employer.area());
        correction.setW_empphone(employer.number());

        String original = new WcbSb(form, "1").Line2("1");
        String revised = new WCBTeleplanSubmission().Line2("1", new Billingmaster(), correction);
        for (String note : java.util.List.of(original, revised)) {
            assertThat(note).hasSize(426);
            assertThat(note.substring(208, 218)).isEqualTo("6045550123");
            assertThat(note.substring(269, 279)).isEqualTo("2505550199");
        }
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
