/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.report.pageUtil;

import java.nio.file.Path;
import java.util.List;
import java.util.Properties;

import jakarta.servlet.http.HttpServletRequest;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicSetsDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicSets;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.data.ReportCohortAccessResolver;
import io.github.carlos_emr.carlos.report.service.PatientSetService;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The pages of the patient sets, whose buttons are pressed as a browser does it. */
@Tag("integration")
@Tag("report")
class PatientSetPagesJspIntegrationTest {
    private static final String SET = "FAKE \"R&D\" set";
    private static final DemographicSetsDao SETS = mock(DemographicSetsDao.class);
    private static final DemographicManager PATIENTS = mock(DemographicManager.class);

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    private DemographicSets member;

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        SecurityInfoManager.PrivilegeSnapshot patientRights = mock(SecurityInfoManager.PrivilegeSnapshot.class);
        when(patientRights.isAllowedAccessToPatientRecord(41)).thenReturn(true);
        when(patientRights.hasPrivilege("_demographic", "r", "41")).thenReturn(true);
        when(security.readOnlySnapshot(any(), anyCollection())).thenReturn(patientRights);
        ReportCohortAccessResolver cohortAccessResolver = new ReportCohortAccessResolver(
                security, mock(ProviderDataDao.class), mock(DemographicDao.class), mock(SiteDao.class), () -> false);
        server = JspRenderServer.builder(directory)
                .jsp("/WEB-INF/jsp/oscarReport/demographicSetEdit.jsp", "/WEB-INF/jsp/demographic/demographicCohort.jsp")
                .controller(PatientSetController.class,
                        () -> new PatientSetController(new PatientSetService(SETS, PATIENTS), PATIENTS, security,
                                cohortAccessResolver))
                .grantRole("doctor", "x", security)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    void storeOneSet() {
        reset(SETS, PATIENTS);
        member = new DemographicSets();
        member.setDemographicNo(41);
        member.setArchive("0");
        Demographic patient = new Demographic();
        patient.setLastName("FAKE-<Smith>");
        patient.setFirstName("Pat");
        patient.setYearOfBirth("1980");
        patient.setMonthOfBirth("01");
        patient.setDateOfBirth("09");
        patient.setRosterStatus("RO");
        patient.setProviderNo("999998");
        when(PATIENTS.getDemographic(any(), eq("41"))).thenReturn(patient);
        when(SETS.findSetNames()).thenReturn(List.of(SET));
        when(SETS.findBySetName(SET)).thenReturn(List.of(member));
    }

    @ParameterizedTest
    @CsvSource({"en,Delete", "fr,Supprimer", "es,Borrar", "pt-BR,Deletar"})
    void shouldTakeThePatientOutOfTheSet_inEveryLanguage(String language, String label) throws Exception {
        press(membersPage(language), language, label);

        verify(SETS).archiveMembers(SET, List.of(41));
        verify(SETS, never()).markNotEligible(any(), any());
    }

    @Test
    void shouldMarkThePatientAsNotEligible_withTheOtherButton() throws Exception {
        press(membersPage("en"), "en", "Set Ineligible");

        verify(SETS).markNotEligible(SET, List.of(41));
        verify(SETS, never()).archiveMembers(any(), any());
    }

    @Test
    void shouldShowTheRecordOfTheMember_withoutTouchingItsText() throws Exception {
        Document page = membersPage("en");

        assertThat(page.select("#demoTable tbody tr td").stream().map(Element::text).toList().subList(1, 8))
                .containsExactly("41", "FAKE-<Smith>, Pat", "1980-01-09", page.select("#demoTable tbody td").get(4).text(), "RO",
                        "FAKE, Doctor", "Eligible");
        assertThat(page.select("select[name=patientSet] option").eachAttr("value")).containsExactly("-1", SET);
    }

    @Test
    void shouldShowAnEmptyRecord_whenThePatientIsGone() throws Exception {
        when(PATIENTS.getDemographic(any(), eq("41"))).thenReturn(null);

        assertThat(membersPage("en").select("#demoTable tbody tr td").eachText()).contains("41", ",", "Eligible");
    }

    @Test
    void shouldTickEveryPatient_withTheBoxInTheHeading() throws Exception {
        Document page = membersPage("en");

        assertThat(page.select("#demoTable tbody input[type=checkbox]").eachAttr("name")).containsExactly("demoNo");
        assertThat(page.selectFirst("#select_all").attr("data-on-change")).isEqualTo("report.patientSetEdit.selectAll");
        assertThat(page.selectFirst("#mainContent").attr("data-start")).isEqualTo("report.patientSetEdit");
        assertThat(page.select("script[src]").eachAttr("src"))
                .anySatisfy(src -> assertThat(src).contains("/js/report/patientSetEdit.js"));
        assertThat(page.select("script:not([src])")).isEmpty();
    }

    @Test
    void shouldAddThePatient_withTheButtonOfASet() throws Exception {
        Document saved = press(setsPage(), "en", SET);

        verify(SETS).addActiveMembers(SET, List.of(41));
        assertThat(saved.select(".demographicSection p").text()).isEqualTo("Saved Pat FAKE-<Smith> to " + SET);
    }

    @Test
    void shouldAddThePatient_toASetWithANewName() throws Exception {
        Element name = setsPage().selectFirst("input[type=text][name=setName]");
        name.val("FAKE new");

        Document saved = submit(name.closest("form"), null, "en");

        verify(SETS).addActiveMembers("FAKE new", List.of(41));
        assertThat(saved.select(".demographicSection p").text()).endsWith("to FAKE new");
    }

    @Test
    void shouldStoreNothing_whenThePageOpens() throws Exception {
        when(SETS.findSetNamesByDemographicNo(41)).thenReturn(List.of("FAKE current"));

        Document page = setsPage();

        assertThat(page.select(".demographicSection > ul li").eachText()).containsExactly("FAKE current");
        assertThat(page.select("a[href]")).isEmpty();
        assertThat(page.select("form").eachAttr("method")).containsOnly("post");
        verify(SETS, never()).addActiveMembers(any(), any());
    }

    private static Document membersPage(String language) throws Exception {
        return draw(server.open("/report/DemographicSetEdit").post().parameter("patientSet", SET), language);
    }

    private static Document setsPage() throws Exception {
        return draw(server.open("/demographic/ViewDemographicCohort").parameter("demographic_no", "41"), "en");
    }

    /** Ticks every patient and presses the button with this label. */
    private static Document press(Document page, String language, String label) throws Exception {
        Element button = page.select("input[type=submit], button[type=submit]").stream()
                .filter(each -> label.equals(each.is("button") ? each.text() : each.val())).findFirst().orElseThrow();
        page.select("input[type=checkbox][name]").attr("checked", "");
        return submit(button.closest("form"), button, language);
    }

    /** Sends the form to the address of the button, or to its own. */
    private static Document submit(Element form, Element button, String language) throws Exception {
        String action = button != null && button.hasAttr("formaction") ? button.attr("formaction") : form.attr("action");
        JspRenderServer.Request request = server.open(action.substring(JspRenderServer.CONTEXT_PATH.length()));
        if (form.attr("method").equalsIgnoreCase("post")) {
            request.post();
        }
        for (Element field : form.select("input[name]:not([type=submit], [type=checkbox]), input[type=checkbox][checked][name]")) {
            request.parameter(field.attr("name"), field.val());
        }
        if (button != null && button.hasAttr("name")) {
            request.parameter(button.attr("name"), button.val());
        }
        return draw(request, language);
    }

    private static Document draw(JspRenderServer.Request request, String language) throws Exception {
        return request.header("Accept-Language", language).render(PatientSetPagesJspIntegrationTest::signIn).assertOk().document();
    }

    private static void signIn(HttpServletRequest request) {
        PageServletFixture.signIn(request.getSession());
        request.getSession().setAttribute("userrole", "doctor");
        Properties providers = new Properties();
        providers.setProperty("999998", "FAKE, Doctor");
        request.getSession().setAttribute("providerBean", providers);
    }
}
