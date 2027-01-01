/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.mds.data;

import io.github.carlos_emr.carlos.commn.dao.*;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

/** Exercises all three native MDS query layouts through both public result readers. */
@Tag("unit")
class MDSNativeQueryTypesUnitTest extends CarlosUnitTestBase {
    private ProviderLabRoutingDao dao;
    private static final LocalDateTime RECEIVED = LocalDateTime.of(2026, java.time.Month.MARCH, 4, 12, 34, 56);

    @BeforeEach
    void setUp() {
        registerMock(ConsultDocsDao.class, mock(ConsultDocsDao.class));
        registerMock(ConsultResponseDocDao.class, mock(ConsultResponseDocDao.class));
        registerMock(LabPatientPhysicianInfoDao.class, mock(LabPatientPhysicianInfoDao.class));
        registerMock(PatientLabRoutingDao.class, mock(PatientLabRoutingDao.class));
        registerMock(EFormDocsDao.class, mock(EFormDocsDao.class));
        dao = mock(ProviderLabRoutingDao.class);
        registerMock(ProviderLabRoutingDao.class, dao);
    }

    private MDSResultsData newMdsResultsData() {
        return new MDSResultsData(
                mock(ConsultDocsDao.class),
                mock(ConsultResponseDocDao.class),
                mock(LabPatientPhysicianInfoDao.class),
                mock(PatientLabRoutingDao.class),
                mock(EFormDocsDao.class),
                mock(io.github.carlos_emr.carlos.commn.dao.LabTestResultsDao.class),
                dao,
                mock(io.github.carlos_emr.carlos.commn.dao.MdsMSHDao.class));
    }

    private void rows(boolean patient, boolean selectedLab, boolean modern) {
        var row = new ArrayList<Object>(Arrays.asList(17, "accession-17", modern ? 'A' : "A",
                "Example^Patient", "1234567890", modern ? 'F' : "F", modern ? '1' : "1",
                modern ? RECEIVED : Timestamp.valueOf(RECEIVED), "S", "Doctor^Test",
                modern ? '0' : "0", "MICROBIOLOGY"));
        if (patient && !selectedLab) row.remove(2);
        var result = Collections.singletonList(row.toArray());
        if (selectedLab) when(dao.findMdsResultResultDataByDemographicNoAndLabNo(42, 17)).thenReturn(result);
        else if (patient) when(dao.findMdsResultResultDataByDemoId("42")).thenReturn(result);
        else when(dao.findMdsResultResultDataByManyThings("", "999998", "", "", "")).thenReturn(result);
    }

    @ParameterizedTest
    @CsvSource({"false,false", "false,true", "true,false", "true,true"})
    void shouldReadLegacyLists_whenNativeOrJdbcScalarsReturned(boolean patient, boolean modern) {
        rows(patient, false, modern);
        var data = newMdsResultsData();
        data.populateMDSResultsData("999998", patient ? "42" : null, "", "", "", "");
        assertThat(data.segmentID).containsExactly("17");
        assertThat(data.sex).containsExactly("F");
        assertThat(data.dateTime).containsExactly("2026-03-04");
        assertThat(data.reportStatus).containsExactly("0");
        assertThat(data.acknowledgedStatus).containsExactly(patient ? "U" : "A");
        assertThat(data.discipline).containsExactly("Microbiology");
    }

    @ParameterizedTest
    @CsvSource({"false,false,false", "false,false,true", "true,false,false", "true,false,true",
            "true,true,false", "true,true,true"})
    void shouldReadLabResults_whenNativeOrJdbcScalarsReturned(boolean patient, boolean selectedLab, boolean modern) {
        rows(patient, selectedLab, modern);
        var results = newMdsResultsData().populateMDSResultsData2("999998", patient ? "42" : null,
                "", "", "", "", selectedLab ? 17 : null);
        assertThat(results).hasSize(1);
        var result = results.getFirst();
        assertThat(result.segmentID).isEqualTo("17");
        assertThat(result.sex).isEqualTo("F");
        assertThat(result.dateTime).isEqualTo("2026-03-04 12:34:56");
        assertThat(result.getDateObj()).isEqualTo(Timestamp.valueOf(RECEIVED));
        assertThat(result.acknowledgedStatus).isEqualTo(patient ? "U" : "A");
        assertThat(result.reportStatus).isEqualTo("0");
        assertThat(result.abn).isTrue();
        assertThat(result.finalRes).isFalse();
        assertThat(result.priority).isEqualTo("Stat/Urgent");
        assertThat(result.discipline).isEqualTo("Microbiology");
    }

    /** A row of the by-patient query; a link without a stored message has nothing but its lab number. */
    private static Object[] patientRow(int lab, String messageId, Timestamp received, String timing) {
        return new Object[]{lab, messageId, messageId == null ? null : "FAKE^PATIENT", null, null, null, received,
                timing, null, messageId == null ? null : "1", null};
    }

    @Test
    void shouldListTheOlderReports_whenALinkHasNoStoredMessage() {
        Timestamp received = Timestamp.valueOf(RECEIVED);
        when(dao.findMdsResultResultDataByDemoId("42")).thenReturn(Arrays.asList(
                patientRow(105, "9-105-2", received, "R"), patientRow(103, null, null, null),
                patientRow(102, "9-102-1", received, "R")));

        var results = newMdsResultsData().populateMDSResultsData2("", "42", "", "", "", "U", null);

        assertThat(results).extracting("segmentID").containsExactly("105", "103", "102");
        assertThat(results).extracting("attachmentUnavailable").containsExactly(false, true, false);
        assertThat(results.get(1).getLabel()).isEqualTo("Lab report unavailable");
        assertThat(results.get(1).getDateObj()).isNull();
        assertThat(results.get(1).getAttachmentKey()).as("the row still names its report").isEqualTo("MDS:103");
        assertThat(results).extracting("finalResultsCount").containsExactly(102, 0, 101);
    }

    @ParameterizedTest
    @CsvSource(value = {"102,102", "null,null"}, nullValues = "null")
    void shouldListTheReport_whenItsAccessionNumberHasNoVersion(String messageId, String accession) {
        when(dao.findMdsResultResultDataByDemoId("42")).thenReturn(Collections.singletonList(new Object[]{
                102, messageId, "FAKE^PATIENT", null, null, null, Timestamp.valueOf(RECEIVED), "R", null, "1", null}));

        assertThat(newMdsResultsData().populateMDSResultsData2("", "42", "", "", "", "U", null))
                .singleElement().satisfies(report -> {
                    assertThat(report.isAttachmentUnavailable()).isFalse();
                    assertThat(report.accessionNumber).isEqualTo(accession);
                    assertThat(report.finalResultsCount).as("no final results counted").isEqualTo(100);
                    assertThat(report.dateTime).isEqualTo("2026-03-04 12:34:56");
                });
    }

    @Test
    void shouldListTheReportAsUnavailable_whenItsRowCannotBeRead() {
        Timestamp received = Timestamp.valueOf(RECEIVED);
        when(dao.findMdsResultResultDataByDemoId("42")).thenReturn(Arrays.asList(
                patientRow(105, "-", received, "R"), patientRow(102, "9-102-1", received, "R")));

        var results = newMdsResultsData().populateMDSResultsData2("", "42", "", "", "", "U", null);

        assertThat(results).extracting("segmentID").containsExactly("105", "102");
        assertThat(results).extracting("attachmentUnavailable").containsExactly(true, false);
    }
}
