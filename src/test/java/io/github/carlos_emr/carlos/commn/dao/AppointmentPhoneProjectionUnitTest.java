/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.appointment.dto.PatientAppointmentExportRow;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("unit")
class AppointmentPhoneProjectionUnitTest {
    @ParameterizedTest
    @CsvSource({"+14165550100;ext=22, 416-555-0100 ext. 22", "call first, call first", "~, ~"})
    void shouldApplyTheSharedDisplayFormat_inBothReportProjections(String raw, String displayed) {
        if ("~".equals(raw)) raw = null;
        if ("~".equals(displayed)) displayed = null;
        Object[] daySheet = new Object[22];
        daySheet[15] = raw;
        daySheet[20] = 42;
        assertThat(AppointmentDaySheetRow.from(daySheet).phone()).isEqualTo(displayed);

        var export = new PatientAppointmentExportRow(null, null, raw, raw, null, null, null, null, null, null);
        assertThat(export.phone()).isEqualTo(displayed);
        assertThat(export.alternatePhone()).isEqualTo(displayed);

        var billing = new io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO.PatientPhones(raw, raw);
        assertThat(billing.phone()).isEqualTo(displayed);
        assertThat(billing.phone2()).isEqualTo(displayed);
        var specialist = new io.github.carlos_emr.carlos.consultation.dto.SpecialistListRow(
                1, "", "", "", "", raw, raw, "", "", "");
        assertThat(specialist.phoneNumber()).isEqualTo(displayed);
        assertThat(specialist.faxNumber()).isEqualTo(displayed);
        var patient = new io.github.carlos_emr.carlos.demographic.dto.DemographicListItemDTO();
        patient.setPhone(raw);
        patient.setCellPhone(raw);
        assertThat(patient.getPhone()).isEqualTo(displayed);
        assertThat(patient.getCellPhone()).isEqualTo(displayed);
        assertThat(io.github.carlos_emr.carlos.report.data.DemographicReportColumns.display("phone", raw))
                .isEqualTo(displayed);
        assertThat(io.github.carlos_emr.carlos.report.data.DemographicReportColumns.display("email", raw))
                .isEqualTo(raw);
    }
}
