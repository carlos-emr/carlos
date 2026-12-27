/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.form;

import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.db.LegacyJdbcQuery;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Properties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("unit")
class FrmLegacyJdbcClosureUnitTest extends CarlosUnitTestBase {

    private ClinicDAO clinicDao;

    @BeforeEach
    void setUp() {
        registerMock(io.github.carlos_emr.carlos.managers.DemographicManager.class,
                mock(io.github.carlos_emr.carlos.managers.DemographicManager.class));
        registerMock(io.github.carlos_emr.carlos.commn.dao.DemographicExtDao.class,
                mock(io.github.carlos_emr.carlos.commn.dao.DemographicExtDao.class));
        clinicDao = mock(ClinicDAO.class);
        registerMock(ClinicDAO.class, clinicDao);
    }

    @Test
    void shouldCloseResultSetOnSuccessAndError_inFrmLabReqRecordGetFormRecord() throws Exception {
        Clinic clinic = new Clinic();
        clinic.setClinicName("FAKE Clinic");
        clinic.setClinicProvince("ON");
        clinic.setClinicAddress("123 Fake St");
        clinic.setClinicCity("Toronto");
        clinic.setClinicPostal("M1M 1M1");
        when(clinicDao.getClinic()).thenReturn(clinic);

        ResultSet okRs = mock(ResultSet.class);
        when(okRs.next()).thenReturn(true);
        when(okRs.getString("demographic_no")).thenReturn("42");
        when(okRs.getString("patientName")).thenReturn("FAKE, Patient");
        when(okRs.getString("hin")).thenReturn("1234567890");
        when(okRs.getString("ver")).thenReturn("AB");
        when(okRs.getString("year_of_birth")).thenReturn("1980");
        when(okRs.getString("month_of_birth")).thenReturn("05");
        when(okRs.getString("date_of_birth")).thenReturn("15");
        when(okRs.getString("phone")).thenReturn("416-555-0100");
        when(okRs.getString("address")).thenReturn("123 Fake St");
        when(okRs.getString("city")).thenReturn("Toronto");
        when(okRs.getString("postal")).thenReturn("M1M 1M1");
        when(okRs.getString("province")).thenReturn("ON");
        when(okRs.getString("sex")).thenReturn("F");
        when(okRs.getString("provider_no")).thenReturn("999");

        ResultSet emptyRs = mock(ResultSet.class);
        when(emptyRs.next()).thenReturn(false);

        ResultSet failRs = mock(ResultSet.class);
        when(failRs.next()).thenThrow(new SQLException("synthetic read error"));

        try (MockedStatic<LegacyJdbcQuery> jdbc = mockStatic(LegacyJdbcQuery.class)) {
            jdbc.when(() -> LegacyJdbcQuery.getPreparedResultSet(anyString(), any()))
                    .thenReturn(okRs, emptyRs, failRs);

            var record = new FrmLabReqRecord();
            Properties loaded = record.getFormRecord(mock(LoggedInInfo.class), 42, 0);
            assertThat(loaded.getProperty("demographic_no")).isEqualTo("42");
            assertThat(loaded.getProperty("clinicName")).isEqualTo("FAKE Clinic");
            verify(okRs).close();

            Properties empty = record.getFormRecord(mock(LoggedInInfo.class), 42, 0);
            assertThat(empty.getProperty("demographic_no")).isNull();
            verify(emptyRs).close();

            assertThatThrownBy(() -> record.getFormRecord(mock(LoggedInInfo.class), 42, 0))
                    .isInstanceOf(SQLException.class);
            verify(failRs).close();
        }
    }

    @Test
    void shouldCloseResultSetsAndHandleMalformedSpecialtyTags_inFrmLabReqRecordGetFormCustRecord() throws Exception {
        when(clinicDao.getClinic()).thenReturn(null);

        ResultSet sameProvRs = mock(ResultSet.class);
        when(sameProvRs.next()).thenReturn(true);
        when(sameProvRs.getString("ohip_no")).thenReturn("123456");
        when(sameProvRs.getString("comments")).thenReturn("<xml_p_specialty_code>unterminated");
        when(sameProvRs.getString("provName")).thenReturn("FAKE, Doc");

        ResultSet sameProvNoTagRs = mock(ResultSet.class);
        when(sameProvNoTagRs.next()).thenReturn(true);
        when(sameProvNoTagRs.getString("ohip_no")).thenReturn("123456");
        when(sameProvNoTagRs.getString("comments")).thenReturn("plain comment");
        when(sameProvNoTagRs.getString("provName")).thenReturn("FAKE, Doc2");

        ResultSet sameProvEmptyRs = mock(ResultSet.class);
        when(sameProvEmptyRs.next()).thenReturn(false);

        ResultSet reqProvRs = mock(ResultSet.class);
        when(reqProvRs.next()).thenReturn(true);
        when(reqProvRs.getString("ohip_no")).thenReturn("");
        when(reqProvRs.getString("comments")).thenReturn("<xml_p_specialty_code>12</xml_p_specialty_code>");
        when(reqProvRs.getString("provName")).thenReturn("FAKE, ReqDoc");

        ResultSet demoProvRs = mock(ResultSet.class);
        when(demoProvRs.next()).thenReturn(true);
        when(demoProvRs.getString("ohip_no")).thenReturn("654321");
        when(demoProvRs.getString("comments")).thenReturn("");
        when(demoProvRs.getString("provName")).thenReturn("FAKE, DemoDoc");

        ResultSet reqProvWithOhipRs = mock(ResultSet.class);
        when(reqProvWithOhipRs.next()).thenReturn(true);
        when(reqProvWithOhipRs.getString("ohip_no")).thenReturn("111111");
        when(reqProvWithOhipRs.getString("comments")).thenReturn(null);
        when(reqProvWithOhipRs.getString("provName")).thenReturn("FAKE, ReqDoc2");

        ResultSet demoProvSkippedOhipRs = mock(ResultSet.class);
        when(demoProvSkippedOhipRs.next()).thenReturn(true);
        when(demoProvSkippedOhipRs.getString("ohip_no")).thenReturn("222222");
        when(demoProvSkippedOhipRs.getString("comments")).thenReturn(null);
        when(demoProvSkippedOhipRs.getString("provName")).thenReturn("FAKE, DemoDoc2");

        ResultSet diffEmpty1 = mock(ResultSet.class);
        when(diffEmpty1.next()).thenReturn(false);
        ResultSet diffEmpty2 = mock(ResultSet.class);
        when(diffEmpty2.next()).thenReturn(false);

        try (MockedStatic<LegacyJdbcQuery> jdbc = mockStatic(LegacyJdbcQuery.class)) {
            jdbc.when(() -> LegacyJdbcQuery.getPreparedResultSet(anyString(), any()))
                    .thenReturn(sameProvRs, sameProvNoTagRs, sameProvEmptyRs,
                            reqProvRs, demoProvRs,
                            reqProvWithOhipRs, demoProvSkippedOhipRs,
                            diffEmpty1, diffEmpty2);

            var record = new FrmLabReqRecord();
            Properties sameProps = new Properties();
            sameProps.setProperty("demoProvider", "101");
            record.getFormCustRecord(sameProps, 101);
            assertThat(sameProps.getProperty("practitionerNo")).isEqualTo("0000-123456-00");
            verify(sameProvRs).close();

            Properties sameNoTagProps = new Properties();
            sameNoTagProps.setProperty("demoProvider", "101");
            record.getFormCustRecord(sameNoTagProps, 101);
            assertThat(sameNoTagProps.getProperty("practitionerNo")).isEqualTo("0000-123456-00");
            verify(sameProvNoTagRs).close();

            Properties sameEmptyProps = new Properties();
            sameEmptyProps.setProperty("demoProvider", "101");
            record.getFormCustRecord(sameEmptyProps, 101);
            verify(sameProvEmptyRs).close();

            Properties diffProps = new Properties();
            diffProps.setProperty("demoProvider", "202");
            record.getFormCustRecord(diffProps, 101);
            assertThat(diffProps.getProperty("reqProvName")).isEqualTo("FAKE, ReqDoc");
            assertThat(diffProps.getProperty("provName")).isEqualTo("FAKE, DemoDoc");
            assertThat(diffProps.getProperty("practitionerNo")).isEqualTo("0000-654321-00");
            verify(reqProvRs).close();
            verify(demoProvRs).close();

            Properties diffExistingOhip = new Properties();
            diffExistingOhip.setProperty("demoProvider", "202");
            record.getFormCustRecord(diffExistingOhip, 101);
            assertThat(diffExistingOhip.getProperty("practitionerNo")).isEqualTo("0000-111111-00");
            verify(reqProvWithOhipRs).close();
            verify(demoProvSkippedOhipRs).close();

            Properties diffEmpty = new Properties();
            diffEmpty.setProperty("demoProvider", "202");
            record.getFormCustRecord(diffEmpty, 101);
            verify(diffEmpty1).close();
            verify(diffEmpty2).close();

            Properties emptyProps = new Properties();
            record.getFormCustRecord(emptyProps, 101);
            assertThat(emptyProps).isEmpty();
        }
    }

    @Test
    void shouldCloseResultSetsOnAllPaths_inFrmRourkeRecord() throws Exception {
        ResultSet formRs = mock(ResultSet.class);
        when(formRs.next()).thenReturn(true);
        when(formRs.getString("demographic_no")).thenReturn("7");
        when(formRs.getString("pName")).thenReturn("FAKE, Baby");
        when(formRs.getString("year_of_birth")).thenReturn("2025");
        when(formRs.getString("month_of_birth")).thenReturn("01");
        when(formRs.getString("date_of_birth")).thenReturn("02");

        ResultSet emptyFormRs = mock(ResultSet.class);
        when(emptyFormRs.next()).thenReturn(false);

        ResultSet femaleRs = mock(ResultSet.class);
        when(femaleRs.next()).thenReturn(true);
        when(femaleRs.getString("sex")).thenReturn("F");

        ResultSet maleRs = mock(ResultSet.class);
        when(maleRs.next()).thenReturn(true);
        when(maleRs.getString("sex")).thenReturn("M");

        ResultSet emptySexRs = mock(ResultSet.class);
        when(emptySexRs.next()).thenReturn(false);

        ResultSet failRs = mock(ResultSet.class);
        when(failRs.next()).thenThrow(new SQLException("synthetic sex query error"));

        try (MockedStatic<LegacyJdbcQuery> jdbc = mockStatic(LegacyJdbcQuery.class)) {
            jdbc.when(() -> LegacyJdbcQuery.getPreparedResultSet(anyString(), any()))
                    .thenReturn(formRs, emptyFormRs, femaleRs, maleRs, emptySexRs, failRs);

            var record = new FrmRourkeRecord();
            Properties props = record.getFormRecord(mock(LoggedInInfo.class), 7, 0);
            assertThat(props.getProperty("demographic_no")).isEqualTo("7");
            verify(formRs).close();

            Properties emptyProps = record.getFormRecord(mock(LoggedInInfo.class), 7, 0);
            assertThat(emptyProps.getProperty("demographic_no")).isNull();
            verify(emptyFormRs).close();

            assertThat(record.isFemale(7)).isTrue();
            verify(femaleRs).close();

            assertThat(record.isFemale(7)).isFalse();
            verify(maleRs).close();

            assertThat(record.isFemale(7)).isFalse();
            verify(emptySexRs).close();

            assertThat(record.isFemale(7)).isFalse();
            verify(failRs).close();
        }
    }
}
