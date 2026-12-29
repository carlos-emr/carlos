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
package io.github.carlos_emr.carlos.demographic.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import cds.OmdCdsDocument;
import jakarta.servlet.http.HttpServletResponse;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataAccessResourceFailureException;

import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.Forms;
import io.github.carlos_emr.carlos.commn.model.OscarLog;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.prevention.PreventionData;
import io.github.carlos_emr.carlos.utility.LegacyXmlBeans;
import io.github.carlos_emr.carlos.prevention.dto.PreventionDatePrecisionException;
import io.github.carlos_emr.carlos.prevention.dto.PreventionSourceUnavailableException;

/**
 * The legacy export reads every chart's preventions. When that read fails, the export is refused
 * as a whole with a reason the page can show: it never produces an archive whose charts are
 * missing their immunizations, and it recognises the failure by its type, not by message text.
 */
@Tag("unit")
@Tag("demographic")
@DisplayName("DemographicExportController when preventions cannot be read")
class DemographicExportControllerPreventionSourceUnitTest extends DemographicExportExecuteUnitTestBase {

    @Test
    void shouldWithholdOnlyIneligibleVaccinations_andIdentifyThemInTheArchive() throws Exception {
        chart(101, "FAKE-Ann");
        when(request.getParameter("exImmunizations")).thenReturn("on");
        // The catalogue is clinic-configurable and globally cached. Keep this synthetic type local
        // to the test while exercising the real CMS4 writer, archive and event log.
        try (var catalogue = mockStatic(Util.class, call -> switch (call.getMethod().getName()) {
                    case "isNonImmunizationPrevention" -> false;
                    case "getImmunizationType" -> "Td";
                    default -> call.callRealMethod();
                });
                var data = mockStatic(PreventionData.class)) {
            data.when(() -> PreventionData.getPreventionData(any(), eq(101))).thenReturn(new ArrayList<>(
                    List.of(vaccination("21", "0"), vaccination("22", "2"), vaccination("23", "1"))));
            for (String id : List.of("21", "22", "23")) {
                data.when(() -> PreventionData.getPreventionById(id)).thenReturn(Map.of("name", "Vaccine " + id));
            }
            assertThat(action.execute(request, response, Forms.of(DemographicExportForm.class, form), PageRequests.messages())).isEqualTo(PageSupport.NONE);
        }
        var archive = streamedArchive();
        String xml = new String(archive.get(patientXml(101, "FAKE-Ann")), StandardCharsets.UTF_8);
        var entries = LegacyXmlBeans.parse(OmdCdsDocument.class, OmdCdsDocument.type, xml)
                .getOmdCds().getPatientRecord().getImmunizationsArray();
        assertThat(entries).hasSize(2);
        assertThat(entries[0].getImmunizationName()).isEqualTo("Vaccine 21");
        assertThat(entries[0].getRefusedFlag().getBoolean()).isFalse();
        assertThat(entries[1].getImmunizationName()).isEqualTo("Vaccine 23");
        assertThat(entries[1].getRefusedFlag().getBoolean()).isTrue();
        assertThat(archive.entrySet()).filteredOn(e -> e.getKey().endsWith("ExportEvent.log")).singleElement()
                .satisfies(e -> assertThat(new String(e.getValue(), StandardCharsets.UTF_8))
                        .contains("Ineligible immunization withheld for Patient 101 (prevention 22)"));
        verify(response).setHeader("X-Export-Status", "incomplete");
        verify(response).setHeader("X-Export-Incomplete-Count", "1");
        verify(response).setHeader("X-Export-Incomplete-Charts", "101");
        assertThat(new String(archive.get("ReadMe.txt"), StandardCharsets.UTF_8))
                .containsPattern("Charts exported incompletely\\s*: 101");
        var audit = ArgumentCaptor.forClass(OscarLog.class);
        logActionMock.verify(() -> LogAction.addLogSynchronous(audit.capture()));
        assertThat(audit.getValue().getData()).contains("outcome=incomplete");
    }

    /** CDS requires ImmunizationName; the stored code is all the chart knows of an unnamed vaccine. */
    @Test
    @DisplayName("should name a vaccine by its product, else by its Health Canada type, else by its stored code")
    void shouldNameEveryVaccination_fromProductOrTypeOrStoredCode() throws Exception {
        chart(101, "FAKE-Ann");
        when(request.getParameter("exImmunizations")).thenReturn("on");
        var stored = List.of("Td", "HPV Vaccine", "OtherA", "FAKE-CLINIC-VAX");
        try (var catalogue = mockStatic(Util.class, call -> switch (call.getMethod().getName()) {
                    case "isNonImmunizationPrevention" -> false;
                    // As in the shipped catalogue: OtherA has an empty type, an unknown code has none.
                    case "getImmunizationType" -> switch (call.<String>getArgument(0)) {
                        case "Td", "HPV" -> call.getArgument(0);
                        case "OtherA" -> "";
                        default -> null;
                    };
                    default -> call.callRealMethod();
                });
                var data = mockStatic(PreventionData.class)) {
            var rows = new ArrayList<Map<String, Object>>();
            for (String type : stored) {
                String id = String.valueOf(11 + rows.size());
                rows.add(Map.of("id", id, "type", type, "prevention_date", "2026-10-" + id, "refused", "0"));
                data.when(() -> PreventionData.getPreventionById(id)).thenReturn(
                        "Td".equals(type) ? Map.of("name", "FAKE product") : Map.of("din", "00" + id));
            }
            data.when(() -> PreventionData.getPreventionData(any(), eq(101))).thenReturn(rows);
            assertThat(action.execute(request, response, Forms.of(DemographicExportForm.class, form), PageRequests.messages())).isEqualTo(PageSupport.NONE);
        }
        String xml = new String(streamedArchive().get(patientXml(101, "FAKE-Ann")), StandardCharsets.UTF_8);
        var entries = LegacyXmlBeans.parse(OmdCdsDocument.class, OmdCdsDocument.type, xml)
                .getOmdCds().getPatientRecord().getImmunizationsArray();
        assertThat(entries).extracting(entry -> entry.getImmunizationName())
                .containsExactly("FAKE product", "HPV", "OtherA", "FAKE-CLINIC-VAX");
        assertThat(entries).extracting(entry -> String.valueOf(entry.getImmunizationType()))
                .containsExactly("Td", "HPV", "null", "null");
        assertThat(entries).extracting(entry -> entry.getResidualInfo().getDataElementArray(0).getContent())
                .satisfiesExactly(
                        summary -> assertThat(summary).startsWith("[Immunization Name]:FAKE product,["),
                        summary -> assertThat(summary).contains("[DIN]:0012", ",[Immunization Name]:HPV,["),
                        summary -> assertThat(summary).contains("[DIN]:0013", ",[Immunization Name]:OtherA,["),
                        summary -> assertThat(summary).contains("[DIN]:0014", ",[Immunization Name]:FAKE-CLINIC-VAX,["));
    }

    private static Map<String, Object> vaccination(String id, String status) {
        return Map.of("id", id, "type", "Td", "prevention_date", "2026-10-" + id, "refused", status);
    }

    @Test
    @DisplayName("should refuse the export with the prevention reason code and leave nothing behind")
    void shouldRefuseTheExportWithItsReasonCode_whenAChartsPreventionsCannotBeRead() throws Exception {
        chart(101, "FAKE-Ann");
        chart(102, "FAKE-Bea");
        when(preventionDao.findNotDeletedByDemographicId(102))
                .thenThrow(new DataAccessResourceFailureException("synthetic source failure"));

        String result = action.execute(request, response, Forms.of(DemographicExportForm.class, form), PageRequests.messages());

        assertThat(result).isEqualTo(PageSupport.NONE);
        verify(response).setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
        verify(response).setHeader("X-Export-Status", "error");
        verify(response).setHeader("X-Export-Error",
                DemographicExportController.PREVENTION_SOURCE_UNAVAILABLE_CODE);
        // No archive: chart 101 was already written when chart 102 failed, and is not published
        // alone as if it were the whole patient set.
        verify(response, never()).getOutputStream();
        assertThat(nothingStreamed()).isTrue();
        assertThat(exportDirectoriesLeft()).isEmpty();

        ArgumentCaptor<OscarLog> audit = ArgumentCaptor.forClass(OscarLog.class);
        logActionMock.verify(() -> LogAction.addLogSynchronous(audit.capture()));
        assertThat(audit.getValue().getData())
                .contains("Exported 2 records", "outcome=prevention_source_unavailable")
                .doesNotContain("101", "102");
    }

    @Test
    @DisplayName("should not take another illegal state for a prevention read failure")
    void shouldPropagateAnotherIllegalState_whenOnlyItsMessageNamesAnUnavailableSource() throws Exception {
        chart(101, "FAKE-Ann");
        IllegalStateException other = new IllegalStateException(PreventionSourceUnavailableException.MESSAGE);
        // Raised after the prevention read, by the loop's own lookup of the chart's HRM reports.
        when(hrmDocumentToDemographicDao.findByDemographicNo("101")).thenThrow(other);

        assertThatThrownBy(() -> action.execute(request, response, Forms.of(DemographicExportForm.class, form), PageRequests.messages())).isSameAs(other);

        verify(response, never()).setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
        assertThat(nothingStreamed()).isTrue();
        assertThat(exportDirectoriesLeft()).isEmpty();
        ArgumentCaptor<OscarLog> audit = ArgumentCaptor.forClass(OscarLog.class);
        logActionMock.verify(() -> LogAction.addLogSynchronous(audit.capture()));
        assertThat(audit.getValue().getData()).contains("outcome=error", "error=IllegalStateException");
    }

    @Test
    @DisplayName("should pass a prevention date that needs review through unchanged")
    void shouldPropagateTheDateReviewRefusal_whenAPreventionReadReportsIt() throws Exception {
        chart(101, "FAKE-Ann");
        PreventionDatePrecisionException review = new PreventionDatePrecisionException();
        when(preventionDao.findNotDeletedByDemographicId(101)).thenThrow(review);

        assertThatThrownBy(() -> action.execute(request, response, Forms.of(DemographicExportForm.class, form), PageRequests.messages())).isSameAs(review);

        verify(response, never()).setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
        assertThat(nothingStreamed()).isTrue();
        assertThat(exportDirectoriesLeft()).isEmpty();
    }
}
