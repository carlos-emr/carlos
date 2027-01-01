/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.provider.web;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.test.mocks.MockInvocationReleaseExtension;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.nio.file.Path;
import java.util.List;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;

/** Renders the Lab Macro Preferences page with what a refused save leaves on the request. */
@Tag("integration")
@Tag("lab")
@DisplayName("Lab macro preferences page")
@ExtendWith(MockInvocationReleaseExtension.class)
class LabMacroPrefsJspIntegrationTest {
    private static final String PAGE = "/WEB-INF/jsp/provider/setLabMacroPrefs.jsp";
    private static final String STORED = "[{\"name\":\"FAKE stored\"}]";
    private static final String SUBMITTED =
            "[{\"name\":\"FAKE stored\"},{\"name\":\"FAKE <new>\",\"acknowledge\":{\"comment\":\"FAKE comment\"}}]";

    @TempDir
    static Path directory;
    private static JspRenderServer server;
    private static final UserPropertyDAO PROPERTIES = mock(UserPropertyDAO.class);

    @BeforeAll
    static void startServer() throws Exception {
        ProviderDao providers = mock(ProviderDao.class);
        when(providers.getActiveProviders()).thenReturn(List.of());
        server = JspRenderServer.builder(directory)
                .jsp(PAGE)
                .bean(ProviderDao.class, providers)
                .bean(UserPropertyDAO.class, PROPERTIES)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    void storeMacros() {
        store(STORED);
    }

    private static void store(String json) {
        UserProperty property = new UserProperty();
        property.setValue(json);
        reset(PROPERTIES);
        when(PROPERTIES.getProp("999998", UserProperty.LAB_MACRO_JSON)).thenReturn(property);
    }

    private static Document render(String language, String status, String submitted) throws Exception {
        ProviderDao providers = mock(ProviderDao.class);
        when(providers.getActiveProviders()).thenReturn(List.of());
        LabMacroPrefsViewModelAssembler assembler = new LabMacroPrefsViewModelAssembler(providers, PROPERTIES);
        Integer length = status != null ? 4120 : null;
        Integer maxLength = status != null ? 4000 : null;
        LabMacroPrefsViewModel pageModel = assembler.assemble("999998", status, submitted, length, maxLength);
        return server.request(PAGE).header("Accept-Language", language).render(request -> {
            request.getSession().setAttribute("user", "999998");
            request.setAttribute("page", pageModel);
        }).assertOk().document();
    }

    private static boolean rawEditorShown(Document page) {
        return page.getElementById("raw").attr("style").contains("display:block");
    }

    @Test
    @DisplayName("macros refused for their length are back in the form, nothing is reported as saved")
    void shouldKeepSubmittedMacrosInTheForm_whenTheyWereTooLong() throws Exception {
        Document page = render("en", "tooLong", SUBMITTED);

        assertThat(page.select(".alert-success")).isEmpty();
        assertThat(page.select(".alert-danger").text()).contains("not saved").contains("4120").contains("4000");
        assertThat(page.getElementById("name_0").val()).isEqualTo("FAKE stored");
        assertThat(page.getElementById("name_1").val()).isEqualTo("FAKE <new>");
        assertThat(page.getElementById("comment_1").val()).isEqualTo("FAKE comment");
        assertThat(page.getElementById("macroJSON").val()).isEqualTo(SUBMITTED);
        assertThat(rawEditorShown(page)).as("the form rows are what the next save sends").isFalse();
    }

    @ParameterizedTest
    @CsvSource({"es, caracteres", "fr, caract\u00e8res", "pl, znak\u00f3w", "pt-BR, caracteres"})
    @DisplayName("the refusal is translated and names both lengths")
    void shouldNameBothLengths_inEveryLanguage(String language, String characters) throws Exception {
        String alert = render(language, "tooLong", SUBMITTED).select(".alert-danger").text();

        assertThat(alert).contains("4120").contains("4000").contains(characters)
                .doesNotContain("{0}").doesNotContain("''").doesNotContain("???");
    }

    @Test
    @DisplayName("too long JSON that is not a list of macros goes to the raw editor")
    void shouldOpenTheRawEditor_whenTooLongJsonIsNotAList() throws Exception {
        Document page = render("en", "tooLong", "{\"name\":\"FAKE\"}");

        assertThat(page.getElementById("name_0")).isNull();
        assertThat(rawEditorShown(page)).isTrue();
        assertThat(page.getElementById("macroJSON").val()).isEqualTo("{\"name\":\"FAKE\"}");
    }

    @Test
    @DisplayName("stored macros that were cut are opened in the raw editor, where a save does not replace them")
    void shouldOpenTheRawEditor_whenStoredMacrosAreCut() throws Exception {
        store("[{\"name\":\"FAKE stored\"},{\"na");

        Document page = render("en", null, null);

        assertThat(page.select(".alert-danger").text()).contains("invalid data");
        assertThat(rawEditorShown(page)).isTrue();
        assertThat(page.getElementById("macroJSON").val()).isEqualTo("[{\"name\":\"FAKE stored\"},{\"na");
    }

    @Test
    @DisplayName("readable stored macros are shown in the form with the raw editor closed")
    void shouldShowStoredMacros_withTheRawEditorClosed() throws Exception {
        Document page = render("en", null, null);

        assertThat(page.getElementById("name_0").val()).isEqualTo("FAKE stored");
        assertThat(page.select(".alert")).isEmpty();
        assertThat(rawEditorShown(page)).isFalse();
    }
}
