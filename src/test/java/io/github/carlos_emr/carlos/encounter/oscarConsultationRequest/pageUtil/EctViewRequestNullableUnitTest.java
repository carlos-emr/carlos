// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import io.github.carlos_emr.carlos.commn.model.ConsultationRequest;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.managers.ConsultationManager;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.api.parallel.Resources;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@Tag("unit")
@Tag("fast")
class EctViewRequestNullableUnitTest extends CarlosUnitTestBase {
    @Test
    @ResourceLock(Resources.TIME_ZONE)
    void shouldPreserveStoredCalendarDates_whenTheDefaultTimeZoneChanges() {
        var demographics = mock(DemographicManager.class);
        when(demographics.getDemographic(any(), eq(42))).thenReturn(mock(Demographic.class));
        var loader = new ConsultationFormValuesLoader(mock(ConsultationManager.class), demographics,
                mock(ProviderDao.class));
        var previous = TimeZone.getDefault();
        try {
            for (String zone : List.of("Pacific/Honolulu", "Pacific/Kiritimati")) {
                TimeZone.setDefault(TimeZone.getTimeZone(zone));
                var consult = new ConsultationRequest();
                consult.setDemographicId(42);
                consult.setReferralDate(java.sql.Date.valueOf("2026-03-04"));
                consult.setAppointmentDate(java.sql.Date.valueOf("2026-12-30"));
                consult.setFollowUpDate(new java.util.Date(java.sql.Date.valueOf("2027-01-06").getTime()));
                var form = new EctConsultationFormRequest2Form();

                loader.fillStoredValues(mock(LoggedInInfo.class), form, consult, List.of());

                assertThat(form.getReferalDate()).as(zone).isEqualTo("2026-03-04");
                assertThat(form.getAppointmentDate()).as(zone).isEqualTo("2026-12-30");
                assertThat(form.getFollowUpDate()).as(zone).isEqualTo("2027-01-06");
            }
        } finally {
            TimeZone.setDefault(previous);
        }
    }

    @ParameterizedTest
    @CsvSource(nullValues = "none", value = {
            "2026-12-30, none, 2026-12-30, '', ''",
            "2026-12-30, 14:05:00, 2026-12-30, 2, 5",
            "none, 14:05:00, '', '', ''",
            "none, none, '', '', ''"})
    void shouldShowTheStoredAppointment_withAsMuchAsIsKnown(String date, String time, String shownDate, String hour,
            String minute) {
        var demographics = mock(DemographicManager.class);
        when(demographics.getDemographic(any(), eq(42))).thenReturn(mock(Demographic.class));
        var consult = new ConsultationRequest();
        consult.setDemographicId(42);
        consult.setAppointmentDate(date == null ? null : java.sql.Date.valueOf(date));
        consult.setAppointmentTime(time == null ? null : java.sql.Time.valueOf(time));
        var form = new EctConsultationFormRequest2Form();

        new ConsultationFormValuesLoader(mock(ConsultationManager.class), demographics, mock(ProviderDao.class))
                .fillStoredValues(mock(LoggedInInfo.class), form, consult, List.of());

        assertThat(form.getAppointmentDate()).isEqualTo(shownDate);
        assertThat(java.util.Objects.toString(form.getAppointmentHour(), "")).isEqualTo(hour);
        assertThat(java.util.Objects.toString(form.getAppointmentMinute(), "")).isEqualTo(minute);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldRenderAbsentFieldsAsBlank_withoutChangingPopulatedValues(boolean absent) {
        var info = mock(LoggedInInfo.class);
        var manager = mock(ConsultationManager.class);
        when(manager.getExtValuesAsMap(any())).thenReturn(Map.of());
        var demographics = mock(DemographicManager.class);
        var patient = mock(Demographic.class);
        when(demographics.getDemographic(info, 42)).thenReturn(patient);
        var consult = new ConsultationRequest();
        consult.setDemographicId(42);
        consult.setReferralDate(absent ? null : java.sql.Date.valueOf("2026-09-27"));
        consult.setServiceId(absent ? null : 7);
        consult.setReasonForReferral("Retain clinical content");
        var form = new EctConsultationFormRequest2Form();
        new ConsultationFormValuesLoader(manager, demographics, mock(ProviderDao.class))
                .fillStoredValues(info, form, consult, List.of());
        assertThat(form.getReferalDate()).isEqualTo(absent ? "" : "2026-09-27");
        assertThat(form.getService()).isEqualTo(absent ? "" : "7");
        assertThat(form.getReasonForConsultation()).isEqualTo("Retain clinical content");
        assertThat(consult.getReferralDate()).isEqualTo(absent ? null : java.sql.Date.valueOf("2026-09-27"));
    }

    @Test
    void shouldShowSavedConsultationAddressOnce_withApostropheAndAmpersand() {
        var info = mock(LoggedInInfo.class);
        var manager = mock(ConsultationManager.class);
        when(manager.getExtValuesAsMap(any())).thenReturn(Map.of());
        var demographics = mock(DemographicManager.class);
        var patient = mock(Demographic.class);
        when(patient.getAddress()).thenReturn("O'Brien & Co, 5 Queen's Quay");
        when(patient.getCity()).thenReturn("St. John's");
        when(patient.getProvince()).thenReturn("CA-NL");
        when(patient.getPostal()).thenReturn("A1C 5M2");
        when(demographics.getDemographic(info, 42)).thenReturn(patient);
        var consult = new ConsultationRequest();
        consult.setDemographicId(42);
        var form = new EctConsultationFormRequest2Form();
        new ConsultationFormValuesLoader(manager, demographics, mock(ProviderDao.class))
                .fillStoredValues(info, form, consult, List.of());

        // Plain text, one line per part: no markup is built from the patient's address.
        assertThat(form.getPatientAddress())
                .isEqualTo("O'Brien & Co, 5 Queen's Quay\nSt. John's, NL\nA1C 5M2");
        // What ConsultationFormRequest.jsp writes for it: encoded once, lines broken (#6946).
        assertThat(renderedAsTheFormDoes(form.getPatientAddress()))
                .isEqualTo("O'Brien &amp; Co, 5 Queen's Quay<br/>St. John's, NL<br/>A1C 5M2");
    }

    @Test
    void shouldShowMarkupInAnAddressAsText_whenTheFormBreaksItsLines() {
        // A literal "<br />" or a tag typed into the address is text: only the address's own line breaks
        // become <br/> on the page.
        assertThat(renderedAsTheFormDoes("1 Main St <br /><script>alert(1)</script>\r\nToronto, ON"))
                .isEqualTo("1 Main St &lt;br /&gt;&lt;script&gt;alert(1)&lt;/script&gt;<br/>Toronto, ON");
    }

    @Test
    void shouldRenderTheAddressAsThisTestDoes_forTheFormsAddressCell() throws java.io.IOException {
        // Keeps renderedAsTheFormDoes in step with the page.
        String page = java.nio.file.Files.readString(java.nio.file.Path.of(
                "src/main/webapp/WEB-INF/jsp/encounter/oscarConsultationRequest/ConsultationFormRequest.jsp"));
        String assembler = java.nio.file.Files.readString(java.nio.file.Path.of(
                "src/main/java/io/github/carlos_emr/carlos/encounter/oscarConsultationRequest/pageUtil/CarlosConsultationFormRequestViewModelAssembler.java"));
        assertThat(page).contains("${carlos:forHtmlContentWithBreaks(page.patientAddress)}");
        assertThat(assembler).contains("thisForm.getPatientAddress()");
    }

    /** The address cell's expression in ConsultationFormRequest.jsp. */
    private static String renderedAsTheFormDoes(String address) {
        return io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlContentWithBreaks(address);
    }
}
