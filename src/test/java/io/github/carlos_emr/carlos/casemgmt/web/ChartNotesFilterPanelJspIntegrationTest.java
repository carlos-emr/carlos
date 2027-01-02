/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.casemgmt.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.web.formbeans.CaseManagementEntryFormBean;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsSourceFieldPresenceResolver;
import io.github.carlos_emr.carlos.encounter.display.EchartCalculatorResolver;
import io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreferenceResolver;
import io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreferences;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Set;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.web.context.WebApplicationContext;

/**
 * The note filter panel of the chart as the server renders it: which button applies the filter, and the line
 * that names the filter in use, which the chart script fills ({@code scripts/echart-note-filter-summary.test.js}).
 *
 * @since 2026-12-25
 */
@Tag("integration")
@Tag("casemgmt")
@DisplayName("Chart note filter panel")
class ChartNotesFilterPanelJspIntegrationTest {
    private static final String CHART_NOTES = "/WEB-INF/jsp/casemgmt/ChartNotes.jsp";
    private static final String PATIENT = "1001";
    private static final String PROVIDER = "999998";

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        EchartDisplayPreferenceResolver preferences = mock(EchartDisplayPreferenceResolver.class);
        when(preferences.resolve(PROVIDER)).thenReturn(EchartDisplayPreferences.defaults());
        server = JspRenderServer.builder(directory)
                .jsp(CHART_NOTES)
                .grantRole("doctor", "x")
                .bean(DemographicManager.class, mock(DemographicManager.class))
                .bean(ProgramManager2.class, mock(ProgramManager2.class))
                .bean(EchartDisplayPreferenceResolver.class, preferences)
                .bean(CdsSourceFieldPresenceResolver.class, mock(CdsSourceFieldPresenceResolver.class))
                .bean(EchartCalculatorResolver.class,
                        new EchartCalculatorResolver(mock(SystemPreferencesDao.class)))
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @ParameterizedTest
    @CsvSource({
        "en, Apply filter, A filter is in use. Some notes may not be shown.",
        "fr-CA, Appliquer le filtre, Un filtre est actif. Certaines notes peuvent ne pas \u00eatre affich\u00e9es.",
        "es, Aplicar filtro, Hay un filtro activo. Es posible que algunas notas no se muestren.",
        "pl, Zastosuj filtr, Filtr jest w\u0142\u0105czony. Niekt\u00f3re notatki mog\u0105 nie by\u0107 wy\u015bwietlane.",
        "pt-BR, Aplicar filtro, Um filtro est\u00e1 ativo. Algumas notas podem n\u00e3o ser exibidas."
    })
    void shouldNameTheButtonThatAppliesTheFilter_inEveryLanguage(String language, String button, String notice)
            throws Exception {
        Document html = render(language);

        assertThat(html.select("#filter input[data-note-action=hideFilter]")).extracting(Element::val)
                .containsExactly(button);
        assertThat(html.select("#filteredresults [data-filter-notice]")).extracting(Element::text)
                .containsExactly(notice);
    }

    /** The script matches a line to the panel's boxes by name, and shows only the lines it has filled. */
    @Test
    void shouldCarryAnEmptyLineForEachFilter_untilOneIsApplied() throws Exception {
        Document html = render("en");

        Element summary = html.getElementById("filteredresults");
        assertThat(summary.hasAttr("hidden")).isTrue();
        assertThat(summary.select("[data-filter]")).allMatch(line -> line.hasAttr("hidden"))
                .extracting(line -> line.attr("data-filter"))
                .containsExactly("filter_providers", "issues", "note_sort");
        assertThat(summary.select("[data-filter-values]")).hasSize(3).allMatch(values -> values.text().isEmpty());
        assertThat(html.select("#filter input[name=filter_providers]")).extracting(Element::val)
                .containsExactly("a", "900001");
        assertThat(html.select("#filter label:has(input[value=900001])").text()).isEqualTo("FAKE-Smith, Anna");
        assertThat(html.select("#filter input[name=issues], #filter input[name=note_sort]")).isNotEmpty()
                .allMatch(box -> box.closest("label") != null);
    }

    private static Document render(String language) throws Exception {
        return server.request(CHART_NOTES)
                .header("Accept-Language", language)
                .parameter("demographicNo", PATIENT)
                .parameter("providerNo", PROVIDER)
                .render(ChartNotesFilterPanelJspIntegrationTest::openChart)
                .assertOk()
                .document();
    }

    private static void openChart(HttpServletRequest request) {
        HttpSession session = request.getSession();
        session.setAttribute("userrole", "doctor");
        session.setAttribute("user", PROVIDER);
        LoggedInInfo login = new LoggedInInfo();
        login.setLoggedInProvider(new Provider(PROVIDER));
        LoggedInInfo.setLoggedInInfoIntoSession(session, login);
        CaseManagementEntryFormBean form = new CaseManagementEntryFormBean();
        form.setIssueCheckList(new ArrayList<>());
        session.setAttribute("caseManagementEntryForm" + PATIENT, form);
        Provider author = new Provider("900001");
        author.setLastName("FAKE-Smith");
        author.setFirstName("Anna");
        request.setAttribute("providers", Set.of(author));
        request.setAttribute("change_flag", "false");
        request.setAttribute("from", "casemgmt");
        request.setAttribute("demoName", "FAKE, Patient");
        request.setAttribute("newNote", "false");
        request.setAttribute("noteId", "502");
        request.setAttribute("page", ChartNotesViewModel.assemble(
                request, login, PATIENT, new ChartNotesPatient(Integer.parseInt(PATIENT), null, null),
                null, null, null, null, null));
        WebApplicationContext web = mock(WebApplicationContext.class);
        when(web.getBean(CaseManagementManager.class)).thenReturn(mock(CaseManagementManager.class));
        request.getServletContext().setAttribute(WebApplicationContext.ROOT_WEB_APPLICATION_CONTEXT_ATTRIBUTE, web);
    }
}
