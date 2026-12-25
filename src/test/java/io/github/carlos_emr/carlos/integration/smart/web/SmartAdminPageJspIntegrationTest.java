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
                new SmartSigningKeyDto("FAKE-key-<1>", "RS256", "2026-12-24 07:05", null))));

        assertThat(html.select("#smartSigningKeys tbody td").eachText())
                .startsWith("FAKE-key-<1>", "RS256", "2026-12-24 07:05");
        assertThat(html.select("#smartNoSigningKey")).isEmpty();
        assertThat(html.select("form[action$=/admin/smart/rotateKey] button").text())
                .isEqualTo(text(Locale.ENGLISH, "smart.admin.btn.rotateKey"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "fr", "es", "pl", "pt-BR"})
    @DisplayName("should offer to withdraw each key and say which one is in use")
    void shouldOfferToWithdrawKeys_withTheirState(String language) throws Exception {
        Locale locale = Locale.forLanguageTag(language);

        Document html = page(locale, request -> request.setAttribute("smartSigningKeys", List.of(
                new SmartSigningKeyDto("FAKE-key-<2>", "RS256", "2026-12-24 07:05", null),
                new SmartSigningKeyDto("FAKE-key-1", "ES384", "2026-11-01 09:00", "2026-12-24 08:10"))));

        assertThat(html.select("#smartSigningKeys form[method=post][action$=/admin/smart/withdrawKey] input[name=kid]")
                .eachAttr("value")).containsExactly("FAKE-key-<2>", "FAKE-key-1");
        assertThat(html.select("#smartSigningKeys tbody tr").get(0).text())
                .contains(text(locale, "smart.admin.key.inUse"));
        assertThat(html.select("#smartSigningKeys tbody tr").get(1).text())
                .contains("2026-12-24 08:10").doesNotContain(text(locale, "smart.admin.key.inUse"));
        assertThat(html.select("#smartSigningKeys form[data-confirm-action=revoke]").eachAttr("data-confirm-message"))
                .hasSize(2).containsOnly(text(locale, "smart.admin.confirm.withdrawKey"));
        assertThat(html.text()).doesNotContain("???");
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "fr", "es", "pl", "pt-BR"})
    @DisplayName("should offer to switch each application off or on again")
    void shouldOfferSwitch_forEachClient(String language) throws Exception {
        Locale locale = Locale.forLanguageTag(language);

        Document html = page(locale, request -> request.setAttribute("smartClients",
                List.of(client("FAKE-on", "FAKE <L'App>", true), client("FAKE-off", "FAKE Old App", false))));

        assertThat(html.select("form[method=post][action$=/admin/smart/setClientEnabled] input[name=clientId]")
                .eachAttr("value")).containsExactly("FAKE-on", "FAKE-off");
        assertThat(html.select("form[action$=/admin/smart/setClientEnabled] input[name=enabled]").eachAttr("value"))
                .containsExactly("false", "true");
        assertThat(html.select("form[action$=/admin/smart/setClientEnabled] button").eachText())
                .containsExactly(text(locale, "smart.admin.btn.switchOff"), text(locale, "smart.admin.btn.switchOn"));
        assertThat(html.select("form[data-confirm-action=revoke][action$=/admin/smart/setClientEnabled]")
                .eachAttr("data-confirm-message")).singleElement().asString().contains("FAKE <L'App>");
        assertThat(html.text()).contains(text(locale, "smart.admin.client.on"), text(locale, "smart.admin.client.off"))
                .doesNotContain("???");
    }

    @Test
    @DisplayName("should show no button that changes something to a user who may only read")
    void shouldShowNoButtons_forReadOnlyUser() throws Exception {
        Document html = page(Locale.ENGLISH, request -> {
            request.setAttribute("canWriteSmart", false);
            request.setAttribute("smartClients", List.of(client("FAKE-on", "FAKE App", true)));
            request.setAttribute("smartSigningKeys",
                    List.of(new SmartSigningKeyDto("FAKE-key", "RS256", "2026-12-24 07:05", null)));
        });

        assertThat(html.select("form, button")).isEmpty();
        assertThat(html.text()).contains(text(Locale.ENGLISH, "smart.admin.key.inUse"),
                text(Locale.ENGLISH, "smart.admin.client.on"));
    }

    private static SmartClient client(String clientId, String name, boolean enabled) {
        SmartClient client = new SmartClient();
        client.setClientId(clientId);
        client.setDisplayName(name);
        client.setAuthMethod(SmartClient.AUTH_PRIVATE_KEY_JWT);
        client.setAllowedScopes("launch");
        client.setEnabled(enabled);
        return client;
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
