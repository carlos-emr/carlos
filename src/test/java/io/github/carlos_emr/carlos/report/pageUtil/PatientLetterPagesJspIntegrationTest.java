/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.report.pageUtil;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Date;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;

import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.data.PatientLetterBatchService;
import io.github.carlos_emr.carlos.report.letter.PatientLetterPdfService;
import io.github.carlos_emr.carlos.report.letter.PatientLetterTemplateException;
import io.github.carlos_emr.carlos.report.letter.PatientLetterTemplateException.Problem;
import io.github.carlos_emr.carlos.report.letter.PatientLetterTemplateException.Reason;
import io.github.carlos_emr.carlos.report.letter.PatientLetterTemplateService;
import io.github.carlos_emr.carlos.report.letter.PatientLetterTemplateService.ListedTemplate;
import io.github.carlos_emr.carlos.report.service.PatientEnvelopePdfService;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The page for the letters of chosen patients, and the library of their templates. */
@Tag("integration")
@Tag("report")
@DisplayName("Pages of the patient letters")
class PatientLetterPagesJspIntegrationTest {

    private static final String LETTERS = "/report/ViewGenerateLetters";
    private static final String LIBRARY = "/report/ViewManageLetters";
    private static final String NAME = "FAKE \"A&B\" <O'Neil>";
    private static final PatientLetterTemplateService TEMPLATES = mock(PatientLetterTemplateService.class);
    private static final PatientEnvelopePdfService ENVELOPES = mock(PatientEnvelopePdfService.class);

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        Demographic patient = new Demographic();
        patient.setLastName("FAKE-Smith");
        patient.setFirstName("FAKE-Ann");
        DemographicManager patients = mock(DemographicManager.class);
        when(patients.getDemographic(any(), anyString())).thenReturn(patient);
        when(patients.getDemographic(any(), any(Integer.class))).thenReturn(patient);
        server = JspRenderServer.builder(directory)
                .jsp("/WEB-INF/jsp/report/GenerateLetters.jsp", "/WEB-INF/jsp/report/ManageLetters.jsp")
                .controller(PatientLettersController.class, () -> new PatientLettersController(TEMPLATES,
                        mock(PatientLetterBatchService.class), ENVELOPES, security))
                .controller(PatientLetterTemplatesController.class, () -> new PatientLetterTemplatesController(TEMPLATES,
                        mock(PatientLetterPdfService.class)))
                .grantRole("doctor", "x", security)
                .bean(DemographicManager.class, patients)
                .bean(DemographicCustDao.class, mock(DemographicCustDao.class))
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    void keepTwoTemplates() {
        reset(TEMPLATES, ENVELOPES);
        ListedTemplate usable = new ListedTemplate(7, "999998", NAME, "Flu_Reminder.html", new Date(0), true);
        when(TEMPLATES.listUsable()).thenReturn(List.of(usable));
        when(TEMPLATES.list()).thenReturn(List.of(usable, new ListedTemplate(8, "101", "FAKE older", "older.jrxml", new Date(0), false)));
        when(TEMPLATES.placeholders()).thenReturn(List.of("clinic_name", "today"));
    }

    @Test
    void shouldOfferTheUsableTemplates_forThePatientsOfTheAddress() throws Exception {
        Document page = server.open(LETTERS).parameter("demo", "1").parameter("demo", "2").render(PatientLetterPagesJspIntegrationTest::signIn)
                .assertOk().document();

        Element form = page.selectFirst("form#listDemographic");
        assertThat(form.attr("action")).isEqualTo("/carlos/report/GenerateLetters");
        assertThat(form.select("select[name=reportLetter] option")).singleElement().satisfies(option -> {
            assertThat(option.attr("value")).isEqualTo("7");
            assertThat(option.text()).isEqualTo(NAME);
        });
        assertThat(form.select("input[name=demos][checked]").eachAttr("value")).containsExactly("1", "2");
        assertThat(page.select("a[href$=/report/ViewManageLetters]")).hasSize(1);
        assertThat(page.select("[role=alert]:not(#jsAlertBanner)")).isEmpty();
    }

    @Test
    void shouldSayThatThereIsNoTemplate_andStillOfferEnvelopes() throws Exception {
        when(TEMPLATES.listUsable()).thenReturn(List.of());

        Document page = server.open(LETTERS).parameter("demo", "1").render(PatientLetterPagesJspIntegrationTest::signIn).assertOk().document();

        assertThat(page.select("select[name=reportLetter], input[type=submit]")).isEmpty();
        assertThat(page.select("input[type=button][data-on-click=report.letters.generateEnvelopes]")).hasSize(1);
        assertThat(page.select("input[name=demos]")).hasSize(1);
    }

    @ParameterizedTest
    @CsvSource({"1,400,letterSelectionIncomplete", ",200,noPatientsSelected"})
    void shouldKeepThePatients_besideTheReasonWhyThereIsNoEnvelope(String patient, int status, String notice)
            throws Exception {
        var request = server.open("/report/GenerateEnvelopes");
        if (patient != null) {
            when(ENVELOPES.find(any(), any())).thenReturn(List.of(new Demographic()));
            request.parameter("demos", patient).parameter("demos", "2");
        }

        var answer = request.render(PatientLetterPagesJspIntegrationTest::signIn);

        assertThat(answer.status()).isEqualTo(status);
        assertThat(answer.document().select("[role=alert]:not(#jsAlertBanner)").eachAttr("id")).containsExactly(notice);
        assertThat(answer.document().select("input[name=demos]")).hasSize(patient == null ? 0 : 2);
    }

    @Test
    void shouldListEveryTemplate_withWhatCanBeDoneWithIt() throws Exception {
        Document page = server.open(LIBRARY).render(PatientLetterPagesJspIntegrationTest::signIn).assertOk().document();

        assertThat(page.select("tbody tr:has(form)")).hasSize(2);
        Element usable = page.select("tbody tr:has(form)").get(0);
        assertThat(usable.select("td").eachText().subList(0, 4)).containsExactly("7", "999998", NAME, "Flu_Reminder.html");
        assertThat(usable.select("a").eachAttr("href"))
                .containsExactly("/carlos/report/DownloadLetter?reportID=7", "/carlos/report/PreviewLetter?reportID=7");
        Element older = page.select("tbody tr:has(form)").get(1);
        assertThat(older.select("a").eachAttr("href")).containsExactly("/carlos/report/DownloadLetter?reportID=8");
        assertThat(older.select(".badge")).hasSize(1);
        assertThat(page.select("form[action$=/report/DeleteLetter] input[name=reportID]").eachAttr("value"))
                .containsExactly("7", "8");
        assertThat(page.select("a[href=/carlos/report/DownloadStarterLetter]")).hasSize(1);
        assertThat(page.select("#letterPlaceholderList code").eachText()).containsExactly("${clinic_name}", "${today}");
    }

    @Test
    void shouldShowWhatIsWrongWithATemplate_andKeepItsName() throws Exception {
        when(TEMPLATES.read(any())).thenThrow(
                new PatientLetterTemplateException(List.of(new Problem(Reason.UNSUPPORTED_ELEMENT, "script"))));

        var answer = upload("<script></script>");

        assertThat(answer.status()).isEqualTo(400);
        assertThat(answer.document().select("#letterUploadFailed li")).singleElement()
                .satisfies(problem -> assertThat(problem.text()).contains("script"));
        assertThat(answer.document().selectFirst("input[name=reportName]").attr("value")).isEqualTo(NAME);
        verify(TEMPLATES, never()).add(any(), any(), any(), any());
    }

    @Test
    void shouldAnswerWithTheLibrary_whenTheFileIsEmpty() throws Exception {
        var answer = upload("");

        assertThat(answer.status()).isEqualTo(400);
        assertThat(answer.document().select("#letterUploadFailed")).hasSize(1);
        assertThat(answer.document().select(".errorMessage")).isNotEmpty();
        assertThat(answer.document().select("tbody tr:has(form)")).hasSize(2);
        verify(TEMPLATES, never()).read(any());
    }

    @Test
    void shouldOpenThePageForLetters_afterATemplateIsStored() throws Exception {
        Document page = upload("<p>FAKE</p>").assertOk().document();

        assertThat(page.select("form#listDemographic select[name=reportLetter] option")).hasSize(1);
        verify(TEMPLATES).read("<p>FAKE</p>".getBytes(StandardCharsets.UTF_8));
        verify(TEMPLATES).add(any(), eq(NAME), eq("letter.html"), any());
    }

    /** The pages ask for the role of the session themselves. */
    private static void signIn(HttpServletRequest request) {
        request.getSession().setAttribute("userrole", "doctor");
        request.getSession().setAttribute("user", "999998");
    }

    private static JspRenderServer.RenderedPage upload(String content) throws Exception {
        return server.open("/report/ManageLetters").post().parameter("reportName", NAME)
                .file("reportFile", "letter.html", "text/html", content).render(PatientLetterPagesJspIntegrationTest::signIn);
    }
}
