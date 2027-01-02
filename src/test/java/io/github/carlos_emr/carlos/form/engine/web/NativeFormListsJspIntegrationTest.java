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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.form.engine.availability.AvailabilityReport;
import io.github.carlos_emr.carlos.form.engine.availability.AvailabilityReport.Kind;
import io.github.carlos_emr.carlos.form.engine.availability.AvailabilityReport.Line;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The history of a form and the administration report, rendered by the real JSP compiler. */
@Tag("integration")
class NativeFormListsJspIntegrationTest {
    private static final String SETTINGS = "/WEB-INF/jsp/demographic/cdsExportSettings.jsp";
    private static final String EXPORT = "/WEB-INF/jsp/form/engine/export-forms.jsp";
    private static final String HISTORY = "/WEB-INF/jsp/form/engine/history.jsp";
    private static final String HANDLERS = "/WEB-INF/jsp/form/engine/handlers.jsp";
    private static final String HOSTILE = "\"><img src=x onerror=alert(1)>'&amp;${1+1}";

    @TempDir
    private static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void start() throws Exception {
        var patient = new Demographic();
        patient.setLastName("FAKE-Last");
        patient.setFirstName("FAKE-First");
        patient.setSex("F");
        patient.setYearOfBirth("1980");
        patient.setMonthOfBirth("01");
        patient.setDateOfBirth("02");
        var patients = mock(DemographicManager.class);
        when(patients.getDemographic(any(LoggedInInfo.class), any(Integer.class))).thenReturn(patient);
        server = JspRenderServer.builder(directory).jsp(HISTORY, HANDLERS, EXPORT, SETTINGS).bean(DemographicManager.class, patients)
                .bean(DemographicCustDao.class, mock(DemographicCustDao.class)).start();
    }

    @AfterAll
    static void stop() throws Exception {
        if (server != null) server.close();
    }

    private static Document render(String jsp, Object page) throws Exception {
        return server.render(jsp, request -> {
            LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), WebFixture.USER);
            request.setAttribute("page", page);
        }).assertOk().document();
    }

    private static HistoryPage history(String language, List<HistoryPage.Row> rows, List<HistoryPage.Problem> problems, int page, int pages) {
        return history(language, rows, problems, page, pages, "");
    }

    private static HistoryPage history(String language, List<HistoryPage.Row> rows, List<HistoryPage.Problem> problems, int page, int pages, String confidentiality) {
        return new HistoryPage(language, WebFixture.PATIENT, "FAKE-Last, FAKE-First F 40 years", HOSTILE, rows, problems, rows.size(), page, pages, page > 1 ? "/form/nativeHistory?a=1&page=1" : null,
                page < pages ? "/form/nativeHistory?a=1&page=3" : null, "/encounter/ViewFormlist?demographic_no=12", confidentiality);
    }

    @Test
    void shouldAllowAutomaticTokenInjection_onBothNativePostForms() throws Exception {
        for (String jsp : List.of(EXPORT, SETTINGS)) {
            var page = server.render(jsp, request -> {}).assertOk().document();
            var form = page.selectFirst("form[method=post]");
            assertThat(form).isNotNull();
            assertThat(page.select("form")).hasSize(1);
            assertThat(form.attr("action")).startsWith("/").doesNotStartWith("//")
                    .endsWith(jsp.equals(EXPORT) ? "/form/exportForms" : "/form/cdsExportSettings");
            assertThat(form.select("input[name=CSRF-TOKEN]")).isEmpty();
            assertThat(form.select("script")).isEmpty();
        }
    }

    @Test
    void shouldOfferSavedFields_withoutAnInstalledPackage() throws Exception {
        var page = server.render(EXPORT, request -> {
            request.setAttribute("plans", List.of());
            request.setAttribute("patientSets", List.of(HOSTILE));
        }).assertOk().document();
        assertThat(page.select("#choice, button[type=submit], #xmlOptions, img")).isEmpty();
        assertThat(page.select("#chartExport[type=button]")).hasSize(1);
        assertThat(page.select("#chartScope").text()).contains("Reports", "saved-form.xml");
        assertThat(page.select("#patient")).hasSize(1);
        assertThat(page.select("#patientSet option").last().val()).isEqualTo(HOSTILE);
    }

    @Test
    void shouldEncodeFormNamesAndPatientSets_onTheExportScreen() throws Exception {
        var page = server.render(EXPORT, request -> {
            request.setAttribute("plans", List.of(java.util.Map.of("id", "trail", "title", HOSTILE, "edition", "1",
                    "formats", List.of(java.util.Map.of("key", "trip", "title", HOSTILE)))));
            request.setAttribute("patientSets", List.of(HOSTILE));
        }).assertOk().document();
        assertThat(page.select("img")).isEmpty();
        assertThat(page.select("#choice optgroup option").eachAttr("value")).containsExactly("trail/pdf", "trail/fhir", "trail/fhir-xml", "trail/xml-trip");
        assertThat(page.select("#patientSet option").last().val()).isEqualTo(HOSTILE);
        assertThat(page.select("form input[name=CSRF-TOKEN]")).isEmpty();
        assertThat(page.select("form input[name=acknowledged][required]")).hasSize(1);
        assertThat(page.select("form input[name=includeIncompleteXml][type=checkbox][value=yes]")).hasSize(1);
        assertThat(page.select("form input[name=includeIncompleteXml][checked]")).isEmpty();
        assertThat(page.select("label[for=includeIncompleteXml]").text()).contains("Include incomplete XML for review");
        assertThat(page.select("#xmlHelp").text()).contains("incomplete/", "-review.txt");
        assertThat(page.select("form input[name=includeSourceFhir][type=checkbox][value=yes]")).hasSize(1);
        assertThat(page.select("form input[name=includeSourceFhir][checked]")).isEmpty();
        assertThat(page.select("#sourceHelp").text()).contains("full saved form", "source/", "identifiers");
    }

    @Test
    void shouldOfferEveryAction_forARecordThatCanBeOpened() throws Exception {
        var open = new HistoryPage.Row(2, HOSTILE, "2025-01-01", "2025-01-02 10:20", HOSTILE, "1.0.0", false, true, null, "/form/native?form=a&formId=2",
                "/form/native?form=a&formId=2&view=print", "/form/nativeExport?form=a&formId=2");
        var closed = new HistoryPage.Row(1, "FAKE other name", "", "", "", "", null, false, "FAKE reason <b>x</b>", "/form/native?source=a&formId=1", null, null);

        Document html = render(HISTORY, history("en", List.of(open, closed), List.of(), 2, 3));

        var rows = html.select("#form-history tbody tr");
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).select("a").eachAttr("href")).containsExactly("/carlos/form/native?form=a&formId=2", "/carlos/form/native?form=a&formId=2&view=print",
                "/carlos/form/nativeExport?form=a&formId=2");
        assertThat(rows.get(0).select("a").eachText()).containsExactly("Open", "Print", "Export");
        assertThat(rows.get(0).text()).contains("2025-01-02 10:20", "Latest", "1.0.0", "Not complete");
        assertThat(rows.get(1).select("a").eachAttr("href")).containsExactly("/carlos/form/native?source=a&formId=1");
        assertThat(rows.get(1).text()).contains("FAKE other name", "FAKE reason <b>x</b>", "Why it cannot be opened").doesNotContain("complete", "Latest");
        assertThat(html.select("#form-history-pages a").eachText()).containsExactly("Newer", "Older");
        assertThat(html.selectFirst("#form-history-pages span").text()).isEqualTo("Page 2 of 3");
        assertThat(html.selectFirst("h1").text()).isEqualTo("Saved records: " + HOSTILE);
        assertThat(html.select("img, b, script:not([src])")).isEmpty();
        assertThat(html.selectFirst("main").text()).contains("FAKE-Last, FAKE-First");
    }

    @Test
    void shouldEndThePaperWithTheStatementOfTheClinic_whenItHasOne() throws Exception {
        Document html = render(HISTORY, history("en", List.of(), List.of(), 1, 1, "FAKE statement"));

        assertThat(html.select("main + #printed-end.d-none.d-print-block").eachText()).containsExactly("FAKE statement END OF PRINTED DOCUMENT");
        assertThat(render(HISTORY, history("en", List.of(), List.of(), 1, 1)).text()).doesNotContain("END OF PRINTED DOCUMENT");
    }

    @Test
    void shouldNotSayThatNothingIsSaved_whenItCouldNotBeRead() throws Exception {
        Document failed = render(HISTORY, history("fr", List.of(), List.of(new HistoryPage.Problem(null, "FAKE sentence")), 1, 1));
        assertThat(failed.select("[role=alert]").eachText()).containsExactly("FAKE sentence");
        assertThat(failed.select("#form-history, #form-history-none, #form-history-pages")).isEmpty();
        assertThat(failed.selectFirst("html").attr("lang")).isEqualTo("fr");
        assertThat(failed.selectFirst("h1").text()).startsWith("Fiches enregistrées");

        Document empty = render(HISTORY, history("en", List.of(), List.of(), 1, 1));
        assertThat(empty.selectFirst("#form-history-none").text()).isEqualTo("No records of this form are saved for this patient.");
    }

    private static AvailabilityPage report(boolean all, Line... lines) {
        return AvailabilityPage.of(new AvailabilityReport("", LocalDateTime.of(2026, 1, 2, 3, 4), List.of(lines)),
                new AvailabilityPage.Choice(all, Kind.FORM, "INVALID", HOSTILE, AvailabilityPage.Column.LABEL, true), Locale.ENGLISH);
    }

    @Test
    void shouldShowTheReport_withWhatToDo() throws Exception {
        var faulty = new Line(Kind.FORM, HOSTILE, "a", "1.0.0", "history", true, "INVALID", true, 1234L, LocalDateTime.of(2025, 6, 7, 8, 9), null, HOSTILE);

        Document html = render(HANDLERS, report(false, faulty));

        var row = html.selectFirst("#form-report tbody tr");
        assertThat(row.text()).contains("Installed form", HOSTILE, "1.0.0", "Saved records only", "Required", "Faulty package", "1234", "2025-06-07 08:09",
                "Install a corrected release of this form.");
        assertThat(html.selectFirst("#generation").text()).isEqualTo("no forms package is installed");
        assertThat(html.select("th[aria-sort=descending]").eachText()).containsExactly("Name");
        assertThat(html.select("#filter-kind option[selected]").eachText()).containsExactly("Installed form");
        assertThat(html.select("#filter-state option[selected]").eachText()).containsExactly("Faulty package");
        assertThat(html.selectFirst("#filter-text").val()).isEqualTo(HOSTILE);
        assertThat(html.select(".nav-link.active").eachText()).containsExactly("Needs attention 1");
        assertThat(html.select("form input[type=hidden]").eachAttr("name")).containsExactly("show", "sort", "order");
        assertThat(html.select("a[href^=/carlos/form/nativeHandlersExport?show=attention&kind=FORM&state=INVALID&text=]")).as("link to the CSV file").hasSize(1);
        assertThat(html.select("img, script:not([src]), [onerror]")).isEmpty();
        assertThat(html.text()).doesNotContain("???");
    }

    @Test
    void shouldSayThatAllIsWell_whenNothingNeedsAttention() throws Exception {
        assertThat(render(HANDLERS, report(false)).selectFirst(".alert-success").text()).isEqualTo("Nothing needs attention.");
        assertThat(render(HANDLERS, report(true)).select(".alert-success, #form-report, #not-listed")).isEmpty();
    }

    @Test
    void shouldSayHowManyRecordsTheChartLeavesOut_onEveryTab() throws Exception {
        var old = new Line(Kind.SOURCE, "FAKE old", "old", null, null, false, "NOT_LISTED", false, 12L, null, null, "listed = 'suppressed'");

        var link = render(HANDLERS, report(false, old)).selectFirst("#not-listed");

        assertThat(link.text()).isEqualTo("Saved records that are kept but not shown in the chart: 12");
        assertThat(link.selectFirst("a").attr("href")).endsWith("/form/nativeHandlers?show=all&state=NOT_LISTED");
    }
}
