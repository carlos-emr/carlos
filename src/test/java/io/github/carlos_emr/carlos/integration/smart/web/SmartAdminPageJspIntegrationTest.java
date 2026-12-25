/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.smart.web;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.integration.smart.model.SmartClient;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Renders the SMART administration page as Tomcat's Jasper compiles it.
 *
 * @since 2026-12-24
 */
@DisplayName("SMART administration page")
@Tag("integration")
class SmartAdminPageJspIntegrationTest {

    private static final String PAGE = "/WEB-INF/jsp/integration/smart/adminClients.jsp";

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        server = JspRenderServer.builder(directory).jsp(PAGE).start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "fr", "es", "pl", "pt-BR"})
    @DisplayName("should offer the signature type every application accepts first")
    void shouldOfferRs256First_forNewSigningKey(String language) throws Exception {
        Locale locale = Locale.forLanguageTag(language);

        Document html = page(locale, request -> { });

        assertThat(html.select("form[action$=/admin/smart/rotateKey] select[name=algorithm] option").eachAttr("value"))
                .containsExactly("RS256", "RS384", "ES384");
        assertThat(html.select("select[name=algorithm] option[selected]")).isEmpty();
        assertThat(html.select("label[for=keyAlgorithm]").text()).isEqualTo(text(locale, "smart.admin.label.keyAlgorithm"));
        assertThat(html.select("form[action$=/admin/smart/rotateKey] button").text()).doesNotContain("ES384");
        assertThat(html.text()).doesNotContain("???");
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "fr", "es", "pl", "pt-BR"})
    @DisplayName("should say that applications cannot sign clinicians in while there is no key")
    void shouldWarn_whenNoSigningKeyExists(String language) throws Exception {
        Locale locale = Locale.forLanguageTag(language);

        Document without = page(locale, request -> request.setAttribute("smartSigningKeys", List.of()));

        assertThat(without.select("#smartNoSigningKey.alert-warning").text())
                .isEqualTo(text(locale, "smart.admin.key.none"));
        assertThat(without.select("form[action$=/admin/smart/rotateKey] button").text())
                .isEqualTo(text(locale, "smart.admin.btn.createKey"));
        assertThat(without.text()).doesNotContain("???");
    }

    @Test
    @DisplayName("should show the key in use, its signature type and when it was created")
    void shouldShowKeyInUse_withTypeAndDate() throws Exception {
        Document html = page(Locale.ENGLISH, request -> request.setAttribute("smartSigningKeys", List.of(
                new SmartSigningKeyDto("FAKE-key-<1>", "RS256", "2026-12-24 07:05"))));

        assertThat(html.select("#smartSigningKeys tbody td").eachText())
                .startsWith("FAKE-key-<1>", "RS256", "2026-12-24 07:05");
        assertThat(html.select("#smartNoSigningKey")).isEmpty();
        assertThat(html.select("form[action$=/admin/smart/rotateKey] button").text())
                .isEqualTo(text(Locale.ENGLISH, "smart.admin.btn.rotateKey"));
    }

    private static Document page(Locale locale, JspRenderServer.RequestSetup setup) throws Exception {
        return server.render(PAGE, (HttpServletRequest request) -> {
            request.setAttribute("smartAdminLocale", locale);
            request.setAttribute("smartClients", List.<SmartClient>of());
            request.setAttribute("canWriteSmart", true);
            setup.prepare(request);
        }).assertOk().document();
    }

    private static String text(Locale locale, String key) {
        return ResourceBundle.getBundle("oscarResources", locale).getString(key);
    }
}
