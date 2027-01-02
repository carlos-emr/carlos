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
import java.util.Map;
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

    @ParameterizedTest
    @ValueSource(strings = {"en", "fr", "es", "pl", "pt-BR"})
    @DisplayName("should offer to revoke the grants of each application and say when a save does that")
    void shouldOfferToRevoke_forEachClient(String language) throws Exception {
        Locale locale = Locale.forLanguageTag(language);

        Document html = page(locale, request -> request.setAttribute("smartClients",
                List.of(client("FAKE-on", "FAKE <L'App>", true), client("FAKE-off", "FAKE Old App", false))));

        String forms = "form[method=post][action$=/admin/smart/revokeGrantsOfClient][data-confirm-action=revoke]";
        assertThat(html.select(forms + " input[name=targetClientId]").eachAttr("value")).containsExactly("FAKE-on", "FAKE-off");
        assertThat(html.select(forms).eachAttr("data-confirm-message")).hasSize(2)
                .first().asString().contains("FAKE <L'App>").doesNotContain("{0}");
        assertThat(html.select(forms + " button").eachText()).containsOnly(text(locale, "smart.admin.btn.revokeClient"));
        assertThat(html.select("#smartChangeNotice").text()).isEqualTo(text(locale, "smart.admin.register.changeNotice"));
        assertThat(html.text()).doesNotContain("???");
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

    @ParameterizedTest
    @ValueSource(strings = {"en", "fr", "es", "pl", "pt-BR"})
    @DisplayName("should show the reason beside a refused entry and keep the others")
    void shouldShowReasonBesideField_whenEntryIsRefused(String language) throws Exception {
        Locale locale = Locale.forLanguageTag(language);
        Map<String, String> reasons = Map.of("clientId", "smart.admin.error.clientId",
                "displayName", "smart.admin.error.displayName", "authMethod", "smart.admin.error.authMethod",
                "clientSecret", "smart.admin.error.clientSecret", "jwksUri", "ereferral.admin.error.address",
                "jwksJson", "smart.admin.error.privateKey", "redirectUris", "smart.admin.error.redirectUris",
                "allowedScopes", "smart.admin.error.scopes");

        for (Map.Entry<String, String> reason : reasons.entrySet()) {
            Document html = page(locale, request -> {
                request.setAttribute("smartClientErrors", Map.of(reason.getKey(), reason.getValue()));
                request.setAttribute("smartClientEntries", Map.of("clientId", "FAKE <\"id\">",
                        "displayName", "FAKE App", "authMethod", "client_secret_basic",
                        "jwksUri", "https://partner.example.test/jwks",
                        "redirectUris", "https://partner.example.test/a\nhttps://partner.example.test/b",
                        "allowedScopes", "launch openid"));
            });

            assertThat(html.select(".alert-danger[role=alert]").text()).isEqualTo(text(locale, "smart.admin.error.notSaved"));
            assertThat(html.select(".is-invalid").eachAttr("name")).containsExactly(reason.getKey());
            assertThat(html.select("#" + reason.getKey() + "Error").text()).isEqualTo(text(locale, reason.getValue()));
            assertThat(html.select("[name=" + reason.getKey() + "]").attr("aria-describedby"))
                    .contains(reason.getKey() + "Error");
            assertThat(html.select("#clientId").val()).isEqualTo("FAKE <\"id\">");
            assertThat(html.select("#displayName").val()).isEqualTo("FAKE App");
            assertThat(html.select("#authMethod option[selected]").val()).isEqualTo("client_secret_basic");
            assertThat(html.select("#jwksUri").val()).isEqualTo("https://partner.example.test/jwks");
            assertThat(html.select("#redirectUris").first().wholeText())
                    .isEqualTo("https://partner.example.test/a\nhttps://partner.example.test/b");
            assertThat(html.select("#allowedScopes").val()).isEqualTo("launch openid");
            assertThat(html.select("#clientSecret").val()).isEmpty();
            assertThat(html.select("#jwksJson").first().wholeText()).isEmpty();
            assertThat(html.text()).doesNotContain("???");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "fr", "es", "pl", "pt-BR"})
    @DisplayName("should say beside the registration which application a chart can open")
    void shouldNameTheOnlyLaunchableApp_forNewClient(String language) throws Exception {
        Locale locale = Locale.forLanguageTag(language);

        Document html = page(locale, request -> { });

        // The note names the setting by the words of its label, which ends with "(HTTPS)".
        String setting = text(locale, "ereferral.admin.label.otnhubLaunchUrl").replace(" (HTTPS)", "");
        assertThat(html.select("form[action$=/admin/smart/saveClient] #smartLaunchNote").text())
                .isEqualTo(text(locale, "smart.admin.register.launchNote"))
                .contains(setting, text(locale, "ereferral.admin.settings.title"));
        assertThat(html.text()).doesNotContain("???");
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "fr", "es", "pl", "pt-BR"})
    @DisplayName("should ask before all grants are revoked")
    void shouldAskFirst_forRevokingAllGrants(String language) throws Exception {
        Locale locale = Locale.forLanguageTag(language);

        Document html = page(locale, request -> { });

        assertThat(html.select("form[method=post][data-confirm-action=revoke][action$=/admin/smart/revokeGrantsFromOneId]")
                .eachAttr("data-confirm-message")).containsExactly(text(locale, "smart.admin.confirm.revokeGrants"));
        assertThat(html.select("form[method=post][data-confirm-action=revoke][action$=/admin/smart/revokeGrantsAll]")
                .eachAttr("data-confirm-message")).containsExactly(text(locale, "smart.admin.btn.revokeGrants") + "?");
        assertThat(html.select("form[method=post][data-confirm-action=revoke][action$=/admin/smart/revokeGrantsOfProvider]")
                .eachAttr("data-confirm-message")).containsExactly(text(locale, "smart.admin.btn.revokeProviderGrants") + "?");
        assertThat(html.select("script[src*=/js/integration/ereferral-ui.js]")).hasSize(1);
        assertThat(html.select("[role=status]")).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "fr", "es", "pl", "pt-BR"})
    @DisplayName("should say what the last button did")
    void shouldShowOutcome_afterEachButton(String language) throws Exception {
        Locale locale = Locale.forLanguageTag(language);

        for (String outcome : List.of("saved", "rotated", "withdrawn")) {
            Document html = page(locale, request -> request.setAttribute("smartOutcome", "smart.admin.done." + outcome));

            assertThat(html.select(".alert-success[role=status]").text())
                    .isEqualTo(text(locale, "smart.admin.done." + outcome));
        }
        Document revoked = page(locale, request -> {
            request.setAttribute("smartOutcome", "smart.admin.done.revoked");
            request.setAttribute("smartOutcomeCount", 7);
        });
        assertThat(revoked.select(".alert-success[role=status]").text())
                .isEqualTo(text(locale, "smart.admin.done.revoked").replace("{0}", "7")).contains("7");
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
