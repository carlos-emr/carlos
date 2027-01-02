/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.report.ClinicalReports.PageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicSetsDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.MeasurementTypeLoader;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.ClinicalReports.ReportEvaluator;
import io.github.carlos_emr.carlos.report.export.ScopedExportDrafts;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Hashtable;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.ResourceBundle;
import java.util.concurrent.atomic.AtomicReference;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Renders the Clinical Reports page, the result of both {@code RunClinicalReport} and
 * {@code report/RemoveClinicalReport}, with the session history and request attributes those
 * addresses leave. f7e9151f5ba4 (#6180) changed three things the page shows: "Clear" and each
 * report's "Del" are POST forms (Clear to {@code report/RemoveAllClinicalReports}; Del to
 * {@code report/RemoveClinicalReport}, naming its report by the HTML-attribute-encoded
 * {@link ReportEvaluator#getKey()} instead of a list position); the page no longer empties the history itself when it is opened
 * with {@code ?clear=yes}; and a report id that is not in the report file gets a
 * {@code role="alert"} message above the report form. Before #6336 only the JSP source was read
 * ({@code ClinicalReportsLinksJspRegressionTest}) and the controller tests stopped at the session and
 * request attributes; nothing rendered the page.
 *
 * <p>The page also lists the report file's numerators and denominators
 * ({@code ClinicalReportManager}, the real bundled file), the measurement types, the patient sets
 * and the providers; those DAOs are empty mocks here. None of the classes the page runs keeps a
 * {@code SpringUtils} bean in a static field.</p>
 */
@Tag("integration")
@Tag("report")
class ClinicalReportsJspIntegrationTest {
    private static final String PAGE = "/WEB-INF/jsp/report/ClinicalReports.jsp";
    private static final String REMOVE_ACTION = JspRenderServer.CONTEXT_PATH + "/report/RemoveClinicalReport";
    private static final String REMOVE_ALL_ACTION = JspRenderServer.CONTEXT_PATH + "/report/RemoveAllClinicalReports";
    private static final String RUN_ACTION = JspRenderServer.CONTEXT_PATH + "/RunClinicalReport";
    /** Keys are random UUIDs in production; these hold every character an HTML attribute must escape. */
    private static final String FIRST_KEY = "FAKE-key-1\"&<b>x</b>'";
    private static final String SECOND_KEY = "FAKE-key-2&amp;\"";
    /** The one patient the signed-in user may not open: every lookup is refused, as the manager refuses it. */
    private static final int LOCKED = 990901;
    private static ClinicalReportsViewModelAssembler ASSEMBLER;

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        DemographicSetsDao patientSets = mock(DemographicSetsDao.class);
        when(patientSets.findSetNames()).thenReturn(List.of());
        MeasurementTypeLoader measurementTypeLoader = mock(MeasurementTypeLoader.class);
        ASSEMBLER = new ClinicalReportsViewModelAssembler(
                measurementTypeLoader,
                new io.github.carlos_emr.carlos.report.data.DemographicSets(patientSets));
        ProviderDataDao providers = mock(ProviderDataDao.class);
        when(providers.findAll(false)).thenReturn(List.of());
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.getReadableDemographicIds(any(), any())).thenAnswer(call -> {
            Collection<Integer> readable = new LinkedHashSet<>(call.<Collection<Integer>>getArgument(1));
            readable.remove(LOCKED);
            return readable;
        });
        DemographicManager patients = mock(DemographicManager.class);
        when(patients.getDemographic(any(), anyInt())).thenAnswer(call -> patient(call.getArgument(1)));
        when(patients.getDemographic(any(), anyString()))
                .thenAnswer(call -> patient(Integer.parseInt(call.getArgument(1))));
        server = JspRenderServer.builder(directory)
                .jsp(PAGE)
                .grantRole("doctor", "r", security)
                .bean(DemographicManager.class, patients)
                .bean(DemographicCustDao.class, mock(DemographicCustDao.class))
                .bean(MeasurementTypeLoader.class, measurementTypeLoader)
                .bean(DemographicSetsDao.class, patientSets)
                .bean(ProviderDataDao.class, providers)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @Test
    void shouldPostClearAndEachDel_asFormsThatNameTheReportByItsKey() throws Exception {
        ResourceBundle bundle = ResourceBundle.getBundle("oscarResources", Locale.ENGLISH);
        ArrayList<ReportEvaluator> history = new ArrayList<>(List.of(
                report("FAKE numerator/FAKE denominator", FIRST_KEY, 3, 7),
                report("FAKE second <b>numerator</b>/FAKE denominator", SECOND_KEY, 0, 2)));

        JspRenderServer.RenderedPage page = server.render(PAGE, request -> signIn(request, history)).assertOk();

        Document html = page.document();
        List<Element> removals = removalForms(html);
        assertThat(removals).hasSize(3);
        for (Element form : removals) {
            assertThat(form.attr("method")).isEqualTo("post");
            assertThat(form.select("input[name=id]")).isEmpty();
            Element submit = form.selectFirst("button[type=submit]");
            assertThat(submit).isNotNull();
            assertThat(submit.hasAttr("onclick")).isFalse();
            assertThat(form.select("a[href^=javascript:]")).isEmpty();
        }

        Element clear = removals.get(0);
        assertThat(clear.attr("action")).isEqualTo(REMOVE_ALL_ACTION);
        assertThat(clear.select("input")).isEmpty();
        assertThat(clear.selectFirst("button[type=submit]").text()).isEqualTo(bundle.getString("report.ClinicalReports.msgClear"));

        for (int i = 0; i < history.size(); i++) {
            Element delete = removals.get(i + 1);
            assertThat(delete.attr("action")).isEqualTo(REMOVE_ACTION);
            assertThat(delete.select("input")).hasSize(1);
            Element keyInput = delete.selectFirst("input");
            assertThat(keyInput.attr("type")).isEqualTo("hidden");
            assertThat(keyInput.attr("name")).isEqualTo("key");
            // What the browser posts back is exactly the key the controller compares with getKey().
            assertThat(keyInput.val()).isEqualTo(i == 0 ? FIRST_KEY : SECOND_KEY);
            assertThat(delete.selectFirst("button[type=submit]").text()).isEqualTo(bundle.getString("report.ClinicalReports.msgDel"));
            Element item = delete.parent();
            assertThat(item.tagName()).isEqualTo("li");
            assertThat(item.text()).startsWith(i == 0 ? "3 / 7" : "0 / 2");
        }
        // The keys are escaped in the markup itself: a raw quote would end the attribute early, a raw
        // ampersand would be read back as an entity, and a raw tag would become markup.
        assertThat(page.body())
                .contains("name=\"key\" value=\"FAKE-key-1&#34;&amp;&lt;b>x&lt;/b>&#39;\"")
                .contains("name=\"key\" value=\"FAKE-key-2&amp;amp;&#34;\"")
                .doesNotContain(FIRST_KEY, SECOND_KEY);
        assertThat(html.select("b")).isEmpty();
    }

    @Test
    void shouldReachTheRemoveRouteOnlyByPost_withNoRemovalLink() throws Exception {
        ArrayList<ReportEvaluator> history = new ArrayList<>(List.of(report("FAKE report/FAKE set", FIRST_KEY, 1, 1)));

        JspRenderServer.RenderedPage page = server.render(PAGE, request -> signIn(request, history)).assertOk();

        assertThat(page.body()).doesNotContain("RemoveClinicalReport?");
        assertThat(page.document().select("a[href*=RemoveClinicalReport]")).isEmpty();
        assertThat(removalForms(page.document())).hasSize(2);
    }

    @Test
    void shouldKeepTheReportHistory_whenThePageIsOpenedWithALegacyClearParameter() throws Exception {
        ArrayList<ReportEvaluator> history = new ArrayList<>(List.of(
                report("FAKE first/FAKE set", FIRST_KEY, 2, 4),
                report("FAKE second/FAKE set", SECOND_KEY, 1, 4)));
        AtomicReference<HttpSession> session = new AtomicReference<>();

        Document html = server.request(PAGE)
                .parameter("clear", "yes")
                .render(request -> {
                    signIn(request, history);
                    session.set(request.getSession());
                })
                .assertOk()
                .document();

        // Only a POST of the Clear form empties the history.
        assertThat(session.get().getAttribute("ClinicalReports")).isSameAs(history);
        List<Element> removals = removalForms(html);
        assertThat(removals).hasSize(3);
        assertThat(removals.get(1).selectFirst("input[name=key]").val()).isEqualTo(FIRST_KEY);
        assertThat(removals.get(2).selectFirst("input[name=key]").val()).isEqualTo(SECOND_KEY);
    }

    @Test
    void shouldOfferNoClearOrDel_whenNoReportHasBeenRun() throws Exception {
        Document html = server.render(PAGE, request -> signIn(request, null)).assertOk().document();

        assertThat(removalForms(html)).isEmpty();
        assertThat(runForm(html)).isNotNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "fr-CA", "es"})
    void shouldWarnAboveTheReportForm_whenTheControllerFoundNoSuchReport(String language) throws Exception {
        ResourceBundle bundle = ResourceBundle.getBundle("oscarResources", Locale.forLanguageTag(language));

        JspRenderServer.RenderedPage page = server.request(PAGE)
                .header("Accept-Language", language)
                .render(request -> {
                    request.setAttribute("clinicalReportUnknown", Boolean.TRUE);
                    signIn(request, null);
                })
                .assertOk();

        assertThat(page.body()).contains("<p class=\"clinical-report-unknown\" role=\"alert\">");
        Elements alerts = page.document().select("p.clinical-report-unknown");
        assertThat(alerts).hasSize(1);
        Element alert = alerts.first();
        assertThat(alert.attr("role")).isEqualTo("alert");
        assertThat(alert.wholeText()).isEqualTo(bundle.getString("report.ClinicalReports.unknownReport"));
        // Directly above the fieldset that holds the report form, so it is read before the form.
        Element next = alert.nextElementSibling();
        assertThat(next.tagName()).isEqualTo("fieldset");
        assertThat(next.selectFirst("form")).isSameAs(runForm(page.document()));
    }

    @Test
    void shouldShowNoUnknownReportWarning_unlessTheControllerFlaggedOne() throws Exception {
        Document plain = server.render(PAGE, request -> signIn(request, null)).assertOk().document();
        Document cleared = server.render(PAGE, request -> {
            request.setAttribute("clinicalReportUnknown", Boolean.FALSE);
            signIn(request, null);
        }).assertOk().document();

        assertThat(plain.select("p.clinical-report-unknown")).isEmpty();
        assertThat(plain.select("[role=alert]")).isEmpty();
        assertThat(cleared.select("p.clinical-report-unknown")).isEmpty();
        assertThat(runForm(plain)).isNotNull();
    }

    @Test
    void shouldLeaveOutThePatient_whenUserMayNotOpenTheRecord() throws Exception {
        AtomicReference<HttpSession> session = new AtomicReference<>();

        Document html = renderResults(session, "11", "" + LOCKED, "12");

        assertThat(resultRows(html)).containsExactly("FAKE-11 11 true", "FAKE-12 12 true");
        assertThat(html.html()).doesNotContain("" + LOCKED);
        Element notice = html.selectFirst("#restrictedPatientsOmitted");
        assertThat(notice).isNotNull();
        assertThat(notice.attr("role")).isEqualTo("status");
        assertThat(notice.text()).isEqualTo(ResourceBundle.getBundle("oscarResources", Locale.ENGLISH)
                .getString("report.msgRestrictedPatientsOmitted"));
        // The page is complete and still offers the export, which leaves the same patient out.
        Element export = html.selectFirst("form[action$=/report/ClinicalReportExportCsv]");
        assertThat(export.attr("method")).isEqualTo("post");
        assertThat(export.selectFirst("input[name=getCSV]").attr("formaction")).isEmpty();
        assertThat(export.selectFirst("input[name=getXLS]").attr("formaction"))
                .isEqualTo(JspRenderServer.CONTEXT_PATH + "/report/ClinicalReportExportSpreadsheet");
        Element token = export.selectFirst("input[name=exportToken]");
        assertThat(token).isNotNull();
        assertThat(ScopedExportDrafts.getClinicalCsv(session.get(), "999998", token.val()).orElseThrow().lines())
                .hasSize(3)
                .last().asString().startsWith("FAKE-12,12,true");
    }

    @Test
    void shouldShowNoNotice_whenUserMayOpenEveryPatient() throws Exception {
        Document html = renderResults(new AtomicReference<>(), "11", "12");

        assertThat(resultRows(html)).containsExactly("FAKE-11 11 true", "FAKE-12 12 true");
        assertThat(html.select("#restrictedPatientsOmitted")).isEmpty();
    }

    @Test
    void shouldShowTheNotice_whenUserMayOpenNoPatient() throws Exception {
        Document html = renderResults(new AtomicReference<>(), "" + LOCKED);

        assertThat(resultRows(html)).isEmpty();
        assertThat(html.select("#restrictedPatientsOmitted")).hasSize(1);
    }

    @Test
    void shouldKeepFlagsAndExportOrder_whenRenderingSortableResults() throws Exception {
        var session = new AtomicReference<HttpSession>();
        String text = "FAKE <b> & \"quoted\"";
        var rows = new ArrayList<>(List.of(
                new Hashtable<>(Map.of("_demographic_no", "12", "_report_result", "false", "Reading", "10")),
                new Hashtable<>(Map.of("_demographic_no", "11", "_report_result", "true", "Reading", text))));
        Document html = server.render(PAGE, request -> {
            request.setAttribute("showfields", new String[] {"lastName"});
            request.setAttribute("extraValues", List.of(Map.entry("Reading", "test")));
            request.setAttribute("list", rows);
            session.set(request.getSession());
            signIn(request, null);
        }).assertOk().document();

        Element table = html.selectFirst("#results_table[data-carlos-table]");
        assertThat(table.select("thead th[scope=col] span[data-table-sort]").eachText())
                .containsExactly("Last Name", "Demographic #", "Report Result", "Reading");
        assertThat(table.select("tbody tr.red").text()).isEqualTo("FAKE-12 12 false 10");
        assertThat(table.select("tbody tr.red td:last-child").attr("data-sort-type")).isEqualTo("number");
        assertThat(table.select("tbody tr:last-child td:last-child").attr("data-sort-value")).isEqualTo(text);
        assertThat(table.select("tbody b")).isEmpty();
        String token = html.selectFirst("input[name=exportToken]").val();
        assertThat(ScopedExportDrafts.getClinicalCsv(session.get(), "999998", token).orElseThrow().lines())
                .containsExactly("Last Name,Demographic #,Report Result,Reading", "FAKE-12,12,false,10",
                        "FAKE-11,11,true,\"FAKE <b> & \"\"quoted\"\"\"");
    }

    /** The page as {@code RunClinicalReport} forwards to it, with one result row for each patient. */
    private static Document renderResults(AtomicReference<HttpSession> session, String... patients) throws Exception {
        ArrayList<Hashtable<String, Object>> rows = new ArrayList<>();
        for (String patient : patients) {
            rows.add(new Hashtable<>(Map.of("_demographic_no", patient, "_report_result", "true")));
        }
        return server.render(PAGE, request -> {
            request.setAttribute("showfields", new String[] {"lastName"});
            request.setAttribute("list", rows);
            session.set(request.getSession());
            signIn(request, null);
        }).assertOk().document();
    }

    private static List<String> resultRows(Document html) {
        return html.select("#results_table tr:has(td)").eachText();
    }

    private static Demographic patient(int number) {
        if (number == LOCKED) {
            throw new SecurityException("missing required sec object (_demographic)");
        }
        Demographic patient = new Demographic();
        patient.setDemographicNo(number);
        patient.setLastName("FAKE-" + number);
        patient.setFirstName("Test");
        patient.setSex("F");
        return patient;
    }

    /** A run report as the history holds it; the page reads its name, counts and key. */
    private static ReportEvaluator report(String name, String key, int numeratorCount, int denominatorCount) {
        ReportEvaluator report = mock(ReportEvaluator.class);
        when(report.getName()).thenReturn(name);
        when(report.getKey()).thenReturn(key);
        when(report.getNumeratorCount()).thenReturn(numeratorCount);
        when(report.getDenominatorCount()).thenReturn(denominatorCount);
        return report;
    }

    /** The signed-in session the page's {@code _report} check reads, with the report history, if any. */
    private static void signIn(HttpServletRequest request, ArrayList<ReportEvaluator> history) {
        HttpSession session = request.getSession();
        session.setAttribute("userrole", "doctor");
        session.setAttribute("user", "999998");
        if (history != null) {
            session.setAttribute("ClinicalReports", history);
        }
        try {
            request.setAttribute("page", ASSEMBLER.assemble(request, LoggedInInfo.getLoggedInInfoFromSession(request)));
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    private static List<Element> removalForms(Document html) {
        return html.select("form").stream()
                .filter(form -> List.of(REMOVE_ACTION, REMOVE_ALL_ACTION).contains(form.attr("action"))).toList();
    }

    private static Element runForm(Document html) {
        return html.select("form").stream().filter(form -> RUN_ACTION.equals(form.attr("action")))
                .findFirst().orElse(null);
    }
}
