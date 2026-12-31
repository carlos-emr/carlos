/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.form;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.form.engine.web.RemovedForms;
import io.github.carlos_emr.carlos.form.gate.ViewFormController;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The questionnaires of the rehabilitation study, at their addresses. */
@Tag("integration")
@Tag("form")
@DisplayName("Pages of the study questionnaires")
class StudyQuestionnairePageTest {

    private static final String PAGE = "/WEB-INF/jsp/form/formSF36.jsp";
    private static final String TEXT = "FAKE 18\" chair & <step> 'left' é";
    private static final RehabStudyFormType<?> SF36 = RehabStudyForms.forFormClass("SF36").orElseThrow();

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void start() throws Exception {
        RehabStudyFormService forms = mock(RehabStudyFormService.class);
        when(forms.load(any(), eq(SF36), eq(42), eq(0))).thenAnswer(call -> values("studyID", "N/A", "formCreated", "2026/01/02"));
        when(forms.load(any(), eq(SF36), eq(42), eq(7))).thenAnswer(call -> values("studyID", "FAKE-<7>", "formCreated", "2025/12/31",
                "Q1Ex", "checked='checked'", "Q1Cmt", TEXT, "Q12aMuch", "checked='checked'", "Q12aCmt", TEXT + "\nsecond line"));
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        when(rights.hasPrivilege(any(), any(), any(), eq(42))).thenReturn(true);
        when(rights.isAllowedAccessToPatientRecord(any(), any())).thenReturn(true);
        server = JspRenderServer.builder(directory)
                .jsp(PAGE)
                .grantRole("doctor", "x", rights)
                .bean(RehabStudyFormService.class, forms)
                .bean(RemovedForms.class, mock(RemovedForms.class))
                .controller(ViewFormController.class)
                .start();
    }

    @AfterAll
    static void stop() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    private static Properties values(String... pairs) {
        Properties values = new Properties();
        values.setProperty("demographic_no", "42");
        for (int i = 0; i < pairs.length; i += 2) {
            values.setProperty(pairs[i], pairs[i + 1]);
        }
        return values;
    }

    private static JspRenderServer.RenderedPage page(String formId, String view, String language) throws Exception {
        JspRenderServer.Request request = server.open("/form/formSF36").header("Accept-Language", language)
                .parameter("demographic_no", "42").parameter("formId", formId);
        if (view != null) {
            request.parameter("view", view);
        }
        return request.render(setup -> {
            setup.getSession().setAttribute("user", "999998");
            setup.getSession().setAttribute("userrole", "doctor");
            LoggedInInfo user = new LoggedInInfo();
            user.setLoggedInProvider(new Provider("999998"));
            LoggedInInfo.setLoggedInInfoIntoSession(setup.getSession(), user);
        });
    }

    @Test
    void shouldStartWithNoAnswer_forANewForm() throws Exception {
        Document page = page("0", null, "en").assertOk().document();

        assertThat(page.select("input[type=checkbox]")).hasSizeGreaterThan(150);
        assertThat(page.select("input[type=checkbox][checked]")).isEmpty();
        assertThat(page.select("form > input[type=hidden]").eachAttr("name"))
                .containsExactly("demographic_no", "formCreated", "form_class", "form_link", "formId", "submit");
        assertThat(page.select("form > input[type=hidden]").eachAttr("value"))
                .containsExactly("42", "2026/01/02", "SF36", "formSF36.jsp", "0", "exit");
        assertThat(page.select("input[name=studyID]").val()).isEqualTo("N/A");
    }

    @Test
    void shouldShowTheStoredAnswers_forASavedForm() throws Exception {
        Document page = page("7", null, "en").assertOk().document();

        assertThat(page.select("input[checked]").eachAttr("name")).containsExactly("Q1Ex", "Q12aMuch");
        assertThat(page.selectFirst("input[name=Q1Cmt]").val()).isEqualTo(TEXT);
        assertThat(page.selectFirst("textarea[name=Q12aCmt]").wholeText()).isEqualTo(TEXT + "\nsecond line");
        assertThat(page.select("input[name=studyID]").val()).isEqualTo("FAKE-<7>");
        assertThat(page.text()).contains("FAKE-<7>");
        assertThat(page.select("input[type=submit]")).hasSize(2);
    }

    @Test
    void shouldOfferNoSave_whenTheFormIsOnlyViewed() throws Exception {
        Document page = page("7", "1", "en").assertOk().document();

        assertThat(page.select("input[type=submit]")).isEmpty();
        assertThat(page.select("input[type=button]")).hasSize(2);
        assertThat(page("7", "0", "en").assertOk().document().select("input[type=submit]")).hasSize(2);
    }

    /** The script of the form finds a question by the names of its first and its last box. */
    @Test
    void shouldNameTheQuestions_inTheOrderOfTheirBoxes() throws Exception {
        Document page = page("7", null, "en").assertOk().document();
        List<String> names = page.select("form input, form textarea, form button").eachAttr("name");

        List<String> boxes = new ArrayList<>();
        for (JsonNode part : new ObjectMapper().readTree(page.selectFirst("form").attr("data-parts"))) {
            assertThat(names).contains(part.get("end").textValue());
            for (JsonNode question : part.get("answers")) {
                boxes.addAll(names.subList(names.indexOf(question.get(0).textValue()), names.indexOf(question.get(1).textValue()) + 1));
            }
        }
        assertThat(boxes).isEqualTo(page.select("input[type=checkbox]").eachAttr("name")).doesNotHaveDuplicates();
    }

    @Test
    void shouldGiveEachFieldTheTextsThatStandBesideIt_forAScreenReader() throws Exception {
        Document page = page("7", null, "en").assertOk().document();

        assertThat(page.select("input[type=checkbox], input[type=text], textarea")).allSatisfy(field ->
                assertThat(field.attr("aria-labelledby").split(" ")).allSatisfy(id -> assertThat(page.getElementById(id).text()).isNotBlank()));
        assertThat(page.getElementById("q3-yesLimitedALot").tagName()).isEqualTo("th");
        assertThat(page.selectFirst("input[name=Q3bYesLot]").attr("aria-labelledby")).isEqualTo("q3b q3-yesLimitedALot");
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "es", "fr", "pl", "pt-BR"})
    void shouldShowAllTexts_inTheLanguageOfTheUser(String language) throws Exception {
        assertThat(page("0", null, language).assertOk().body()).doesNotContain("???");
    }
}
