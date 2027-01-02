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
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicSetsDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicSets;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportAccessService;
import io.github.carlos_emr.carlos.demographic.cdsexport.web.CdsExportWebService;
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
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal;
import io.github.carlos_emr.carlos.form.engine.lifecycle.MessageComposer;
import io.github.carlos_emr.carlos.form.engine.lifecycle.QuestionnaireResponseComposer;
import io.github.carlos_emr.carlos.form.engine.plan.ExportFormat;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.report.PdfReportRenderer;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import io.github.carlos_emr.carlos.form.engine.store.Answers;
import io.github.carlos_emr.carlos.form.engine.store.RecordRef;
import io.github.carlos_emr.carlos.form.engine.store.StoredRecord;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipInputStream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

@Tag("unit")
class ExportFormsUnitTest {
    private static final String ADDRESS = "/form/exportForms";

    @Test
    void shouldDispatchSelectionAndDownloadSeparately_andReauthorizeTheSameSession() throws Exception {
        var plan = WebFixture.plan();
        var run = new History(plan);
        var web = mock(CdsExportWebService.class);
        var sets = mock(ExportPatientSets.class);
        var security = mock(SecurityInfoManager.class);
        var controller = new ExportFormsController(web, security, sets, run.exports);
        when(sets.names()).thenReturn(List.of("FAKE group"));
        when(sets.patients(null, "FAKE group")).thenReturn(List.of(7));
        when(run.history.form(WebFixture.USER, 7, plan.id())).thenReturn(new ChartForms(List.of(), List.of(), List.of()));
        try (var pages = PageServletFixture.with(security, ExportFormsController.class, () -> controller)) {
            var get = pages.signedIn("GET", ADDRESS);
            when(web.authorize(get, security)).thenReturn(WebFixture.USER);
            var page = pages.send(get);
            assertThat(page.getStatus()).isEqualTo(200);
            assertThat(page.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/form/engine/export-forms.jsp");
            assertThat(page.getHeader("Cache-Control")).isEqualTo("no-store");
            assertThat(get.getAttribute("patientSets")).isEqualTo(List.of("FAKE group"));
            assertThat(get.getAttribute("plans")).isEqualTo(List.of(Map.of("id", plan.id(), "title", plan.title(),
                    "edition", java.util.Objects.toString(plan.edition(), ""), "formats", List.of())));
            verifyNoInteractions(run.history, run.forms, run.patients, run.audit);

            var post = pages.request("POST", ADDRESS);
            post.setSession(get.getSession());
            post.addParameter("apiVersion", "2");
            post.addParameter("acknowledged", "yes");
            post.addParameter("patientSet", "FAKE group");
            post.addParameter("choice", plan.id() + "/fhir");
            when(web.authorize(post, security)).thenReturn(WebFixture.USER);
            var zip = pages.send(post);
            assertThat(zip.getStatus()).isEqualTo(200);
            assertThat(zip.getForwardedUrl()).isNull();
            assertThat(zip.getHeader("Content-Disposition")).isEqualTo("attachment; filename=exports.zip");
            assertThat(unpack(zip)).containsOnlyKeys("result.txt").containsEntry("result.txt", "records=0\nincompleteCharts=0\n");

            var order = inOrder(web, sets, run.catalog, run.history);
            order.verify(web).authorize(get, security);
            order.verify(web).parameters(get, Set.of(), true);
            order.verify(run.catalog).active();
            order.verify(sets).names();
            order.verify(web).authorize(post, security);
            order.verify(web).parameters(post, Set.of("choice", "patient", "patientSet", "acknowledged",
                    "includeIncompleteXml", "includeSourceFhir"), false);
            order.verify(run.catalog).active();
            order.verify(sets).patients(null, "FAKE group");
            order.verify(run.history).form(WebFixture.USER, 7, plan.id());
        }
    }

    @Test
    void shouldRefuseUnsignedOrWrongMethodRequests_beforeReadingTheCatalog() throws Exception {
        var web = mock(CdsExportWebService.class);
        var sets = mock(ExportPatientSets.class);
        var security = mock(SecurityInfoManager.class);
        var exports = mock(FormExportService.class);
        try (var pages = PageServletFixture.with(security, ExportFormsController.class,
                () -> new ExportFormsController(web, security, sets, exports))) {
            for (String method : List.of("GET", "POST")) {
                assertThat(pages.send(pages.request(method, ADDRESS)).getStatus()).isEqualTo(403);
            }
            for (String method : List.of("HEAD", "PUT", "DELETE")) {
                var refusal = pages.send(pages.signedIn(method, ADDRESS));
                assertThat(refusal.getStatus()).isEqualTo(405);
                assertThat(refusal.getHeader("Allow")).isEqualTo("GET, POST");
                assertThat(refusal.getForwardedUrl()).isNull();
            }
            var options = pages.send(pages.signedIn("OPTIONS", ADDRESS));
            assertThat(options.getStatus()).isEqualTo(200);
            assertThat(options.getHeader("Allow")).isEqualTo("GET, POST, OPTIONS");
            assertThat(options.getForwardedUrl()).isNull();
            var head = pages.send(pages.request("HEAD", ADDRESS));
            assertThat(head.getStatus()).isEqualTo(405);
            assertThat(head.getHeader("Allow")).isEqualTo("GET, POST");
            var query = pages.signedIn("GET", ADDRESS);
            query.addParameter("patient", "7");
            var refusal = pages.send(query);
            assertThat(refusal.getStatus()).isEqualTo(405);
            assertThat(refusal.getHeader("Allow")).isEqualTo("GET, POST");
        }
        verifyNoInteractions(web, sets, exports);
    }

    @ParameterizedTest
    @CsvSource({"GET,403", "POST,403", "GET,503", "POST,503"})
    void shouldWithholdBothSelectionAndArchive_whenTheLiveOperatorCheckFails(String method, int expected) throws Exception {
        var access = mock(CdsExportAccessService.class);
        var web = new CdsExportWebService(access);
        var sets = mock(ExportPatientSets.class);
        var security = mock(SecurityInfoManager.class);
        var exports = mock(FormExportService.class);
        try (var pages = PageServletFixture.with(security, ExportFormsController.class,
                () -> new ExportFormsController(web, security, sets, exports))) {
            var request = pages.signedIn(method, ADDRESS);
            if (method.equals("POST")) {
                request.addParameter("apiVersion", "2");
                request.addParameter("patient", "7");
                request.addParameter("choice", "fake-visit/fhir");
                request.addParameter("acknowledged", "yes");
            }
            var user = LoggedInInfo.getLoggedInInfoFromSession(request);
            var account = new Security();
            account.setSecurityNo(7);
            user.setLoggedInSecurity(account);
            when(security.hasPrivilege(user, "_demographic", "r", (String) null)).thenReturn(true);
            when(security.hasPrivilege(user, "_cds_export", "w", (String) null)).thenReturn(true);
            when(access.operatorSession(user)).thenThrow(expected == 403
                    ? new SecurityException("FAKE revoked") : new IllegalStateException("FAKE unavailable"));

            var response = pages.send(request);

            assertThat(response.getStatus()).isEqualTo(expected);
            assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
            assertThat(response.getHeader("Content-Disposition")).isNull();
            assertThat(response.getForwardedUrl()).isNull();
            assertThat(response.getContentAsString()).doesNotContain("FAKE");
            assertThat(request.getAttribute("plans")).isNull();
            assertThat(request.getAttribute("patientSets")).isNull();
            verify(access).operatorSession(user);
            verifyNoInteractions(sets, exports);
        }
    }

    @ParameterizedTest
    @CsvSource({"no,fake-visit/fhir", "yes,fake-visit", "yes,fake-visit/fhir/extra", "yes,absent/pdf",
            "yes,fake-visit/xml-absent", "yes,fake-visit/other"})
    void shouldRefuseUnapprovedDisclosures_beforeResolvingPatients(String acknowledged, String choice) throws Exception {
        var run = new History(WebFixture.plan());
        var web = mock(CdsExportWebService.class);
        var sets = mock(ExportPatientSets.class);
        var request = new MockHttpServletRequest("POST", ADDRESS);
        request.addParameter("apiVersion", "2");
        request.addParameter("patient", "7");
        request.addParameter("acknowledged", acknowledged);
        request.addParameter("choice", choice);
        when(web.authorize(request, null)).thenReturn(WebFixture.USER);
        var response = new MockHttpServletResponse();

        new ExportFormsController(web, null, sets, run.exports).download(request, response);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getHeader("Content-Disposition")).isNull();
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        verifyNoInteractions(sets, run.history, run.forms, run.patients, run.audit);
    }

    @Test
    void shouldRequireFormReadAccessAndPrintAnswers_whenThePlanHasNoRegistrationOrPaper() {
        var sample = WebFixture.plan();
        var plan = new FormPlan(sample.id(), sample.edition(), sample.release(), sample.specification(),
                sample.title(), sample.language(), sample.region(), sample.manifest(), sample.questions(),
                sample.groups(), sample.pages(), null, Map.of(), null, sample.behaviour(), sample.storage(),
                null, sample.locales(), Map.of(), sample.operations(), Map.of());

        assertThat(plan.right()).isEqualTo("_form");
        assertThat(plan.chartExport().orElseThrow().report()).isNull();
        assertThat(plan.printsPatientLine()).isTrue();
        assertThat(FormPlan.readerFor(plan, null)).isSameAs(plan);
        assertThat(FormPlan.readerFor(plan, "unrelated-source")).isSameAs(plan);
    }

    @Test
    void shouldResolveExactPatientSets_withoutMixingSelections() {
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
    @CsvSource({"pdf,.pdf,%PDF", "fhir,.fhir.json,QuestionnaireResponse", "fhir-xml,.fhir.xml,<QuestionnaireResponse",
            "xml-trip,.xml,<distance>7</distance>",
            "xml-required,.xml,<distance>7</distance>"})
    void shouldExportOneRecord_withAnotherChartRefused(String format, String suffix, String expected,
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
        var exports = new FormExportService(catalog, history, forms, reports, null, mock(FormAudit.class));
        var response = new MockHttpServletResponse();
        var selection = exports.select(plan.id() + "/" + format, true, !format.startsWith("xml-"));
        exports.write(user, selection, List.of(9, 7), response.getLocale(), response.getOutputStream());
        verify(forms).export(user, plan.id(), 7, 1, ref.source());
        var files = unpack(response);
        String prefix = format.equals("xml-required") ? "incomplete/" : "";
        assertThat(files.get(prefix + "record-1" + suffix)).contains(expected);
        if (format.startsWith("xml-")) assertThat(files.get("record-1-omitted.txt")).isEqualTo("remarks");
        if (format.equals("xml-required")) {
            assertThat(files.get("result.txt")).isEqualTo("records=1\nincompleteCharts=2\nincompleteXmlIncluded=1\nincompleteXmlWithheld=0\n");
            assertThat(files).doesNotContainKeys("record-1.xml", "record-2-review.txt");
            assertThat(files.get("incomplete/record-1.xml")).doesNotContain("FAKE");
            assertThat(files.get("record-1-review.txt")).contains("NOT_RECORDED (2)", "date <- visitDate", "place <- painWhere")
                    .doesNotContain("FAKE", "6.5");
            assertThat(files.get("record-1-missing.txt")).isEqualTo("date\nplace");
        } else {
            assertThat(files.get("result.txt")).isEqualTo("records=1\nincompleteCharts=1\n");
            assertThat(files).doesNotContainKey("record-1-missing.txt");
        }
    }

    private static Map<String, String> unpack(MockHttpServletResponse response) throws Exception {
        var files = new HashMap<String, String>();
        try (var in = new ZipInputStream(new ByteArrayInputStream(response.getContentAsByteArray()))) {
            for (var entry = in.getNextEntry(); entry != null; entry = in.getNextEntry())
                files.put(entry.getName(), new String(in.readAllBytes(), StandardCharsets.UTF_8));
        }
        return files;
    }

    private static FormPlan trail(Path folder, boolean required, String element) throws Exception {
        SamplePackage.of("first-form").attachment(SamplePackage.QUESTIONNAIRE, file ->
                ((com.fasterxml.jackson.databind.node.ObjectNode) file.get("companions")).putObject("exports")
                        .put("path", "assets/exports.json").put("sha256", "0".repeat(64)))
                .file("assets/exports.json", """
                        {"format":1,"exports":{"trip":{"title":"Trail","type":"xml","element":"trip",
                        "records":"all","allFieldsRequired":%s,"fields":[{"name":"%s","answer":"remarks"},
                        {"name":"who","patient":"name"},{"name":"month","patient":"birthMonth"},
                        {"name":"day","patient":"birthDate"}]}}}
                        """.formatted(required, element).getBytes(StandardCharsets.UTF_8)).write(folder);
        return SamplePackage.compiler().compile(folder);
    }

    private static final class History {
        final FormCatalog catalog = mock(FormCatalog.class);
        final FormHistory history = mock(FormHistory.class);
        final FormLifecycle forms = mock(FormLifecycle.class);
        final FormAudit audit = mock(FormAudit.class);
        final Demographic person = new Demographic();
        final DemographicDao patients = mock(DemographicDao.class);
        final FormPlan active;
        final FormExportService exports;
        final List<HistoryEntry> entries = new java.util.ArrayList<>();

        History(FormPlan active) {
            this.active = active;
            when(patients.getDemographicById(7)).thenReturn(person);
            when(catalog.active()).thenReturn(Map.of(active.id(), active));
            exports = new FormExportService(catalog, history, forms, null, patients, audit);
        }

        void add(FormPlan saved, String value) throws Exception {
            var ref = new RecordRef(active.numbering(), entries.size() + 1);
            entries.add(new HistoryEntry(ref, 7, active.id(), "", null, null, "5", false, true, null, ""));
            var record = new StoredRecord(ref, 7, "5", null, null, saved.manifest(), "unknown",
                    new Answers(Map.of("remarks", Answer.of(value)), Map.of()), List.of(), "fake", true, false, true);
            when(forms.export(WebFixture.USER, active.id(), 7, ref.id(), ref.source()))
                    .thenReturn(new ExportedForm(saved, record, WebFixture.ZONE));
        }

        Map<String, String> download() throws Exception {
            return download(true);
        }

        Map<String, String> download(boolean includeIncompleteXml) throws Exception {
            return download(includeIncompleteXml, false);
        }

        Map<String, String> download(boolean includeIncompleteXml, boolean includeSourceFhir) throws Exception {
            when(history.form(WebFixture.USER, 7, active.id()))
                    .thenReturn(new ChartForms(List.of(), entries, List.of()));
            var response = new MockHttpServletResponse();
            var selection = exports.select(active.id() + "/xml-trip", includeIncompleteXml, includeSourceFhir);
            exports.write(WebFixture.USER, selection, List.of(7), response.getLocale(), response.getOutputStream());
            return unpack(response);
        }
    }

    @Test
    void shouldDownloadEveryAuthorizedRevisionAsFhirXml_withoutPackageXmlOrItsOptions(@TempDir Path folder) throws Exception {
        SamplePackage.of("first-form").write(folder);
        var plan = SamplePackage.compiler().compile(folder);
        assertThat(plan.exports()).isEmpty();
        var run = new History(plan);
        for (int id : List.of(1, 2, 3)) {
            var ref = new RecordRef(plan.numbering(), id);
            run.entries.add(new HistoryEntry(ref, 7, plan.id(), "", null, null, "5", id == 3, true, null, ""));
            var reader = when(run.forms.export(WebFixture.USER, plan.id(), 7, id, ref.source()));
            if (id == 2) {
                reader.thenThrow(new FormRefusal(FormRefusal.Code.REPORT, "withheld"));
            } else {
                var record = new StoredRecord(ref, 7, "5", null, null, plan.manifest(), "unknown",
                        new Answers(Map.of("remarks", Answer.of("synthetic " + id)), Map.of()),
                        List.of(), "fake", id == 3, false, true);
                reader.thenReturn(new ExportedForm(plan, record, WebFixture.ZONE));
            }
        }
        when(run.history.form(WebFixture.USER, 7, plan.id())).thenReturn(new ChartForms(List.of(), run.entries, List.of()));
        var web = mock(CdsExportWebService.class);
        var sets = mock(ExportPatientSets.class);
        var request = new MockHttpServletRequest("POST", "/form/exportForms");
        var response = new MockHttpServletResponse();
        request.addParameter("apiVersion", "2");
        request.addParameter("choice", plan.id() + "/fhir-xml");
        request.addParameter("acknowledged", "yes");
        request.addParameter("patient", "7");
        request.addParameter("includeIncompleteXml", "yes");
        request.addParameter("includeSourceFhir", "yes");
        when(web.authorize(request, null)).thenReturn(WebFixture.USER);
        when(sets.patients("7", null)).thenReturn(List.of(7));
        var controller = new ExportFormsController(web, null, sets, run.exports);
        controller.download(request, response);
        assertThat(response.getForwardedUrl()).isNull();
        assertThat(response.getRedirectedUrl()).isNull();
        assertThat(response.getContentType()).isEqualTo("application/zip");
        assertThat(response.getHeader("Content-Disposition")).isEqualTo("attachment; filename=exports.zip");
        assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        var files = unpack(response);
        assertThat(files).containsOnlyKeys("record-1.fhir.xml", "record-2.fhir.xml", "result.txt");
        assertThat(files.get("result.txt")).isEqualTo("records=2\nincompleteCharts=1\n");
        assertThat(files.get("record-1.fhir.xml")).contains("synthetic 1");
        assertThat(files.get("record-2.fhir.xml")).contains("synthetic 3");
        for (int id : List.of(1, 2, 3)) {
            verify(run.forms).export(WebFixture.USER, plan.id(), 7, id, plan.numbering());
            if (id != 2) verify(run.audit).write(WebFixture.USER, FormAudit.Event.EXPORTED,
                    new FormAddress(plan.id(), plan.numbering(), 7, Integer.toString(id)), "fhir-xml");
        }
        org.mockito.Mockito.verifyNoInteractions(run.patients);
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
    void shouldKeepTheStricterMissingList_whenOnlyReconciliationChanged(boolean required, @TempDir Path folder) throws Exception {
        var active = trail(folder.resolve("active"), required, "note");
        var saved = trail(folder.resolve("saved"), !required, "note");
        assertThat(saved.manifest()).isNotEqualTo(active.manifest());
        var run = new History(active);
        run.person.setFirstName("  ");
        run.person.setMonthOfBirth(" ");
        run.person.setYearOfBirth("2024");
        run.add(saved, "Synthetic trail");
        var files = run.download();
        assertThat(files.get("incomplete/record-1.xml")).contains("<note>Synthetic trail</note>").doesNotContain("<who>", "<month>", "<day>");
        assertThat(files.get("record-1-missing.txt")).isEqualTo("who\nmonth\nday");
        assertThat(files.get("record-1-review.txt")).contains("PATIENT_FACT_UNAVAILABLE (3)", "who <- name",
                "month <- birthMonth", "day <- birthDate").doesNotContain("Synthetic trail");
        assertThat(files.get("result.txt")).isEqualTo("records=1\nincompleteCharts=1\nincompleteXmlIncluded=1\nincompleteXmlWithheld=0\n");
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
    void shouldExplainEveryGap_andKeepLaterCompleteXml(boolean include, @TempDir Path folder) throws Exception {
        var active = trail(folder, true, "note");
        var run = new History(active);
        run.person.setFirstName("Synthetic");
        run.person.setYearOfBirth("2021");
        run.person.setMonthOfBirth("1");
        run.person.setDateOfBirth("2");
        run.add(active, "");
        run.add(active, "");
        run.add(active, "saved text");
        var files = run.download(include);
        assertThat(files.get("record-3.xml")).contains("<note>saved text</note>");
        assertThat(files).doesNotContainKeys("record-1.xml", "record-2.xml", "record-3-review.txt");
        for (int id : List.of(1, 2)) {
            String path = "record-" + id;
            var address = new FormAddress(active.id(), active.numbering(), 7, Integer.toString(id));
            assertThat(files.get(path + "-missing.txt")).isEqualTo("note");
            assertThat(files.get(path + "-review.txt"))
                    .contains(include ? "included for review" : "withheld", "NOT_RECORDED (1)", "note <- remarks")
                    .doesNotContain("saved text", "Synthetic", "2021");
            if (include) {
                assertThat(files.get("incomplete/" + path + ".xml")).contains("<who>Synthetic</who>").doesNotContain("<note>");
                verify(run.audit).write(WebFixture.USER, FormAudit.Event.EXPORTED, address, "xml-trip:incomplete");
            } else {
                assertThat(files).doesNotContainKey("incomplete/" + path + ".xml");
                verify(run.audit).write(WebFixture.USER, FormAudit.Event.REFUSED, address, "xml-trip:withheld");
            }
        }
        assertThat(files.get("result.txt")).isEqualTo(include
                ? "records=3\nincompleteCharts=1\nincompleteXmlIncluded=2\nincompleteXmlWithheld=0\n"
                : "records=1\nincompleteCharts=1\nincompleteXmlIncluded=0\nincompleteXmlWithheld=2\n");
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
    void shouldRequireExplicitOptIn_andExplainMissingSourcesInFrenchOnPost(boolean include, @TempDir Path folder)
            throws Exception {
        var plan = trail(folder, true, "note");
        var run = new History(plan);
        run.add(plan, "Synthetic value");
        when(run.history.form(WebFixture.USER, 7, plan.id()))
                .thenReturn(new ChartForms(List.of(), run.entries, List.of()));
        var web = mock(CdsExportWebService.class);
        var sets = mock(ExportPatientSets.class);
        var request = new MockHttpServletRequest("POST", "/form/exportForms");
        var response = new MockHttpServletResponse();
        request.setPreferredLocales(List.of(java.util.Locale.CANADA_FRENCH));
        request.addParameter("apiVersion", "2");
        request.addParameter("choice", plan.id() + "/xml-trip");
        request.addParameter("acknowledged", "yes");
        request.addParameter("patient", "7");
        if (include) request.addParameter("includeIncompleteXml", "yes");
        else request.addParameter("includeSourceFhir", "yes");
        when(web.authorize(request, null)).thenReturn(WebFixture.USER);
        when(sets.patients("7", null)).thenReturn(List.of(7));
        var controller = new ExportFormsController(web, null, sets, run.exports);
        controller.download(request, response);
        assertThat(response.getForwardedUrl()).isNull();
        assertThat(response.getRedirectedUrl()).isNull();
        assertThat(response.getContentType()).isEqualTo("application/zip");
        assertThat(response.getHeader("Content-Disposition")).isEqualTo("attachment; filename=exports.zip");
        assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        var files = unpack(response);
        assertThat(files).doesNotContainKey("record-1.xml");
        assertThat(files.containsKey("incomplete/record-1.xml")).isEqualTo(include);
        assertThat(files.containsKey("source/record-1.fhir.json")).isEqualTo(!include);
        assertThat(files.get("record-1-review.txt"))
                .contains(include ? "XML incomplet inclus" : "XML incomplet exclu", "PATIENT_FACT_UNAVAILABLE (3)",
                        "données démographiques").doesNotContain("Synthetic value");
        verify(run.forms).export(WebFixture.USER, plan.id(), 7, 1, plan.numbering());
    }

    @ParameterizedTest
    @CsvSource({"false,false", "true,false", "false,true", "true,true"})
    void shouldPreserveUnusableLists_onlyInAnExplicitlyRequestedSource(boolean xml, boolean source,
                                                                       @TempDir Path folder) throws Exception {
        SamplePackage.of("first-form").attachment(SamplePackage.QUESTIONNAIRE, file ->
                ((com.fasterxml.jackson.databind.node.ObjectNode) file.get("companions")).putObject("exports")
                        .put("path", "assets/exports.json").put("sha256", "0".repeat(64)))
                .file("assets/exports.json", """
                        {"format":1,"exports":{"trip":{"title":"Trip","type":"xml","element":"trip",
                        "records":"all","allFieldsRequired":true,"fields":[{"name":"start","answer":"remarks",
                        "integerList":{"following":["end"],"minimum":1,"maximum":20}}]}}}
                        """.getBytes(StandardCharsets.UTF_8)).write(folder);
        var plan = SamplePackage.compiler().compile(folder);
        var run = new History(plan);
        run.add(plan, "2 to 9");
        run.add(plan, "4, 7");
        var files = run.download(xml, source);
        assertThat(files).doesNotContainKey("record-1.xml");
        assertThat(files.containsKey("incomplete/record-1.xml")).isEqualTo(xml);
        if (xml) assertThat(files.get("incomplete/record-1.xml")).doesNotContain("2 to 9", "<start>", "<end>");
        assertThat(files.get("record-2.xml")).contains("<start>4</start><end>7</end>");
        assertThat(files.get("record-1-missing.txt")).isEqualTo("start\nend");
        assertThat(files.get("record-1-omitted.txt")).isEqualTo("remarks");
        assertThat(files.get("record-1-review.txt")).contains("LIST_NOT_USABLE (2)", "start <- remarks", "end <- remarks");
        for (var file : files.entrySet())
            if (!file.getKey().startsWith("source/")) assertThat(file.getValue()).doesNotContain("2 to 9", "4, 7");
        for (int id : List.of(1, 2)) {
            verify(run.forms).export(WebFixture.USER, plan.id(), 7, id, plan.numbering());
            String path = "source/record-" + id + ".fhir.json";
            assertThat(files.containsKey(path)).isEqualTo(source);
            if (source) {
                var qr = new com.fasterxml.jackson.databind.ObjectMapper().readTree(files.get(path));
                assertThat(qr.path("resourceType").asText()).isEqualTo("QuestionnaireResponse");
                assertThat(qr.path("identifier").path("value").asText()).isEqualTo(Integer.toString(id));
                assertThat(qr.findValuesAsText("linkId")).contains("remarks");
                assertThat(qr.findValuesAsText("valueString")).contains(id == 1 ? "2 to 9" : "4, 7");
                verify(run.audit).write(WebFixture.USER, FormAudit.Event.EXPORTED,
                        new FormAddress(plan.id(), plan.numbering(), 7, Integer.toString(id)), "xml-trip:source-fhir");
            }
        }
        String result = xml
                ? "records=2\nincompleteCharts=1\nincompleteXmlIncluded=1\nincompleteXmlWithheld=0\n"
                : "records=1\nincompleteCharts=1\nincompleteXmlIncluded=0\nincompleteXmlWithheld=1\n";
        assertThat(files.get("result.txt")).isEqualTo(result + (source ? "sourceFhirIncluded=2\nsourceFhirFailed=0\n" : ""));
    }

    @Test
    void shouldPreserveXmlAndContinue_whenOneOptionalEncodingFails(@TempDir Path folder) throws Exception {
        var plan = trail(folder, false, "note");
        var run = new History(plan);
        run.add(plan, "first");
        run.add(plan, "next");
        try (var encoder = org.mockito.Mockito.mockStatic(QuestionnaireResponseComposer.class)) {
            encoder.when(() -> QuestionnaireResponseComposer.captured(org.mockito.ArgumentMatchers.any()))
                    .thenThrow(new IllegalArgumentException("synthetic private text")).thenCallRealMethod();
            var files = run.download(false, true);
            assertThat(files).containsOnlyKeys("record-1.xml", "record-2.xml", "source/record-2.fhir.json", "result.txt");
            assertThat(files.get("record-1.xml")).contains("<note>first</note>");
            assertThat(files.get("source/record-2.fhir.json")).contains("QuestionnaireResponse", "next");
            assertThat(files.get("result.txt")).isEqualTo("records=2\nincompleteCharts=1\nsourceFhirIncluded=1\nsourceFhirFailed=1\n");
            verify(run.audit).write(WebFixture.USER, FormAudit.Event.REFUSED,
                    new FormAddress(plan.id(), plan.numbering(), 7, "1"), "xml-trip:source-fhir");
        }
    }

    @Test
    void shouldNotReleaseEitherFile_whenAccessOrGenerationChangesDuringComposition(@TempDir Path folder) throws Exception {
        var plan = trail(folder, true, "note");
        var run = new History(plan);
        run.add(plan, "synthetic private text");
        try (var encoder = org.mockito.Mockito.mockStatic(QuestionnaireResponseComposer.class)) {
            encoder.when(() -> QuestionnaireResponseComposer.captured(org.mockito.ArgumentMatchers.any()))
                    .thenThrow(new SecurityException("synthetic private text"));
            assertThat(run.download(true, true)).containsOnlyKeys("result.txt");
        }
        when(run.catalog.generation()).thenReturn("a", "a", "a", "a", "b");
        var files = run.download(true, true);
        assertThat(files).containsOnlyKeys("result.txt");
        assertThat(files.get("result.txt")).isEqualTo("records=0\nincompleteCharts=1\nsourceFhirIncluded=0\nsourceFhirFailed=0\n");
    }

    @Test
    void shouldSkipOnlyIneligibleRevisions_whenOtherRecordsCanBeRead(@TempDir Path folder) throws Exception {
        var active = trail(folder.resolve("active"), true, "note");
        var changed = trail(folder.resolve("changed"), true, "different");
        var run = new History(active);
        run.person.setFirstName("Example");
        run.person.setLastName("Synthetic");
        run.person.setYearOfBirth("2024");
        run.person.setMonthOfBirth("2");
        run.person.setDateOfBirth("29");
        run.add(changed, "incompatible");
        run.add(active, "refused");
        when(run.forms.export(WebFixture.USER, active.id(), 7, 2, active.numbering()))
                .thenThrow(new FormRefusal(FormRefusal.Code.REPORT, "withheld"));
        run.add(active, "permitted");
        var files = run.download();
        assertThat(files).containsOnlyKeys("record-1.xml", "result.txt");
        assertThat(files.get("record-1.xml")).contains("<note>permitted</note>", "<who>Synthetic, Example</who>",
                "<month>2024-02</month>", "<day>2024-02-29</day>").doesNotContain("incompatible", "withheld", "refused");
        assertThat(files.get("result.txt")).isEqualTo("records=1\nincompleteCharts=1\n");
        for (int id : List.of(1, 2))
            verify(run.audit).write(WebFixture.USER, FormAudit.Event.REFUSED,
                    new FormAddress(active.id(), active.numbering(), 7, Integer.toString(id)), FormAudit.detail(
                            new FormRefusal(FormRefusal.Code.REPORT, "unavailable")));
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"0000", "24", "10000"})
    void shouldReportBothBirthFactsMissing_whenTheYearIsAPlaceholder(String year, @TempDir Path folder) throws Exception {
        var active = trail(folder, true, "note");
        var run = new History(active);
        run.add(active, "fictional");
        run.person.setFirstName("Synthetic");
        run.person.setYearOfBirth(year);
        run.person.setMonthOfBirth("2");
        run.person.setDateOfBirth("7");
        var files = run.download();
        assertThat(files.get("incomplete/record-1.xml")).contains("<who>Synthetic</who>").doesNotContain("<month>", "<day>");
        assertThat(files.get("record-1-missing.txt")).isEqualTo("month\nday");
        assertThat(files.get("result.txt")).isEqualTo("records=1\nincompleteCharts=1\nincompleteXmlIncluded=1\nincompleteXmlWithheld=0\n");
    }

    @Test
    void shouldPreserveMonthPrecision_andRefuseAnInvalidDay(@TempDir Path folder) throws Exception {
        var active = trail(folder, true, "note");
        var run = new History(active);
        run.add(active, "fictional");
        run.person.setLastName("Synthetic");
        run.person.setYearOfBirth("2025");
        run.person.setMonthOfBirth("2");
        var files = run.download();
        assertThat(files.get("incomplete/record-1.xml")).contains("<who>Synthetic</who>", "<month>2025-02</month>").doesNotContain("<day>");
        assertThat(files.get("record-1-missing.txt")).isEqualTo("day");
        run.person.setDateOfBirth("29");
        files = run.download();
        assertThat(files).containsOnlyKeys("result.txt");
        assertThat(files.get("result.txt")).isEqualTo("records=0\nincompleteCharts=1\n");
    }

    @Test
    void shouldStopReadingThisChart_whenTheGenerationChanges(@TempDir Path folder) throws Exception {
        var active = trail(folder, true, "note");
        var run = new History(active);
        run.add(active, "first");
        run.add(active, "later");
        when(run.catalog.generation()).thenReturn("a", "a", "a", "b");
        var files = run.download();
        assertThat(files).containsOnlyKeys("result.txt");
        assertThat(files.get("result.txt")).isEqualTo("records=0\nincompleteCharts=1\n");
        verify(run.forms, org.mockito.Mockito.never()).export(WebFixture.USER, active.id(), 7, 2, active.numbering());
    }

    @Test
    void shouldRequireTheSameFormatAndSelection_whenReadingOlderReleases(@TempDir Path folder) throws Exception {
        var format = trail(folder, true, "note").exports().get("trip");
        var fields = format.fields();
        assertThat(format.sameMapping(null)).isFalse();
        assertThat(format.sameMapping(new ExportFormat("Trail", "trip", null, true, true, fields))).isFalse();
        assertThat(format.sameMapping(new ExportFormat("Other", "trip", null, false, true, fields))).isFalse();
        assertThat(format.sameMapping(new ExportFormat("Trail", "visit", null, false, true, fields))).isFalse();
        assertThat(format.sameMapping(new ExportFormat("Trail", "trip", "urn:other", false, true, fields))).isFalse();
    }
}
