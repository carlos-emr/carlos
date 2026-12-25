/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.fax.action;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.eform.util.EFormRenderMessage;
import io.github.carlos_emr.carlos.test.mocks.MockInvocationReleaseExtension;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.stream.Collectors;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.parser.Parser;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The page a user gets when an eForm cannot be prepared for faxing. */
@Tag("integration")
@Tag("fax")
@DisplayName("eForm fax preparation error page")
@ExtendWith(MockInvocationReleaseExtension.class)
class EFormFaxErrorPageIntegrationTest {
    private static final String PAGE = "/WEB-INF/jsp/fax/EFormFaxError.jsp";

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        server = JspRenderServer.builder(directory).start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    /** Preparing a fax is a POST, which the eForm view answers with 405, so no result may lead there. */
    @Test
    @DisplayName("should lead a failed preparation to its own page and nothing to the eForm view")
    void shouldLeadToItsOwnPage_whenPreparationFails() throws Exception {
        Document struts = Jsoup.parse(
                Files.readString(Path.of("src/main/webapp/WEB-INF/classes/struts-provider.xml")), Parser.xmlParser());
        Map<String, String> results = struts.select("action[name=fax/faxAction] > result").stream()
                .collect(Collectors.toMap(result -> result.attr("name"), result -> result.text().trim()));

        assertThat(results).containsEntry("eFormError", PAGE);
        assertThat(results.values()).noneMatch(location -> location.startsWith("/eform/"));
    }

    @ParameterizedTest
    @CsvSource({"en, Your eForm has been saved. No fax has been sent.",
            "es, Se ha guardado el eForm. No se ha enviado ning\u00fan fax.",
            "fr, Votre eForm a \u00e9t\u00e9 enregistr\u00e9. Aucune t\u00e9l\u00e9copie n\u2019a \u00e9t\u00e9 envoy\u00e9e.",
            "pl, Formularz eForm zosta\u0142 zapisany. Nie wys\u0142ano faksu.",
            "pt-BR, Seu eForm foi salvo. Nenhum fax foi enviado."})
    @DisplayName("should say in the user's language that the eForm is saved and no fax was sent")
    void shouldSayWhatHappened_inTheUsersLanguage(String language, String saved) throws Exception {
        String[] message = new String[1];

        Document page = server.request(PAGE).header("Accept-Language", language).post().render(request -> {
            message[0] = EFormRenderMessage.FAX_NOT_PREPARED.text(request);
            request.setAttribute("errorMessage", message[0]);
        }).assertOk().document();

        assertThat(page.select("[role=alert]").text()).isEqualTo(message[0]).isNotBlank();
        assertThat(page.body().text()).contains(saved).doesNotContain("???");
        assertThat(page.title()).isNotBlank().doesNotContain("???");
        assertThat(page.select("html").attr("lang")).isEqualTo(language);
        assertThat(page.select("button")).hasSize(2).allMatch(button -> !button.text().isBlank());
    }

    @Test
    @DisplayName("should show the message as text")
    void shouldEncodeTheMessage_withMarkup() throws Exception {
        Document page = server.request(PAGE).post()
                .render(request -> request.setAttribute("errorMessage", "FAKE <img src=x>")).assertOk().document();

        assertThat(page.select("[role=alert]").text()).isEqualTo("FAKE <img src=x>");
        assertThat(page.select("img")).isEmpty();
    }
}
