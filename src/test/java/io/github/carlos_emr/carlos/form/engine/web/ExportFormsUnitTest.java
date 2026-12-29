/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.DemographicSetsDao;
import io.github.carlos_emr.carlos.commn.model.DemographicSets;
import io.github.carlos_emr.carlos.demographic.cdsexport.web.ExportPatientSets;
import io.github.carlos_emr.carlos.documentManager.htmlpdf.service.HtmlPdfTestServices;
import io.github.carlos_emr.carlos.form.engine.catalog.FormCatalog;
import io.github.carlos_emr.carlos.form.engine.compiler.SamplePackage;
import io.github.carlos_emr.carlos.form.engine.history.ChartForms;
import io.github.carlos_emr.carlos.form.engine.history.FormHistory;
import io.github.carlos_emr.carlos.form.engine.history.HistoryEntry;
import io.github.carlos_emr.carlos.form.engine.lifecycle.CapturedReportService;
import io.github.carlos_emr.carlos.form.engine.lifecycle.ExportedForm;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormLifecycle;
import io.github.carlos_emr.carlos.form.engine.lifecycle.MessageComposer;
import io.github.carlos_emr.carlos.form.engine.report.PdfReportRenderer;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import io.github.carlos_emr.carlos.form.engine.store.Answers;
import io.github.carlos_emr.carlos.form.engine.store.RecordRef;
import io.github.carlos_emr.carlos.form.engine.store.StoredRecord;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipInputStream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletResponse;

@Tag("unit")
class ExportFormsUnitTest {
    @Test
    void resolvesAnExactPatientSetWithoutWideningOrMixingSelections() {
        var dao = mock(DemographicSetsDao.class);
        var sets = new ExportPatientSets(dao);
        var one = new DemographicSets();
        one.setName("Day");
        one.setDemographicNo(5);
        var other = new DemographicSets();
        other.setName("day");
        other.setDemographicNo(7);
        when(dao.findSetNames()).thenReturn(List.of("Day", "day"));
        when(dao.findBySetName("Day")).thenReturn(List.of(other, one, one));
        when(dao.findBySetName("day")).thenReturn(List.of(other, one));
        assertThat(sets.names()).containsExactly("Day", "day");
        assertThat(sets.patients("", "day")).containsExactly(7);
        assertThat(sets.patients("", "Day")).containsExactly(5);
        assertThat(sets.patients("7", "")).containsExactly(7);
        assertThatThrownBy(() -> sets.patients("7", "Day")).isInstanceOf(IllegalArgumentException.class);
        when(dao.findBySetName("day")).thenReturn(List.of(one));
        assertThatThrownBy(() -> sets.patients(null, "day")).isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @CsvSource({"pdf,.pdf,%PDF", "fhir,.fhir.json,QuestionnaireResponse", "xml-trip,.xml,<distance>7</distance>",
            "xml-required,.xml,<distance>7</distance>"})
    void exportsOneFictionalRecordAndAccountsForARefusal(String format, String suffix, String expected,
                                                        @TempDir Path folder) throws Exception {
        SamplePackage.of("first-form").attachment(SamplePackage.QUESTIONNAIRE, file ->
                ((com.fasterxml.jackson.databind.node.ObjectNode) file.get("companions")).putObject("exports")
                        .put("path", "assets/exports.json").put("sha256", "0".repeat(64)))
                .file("assets/exports.json", """
                        {"format":1,"exports":{"trip":{"title":"Trail","type":"xml","element":"trip",
                        "records":"latestOfEach","fields":[{"name":"distance","answer":"weight","number":"whole"}]},
                        "required":{"title":"Required trail","type":"xml","element":"trip","allFieldsRequired":true,
                        "records":"latestOfEach","fields":[{"name":"distance","answer":"weight","number":"whole"},
                        {"name":"date","answer":"visitDate","date":"iso"},{"name":"place","answer":"painWhere"}]}}}
                        """.getBytes(StandardCharsets.UTF_8)).write(folder);
        var plan = SamplePackage.compiler().compile(folder);
        var ref = new RecordRef(plan.numbering(), 1);
        var record = new StoredRecord(ref, 7, "5", null, null, plan.manifest(), "unknown",
                new Answers(Map.of("weight", Answer.of("6.5"), "remarks", Answer.of("FAKE note")), Map.of()),
                List.of(), "fake", true, true, true);
        var catalog = mock(FormCatalog.class);
        when(catalog.active()).thenReturn(Map.of(plan.id(), plan));
        var history = mock(FormHistory.class);
        var forms = mock(FormLifecycle.class);
        var user = WebFixture.USER;
        when(history.form(user, 9, plan.id())).thenThrow(new SecurityException("FAKE withheld"));
        when(history.form(user, 7, plan.id())).thenReturn(new ChartForms(List.of(), List.of(
                new HistoryEntry(ref, 7, plan.id(), "", null, null, "5", true, true, null, "")), List.of()));
        when(forms.export(user, plan.id(), 7, 1, ref.source())).thenReturn(new ExportedForm(plan, record, WebFixture.ZONE));
        var reports = new CapturedReportService(null, catalog, null,
                new PdfReportRenderer(HtmlPdfTestServices.newService()), new MessageComposer(), null, null);
        var action = new ExportForms2Action(null, null, null, catalog, history, forms, reports, null, mock(FormAudit.class));
        var response = new MockHttpServletResponse();
        action.write(user, plan, format, List.of(9, 7), response);
        verify(forms).export(user, plan.id(), 7, 1, ref.source());
        var files = new HashMap<String, String>();
        try (var in = new ZipInputStream(new ByteArrayInputStream(response.getContentAsByteArray()))) {
            for (var entry = in.getNextEntry(); entry != null; entry = in.getNextEntry())
                files.put(entry.getName(), new String(in.readAllBytes(), StandardCharsets.UTF_8));
        }
        assertThat(files.get("record-1" + suffix)).contains(expected);
        if (format.startsWith("xml-")) assertThat(files.get("record-1-omitted.txt")).isEqualTo("remarks");
        if (format.equals("xml-required")) {
            assertThat(files.get("result.txt")).isEqualTo("records=1\nincompleteCharts=2\n");
            assertThat(files.get("record-1.xml")).doesNotContain("FAKE");
            assertThat(files.get("record-1-missing.txt")).isEqualTo("date\nplace");
        } else {
            assertThat(files.get("result.txt")).isEqualTo("records=1\nincompleteCharts=1\n");
            assertThat(files).doesNotContainKey("record-1-missing.txt");
        }
    }
}
