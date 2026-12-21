/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.form;

import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.db.LegacyJdbcQuery;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementsDataBeanHandler;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Properties;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** Exercise the JDBC-to-form boundary without a live chart or a clinic connection. */
@Tag("unit")
class PhoneFormPrefillUnitTest {
    private static final int DEMOGRAPHIC = 42;
    private static final String HOME = "604-555-0123 ext. 002";
    private static final String BOTH = HOME + "  250-555-0199";

    private static ResultSet patient() throws SQLException {
        ResultSet row = mock(ResultSet.class);
        when(row.next()).thenReturn(true, false);
        when(row.getString("demographic_no")).thenReturn("42");
        when(row.getString("year_of_birth")).thenReturn("2001");
        when(row.getString("month_of_birth")).thenReturn("03");
        when(row.getString("date_of_birth")).thenReturn("17");
        when(row.getString("first_name")).thenReturn("Sample");
        when(row.getString("last_name")).thenReturn("Patient");
        when(row.getString("phone")).thenReturn("+16045550123;ext=002");
        when(row.getString("phone2")).thenReturn("+12505550199");
        return row;
    }

    private static Stream<Arguments> forms() {
        return Stream.of(
                form(FrmAdfV2Record::new, "c_phone", HOME),
                form(FrmBCClientChartChecklistRecord::new, "c_phone", BOTH),
                form(FrmConsultantRecord::new, "p_phone", HOME),
                form(FrmInvoiceRecord::new, "c_phone", BOTH),
                form(FrmLabReqRecord::new, "phoneNumber", HOME),
                form(FrmMentalHealthRecord::new, "c_homePhone", HOME),
                form(FrmRhImmuneGlobulinRecord::new, "phone", HOME));
    }

    private static Arguments form(Supplier<FrmRecord> factory, String field, String expected) {
        return Arguments.of(factory, field, expected);
    }

    @ParameterizedTest(name = "{index} – {1}")
    @MethodSource("forms")
    void shouldDisplayOnlyTheRequestedPatientLines_whenPrefillingNewForms(
            Supplier<FrmRecord> factory, String field, String expected) throws Exception {
        ResultSet patient = patient();
        ClinicDAO clinic = mock(ClinicDAO.class);
        try (var beans = mockStatic(SpringUtils.class);
             var measurements = mockStatic(EctMeasurementsDataBeanHandler.class);
             var queries = mockStatic(LegacyJdbcQuery.class)) {
            beans.when(() -> SpringUtils.getBean(ClinicDAO.class)).thenReturn(clinic);
            queries.when(() -> LegacyJdbcQuery.getPreparedResultSet(anyString(), eq(DEMOGRAPHIC))).thenReturn(patient);
            Properties values = factory.get().getFormRecord(null, DEMOGRAPHIC, 0);
            assertThat(values).containsEntry(field, expected);
        }
    }

    @Test
    void shouldShowCurrentChartNumbersBesideTheOriginalAnswer_whenReopeningTheChecklist() throws Exception {
        ResultSet patient = patient();
        Properties saved = new Properties();
        saved.setProperty("c_phone", "Original handwritten phone");
        try (var beans = mockStatic(SpringUtils.class);
             var forms = mockConstruction(FrmRecordHelp.class, (form, _) ->
                     when(form.getFormRecord(anyString(), eq(DEMOGRAPHIC), eq(7))).thenReturn(saved));
             var queries = mockStatic(LegacyJdbcQuery.class)) {
            queries.when(() -> LegacyJdbcQuery.getPreparedResultSet(anyString(), eq(DEMOGRAPHIC))).thenReturn(patient);
            var values = new FrmBCClientChartChecklistRecord().getFormRecord(null, DEMOGRAPHIC, 7);
            assertThat(values).containsEntry("c_phone", "Original handwritten phone").containsEntry("c_phone_cur", BOTH);
        }
    }

    @Test
    void shouldPrefillTheGrowthChartWithoutRequestingUnusedPhoneColumns() throws Exception {
        ResultSet patient = patient();
        try (var beans = mockStatic(SpringUtils.class);
             var queries = mockStatic(LegacyJdbcQuery.class)) {
            queries.when(() -> LegacyJdbcQuery.getPreparedResultSet(anyString(), eq(DEMOGRAPHIC))).thenAnswer(call -> {
                String projection = call.getArgument(0);
                assertThat(projection).doesNotContainIgnoringCase("phone").doesNotContain("*");
                return patient;
            });
            Properties values = new FrmGrowthChartRecord().getFormRecord(null, DEMOGRAPHIC, 0);
            assertThat(values).containsEntry("patientName", "Sample Patient").doesNotContainKeys("phone", "phone2");
        }
    }
}
