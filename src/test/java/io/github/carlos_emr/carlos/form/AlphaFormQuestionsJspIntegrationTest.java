/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.form;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;

import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.form.web.ClinicalPartAFormPageAssembler;
import io.github.carlos_emr.carlos.form.web.FormPageRequest;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Texts of the antenatal psychosocial form (ALPHA) that belong to different places: the questions about the woman's
 * partner and about her parents, and prenatal education as a question and as a service on the list at the end. Each pair
 * once had one text, so that in every language one of the two places showed the text of the other.
 *
 * @since 2026-12-29
 */
@Tag("integration")
@Tag("form")
@DisplayName("Texts of the antenatal psychosocial form")
class AlphaFormQuestionsJspIntegrationTest {

    private static final String PAGE = "/WEB-INF/jsp/form/formalpha.jsp";

    @TempDir
    static Path directory;
    private static JspRenderServer server;
    private static ClinicalPartAFormPageAssembler assembler;

    @BeforeAll
    static void startServer() throws Exception {
        ClinicalFormService forms = mock(ClinicalFormService.class);
        when(forms.load(any(), any(), anyInt(), anyInt())).thenReturn(new Properties());
        assembler = new ClinicalPartAFormPageAssembler(forms, mock(DemographicDao.class), mock(ProviderDao.class));
        server = JspRenderServer.builder(directory).jsp(PAGE).grantRole("doctor", "x").start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', quoteCharacter = '"', textBlock = """
            en    | How would you describe your relationship with your partner?   | What was your parents' relationship like?
            fr-CA | Comment décririez-vous votre relation avec votre partenaire ? | Comment était la relation entre vos parents ?
            es    | ¿Cómo describiría su relación con su pareja?                  | ¿Cómo era la relación entre sus padres?
            pt-BR | Como você descreveria seu relacionamento com seu parceiro?    | Como era o relacionamento entre seus pais?
            pl    | Jak opisałaby Pani relację z partnerem?                       | Jak układały się relacje między Pani rodzicami?
            """)
    @DisplayName("should ask about the partner and about the parents, each in its place")
    void shouldAskAboutPartnerAndParents_inTheirOwnPlaces(String language, String partner, String parents) throws Exception {
        Document page = open(language);

        assertThat(questionsBeside(page, "coupleRelationship")).startsWith(partner).doesNotContain(parents);
        assertThat(questionsBeside(page, "abuse")).startsWith(parents).doesNotContain(partner);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', quoteCharacter = '"', textBlock = """
            en    | Prenatal education (refusal or quit) (CA)        | Prenatal education services
            fr-CA | Éducation prénatale (refus ou abandon)           | Services d'éducation prénatale
            es    | Educación prenatal (rechazada o abandonada)      | Servicios de educación prenatal
            pt-BR | Educação pré-natal (recusa ou desistência) (CA)  | Serviços de educação pré-natal
            pl    | Edukacja prenatalna (odmowa lub rezygnacja) (CA) | Usługi edukacji prenatalnej
            """)
    @DisplayName("should name prenatal education as a question and as a service, each in its place")
    void shouldNamePrenatalEducation_asQuestionAndAsService(String language, String question, String service) throws Exception {
        Document page = open(language);

        assertThat(page.selectFirst("textarea[name=prenatalEducation]").closest("tr").select("b").text()).isEqualTo(question);
        assertThat(page.selectFirst("input[name=prenatalEdu]").closest("td").nextElementSibling().text()).isEqualTo(service);
    }

    private static Document open(String language) throws Exception {
        Object pageModel = assembler.resolve(new FormPageRequest(
                new LoggedInInfo(), "formalpha", 101, 0, false, "/carlos",
                Locale.forLanguageTag(language), Map.of("provNo", "999998"), null, "doctor"))
                .orElseThrow().pageModel();
        return server.open(PAGE).header("Accept-Language", language)
                .parameter("demographic_no", "101").parameter("formId", "0").parameter("provNo", "999998")
                .render(request -> {
                    request.getSession().setAttribute("userrole", "doctor");
                    request.getSession().setAttribute("user", "999998");
                    request.setAttribute("page", pageModel);
                }).assertOk().document();
    }

    private static List<String> questionsBeside(Document page, String answer) {
        return page.selectFirst("textarea[name=" + answer + "]").closest("tr").select("li").eachText();
    }
}
