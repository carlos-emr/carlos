/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.oneid.web;

import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.JWKSet;
import io.github.carlos_emr.carlos.integration.oneid.audit.OneIdSecurityAuditService;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdDeploymentTrustRoots;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdEnvironment;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdJweMode;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdProfileStatus;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfileValidator;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdSchemaReadinessVerifier;
import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdEnvelopeCipher;
import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdKeyring;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdAccountLinkDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdBrowserGrantDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdProfileConfigDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdTokenCleanupQueueDao;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdKeyFileFixture;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdKeystoreAccess;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileConfigService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader.ProfileSecrets;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdRateLimiter;
import io.github.carlos_emr.carlos.test.mocks.MockInvocationReleaseExtension;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import org.apache.commons.lang3.ArrayUtils;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.FormElement;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.providerOf;
import static io.github.carlos_emr.carlos.test.support.ControllerFactory.registeredProvider;

/**
 * The ONE ID settings page with its real action and service: the page is rendered, its form is filled in
 * and posted as a browser posts it, and the answer is rendered again. FAKE data only.
 */
@Tag("integration")
@Tag("oneid")
@DisplayName("ONE ID settings page: what the administrator sees, types and saves")
@ExtendWith(MockInvocationReleaseExtension.class)
class OneIdSettingsPageIntegrationTest {

    private static final String PAGE = "/WEB-INF/jsp/admin/oneid/settings.jsp";
    private static final String DEPLOY_ID = "fake-clinic";
    private static final List<String> LANGUAGES = List.of("en", "fr", "es", "pl", "pt-BR");

    @TempDir
    private static Path directory;
    private static JspRenderServer server;

    private final OneIdProfileConfigDao configDao = mock(OneIdProfileConfigDao.class);
    private final OneIdProfileConfig stored = new OneIdProfileConfig();
    private final List<String> audited = new ArrayList<>();
    private final OneIdBrowserGrantDao grantDao = mock(OneIdBrowserGrantDao.class);
    private OneIdDeploymentTrustRoots trustRoots;
    private OneIdKeystoreAccess keystoreAccess;
    private OneIdProfileRuntimeLoader loader;
    private OneIdProfileConfigService service;
    private String language = "en";

    @BeforeAll
    static void start() throws Exception {
        OneIdKeyFileFixture.addKey(directory.resolve("keys.p12"), "new key", "-validity", "400");
        OneIdKeyFileFixture.addKey(directory.resolve("keys.p12"), "old-key", "-validity", "12");
        OneIdKeyFileFixture.addExpiredKey(directory.resolve("keys.p12"), "oldest-key");
        server = JspRenderServer.builder(directory).jsp(PAGE).start();
    }

    @AfterAll
    static void stop() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    void setUp() {
        trustRoots = new OneIdDeploymentTrustRoots(
                DEPLOY_ID, OneIdDeploymentTrustRoots.DEFAULT_OIDC_ORIGINS,
                OneIdDeploymentTrustRoots.DEFAULT_GATEWAY_ORIGINS, directory, null, null,
                "https://emr.example/carlos", true);
        loader = loaderWithKey((byte) 7);
        OneIdSchemaReadinessVerifier schema = mock(OneIdSchemaReadinessVerifier.class);
        when(schema.verify()).thenReturn(new OneIdSchemaReadinessVerifier.ReadinessReport(true, List.of()));
        keystoreAccess = new OneIdKeystoreAccess(trustRoots, Clock.systemUTC());
        service = new OneIdProfileConfigService(
                configDao, grantDao, mock(OneIdTokenCleanupQueueDao.class),
                mock(OneIdAccountLinkDao.class), loader, new OneIdRegistrationProfileValidator(), schema,
                keystoreAccess, mock(OneIdSecurityAuditService.class),
                (provider, action, content, id, ip, data) -> audited.add(id + ": " + data), Clock.systemUTC());
        stored.setDeploymentIdFromString(DEPLOY_ID);
        stored.setProfileStatus(OneIdProfileStatus.DRAFT.name());
        stored.setConfigVersion(1L);
        when(configDao.findByDeploymentId(any())).thenReturn(Optional.of(stored));
        when(configDao.findByDeploymentIdForUpdate(any())).thenReturn(Optional.of(stored));
        store(OneIdRegistrationProfile.defaultDraft(DEPLOY_ID, OneIdEnvironment.PST), ProfileSecrets.EMPTY);
    }

    @Test
    @DisplayName("should say in every language which passphrases are not stored any more after the key was lost")
    void shouldNameThePassphrasesLeftBlank_afterTheEncryptionKeyWasLost() throws Exception {
        List<String> texts = new ArrayList<>();
        for (String each : LANGUAGES) {
            language = each;
            stored.setEncryptedSecretsJson(loaderWithKey((byte) 9).encryptSecrets(DEPLOY_ID,
                    new ProfileSecrets("FAKE-old", null, null, null, null, "FAKE-old", "FAKE-old")));

            Document refused = save(open(), Map.of());
            assertThat(refused.select(".alert-success, .alert-warning[role=alert]")).as(each).isEmpty();
            assertThat(refused.select(".alert-danger li")).as(each).hasSize(1);

            Document saved = save(refused, Map.of("signingKeystorePassword", "FAKE-new"));
            assertThat(saved.select(".alert-success")).as(each).hasSize(1);
            assertThat(saved.select(".alert-danger")).as(each).isEmpty();
            List<String> notice = saved.select(".alert-warning[role=alert] li").eachText();
            assertThat(notice).as(each).hasSize(5);
            assertThat(notice.subList(2, 5)).as(each).containsExactly(
                    label(saved, "gatewayClientSecret"), label(saved, "gatewayMtlsKeystorePassword"),
                    label(saved, "decryptionKeystorePassword"));
            assertThat(saved.text() + refused.text()).as(each).doesNotContain("???");
            texts.add(notice.get(0));
            assertThat(loader.decryptDraftSecrets(stored).signingKeystorePassword()).isEqualTo("FAKE-new");
        }
        assertThat(texts).as("one translation for each language").doesNotHaveDuplicates();
    }

    @Test
    @DisplayName("should let the administrator remove the saved gateway credential, and offer it only while one is saved")
    void shouldRemoveTheGatewayCredential_whenTheBoxIsTicked() throws Exception {
        List<String> texts = new ArrayList<>();
        for (String each : LANGUAGES) {
            language = each;
            store(OneIdRegistrationProfile.defaultDraft(DEPLOY_ID, OneIdEnvironment.PST),
                    new ProfileSecrets("FAKE-sign", null, null, null, null, "FAKE-mtls", "FAKE-secret"));

            Document kept = save(open(), Map.of("clientId", "FAKE-client"));
            assertThat(loader.decryptDraftSecrets(stored).gatewayClientSecret()).isEqualTo("FAKE-secret");
            texts.add(label(kept, "removeGatewayClientSecret") + kept.selectFirst("#gatewayClientSecretHelp").text());

            Document removed = save(kept, Map.of("removeGatewayClientSecret", "true"));
            assertThat(removed.select(".alert-success")).as(each).hasSize(1);
            assertThat(loader.decryptDraftSecrets(stored)).isEqualTo(
                    new ProfileSecrets("FAKE-sign", null, null, null, null, "FAKE-mtls", null));
            assertThat(removed.select("#removeGatewayClientSecret")).as(each).isEmpty();
            assertThat(removed.selectFirst("#gatewayClientSecret").attr("placeholder")).as(each).isEmpty();
            assertThat(removed.text() + kept.text()).as(each).doesNotContain("???");
        }
        assertThat(texts).as("one translation for each language").doesNotHaveDuplicates();
        assertThat(audited).contains("gatewayClientSecret: removed, the value is not recorded");
    }

    @Test
    @DisplayName("should offer the published gateway address, store what is typed in its plain form and refuse a path")
    void shouldStoreThePlainGatewayAddress_whenItIsTypedWithAHarmlessDifference() throws Exception {
        Document page = open();
        assertThat(page.selectFirst("#gatewayBaseOrigin").val()).isEqualTo("https://provider.pst.ontariohealth.ca");

        page = save(page, Map.of("gatewayBaseOrigin", " https://Gateway.FAKE.example:443/ "));
        assertThat(page.selectFirst("#gatewayBaseOrigin").val()).isEqualTo("https://gateway.fake.example");
        assertThat(draft().getAllowedCoAudiences()).containsExactly("https://gateway.fake.example");

        page = save(page, Map.of("gatewayBaseOrigin", "https://provider.pst.ontariohealth.ca/fhir"));
        List<String> texts = new ArrayList<>();
        for (String each : LANGUAGES) {
            language = each;
            Document refused = submit(page, "Validate", Map.of("validateGateway", "true"));
            assertThat(refused.text()).as(each).doesNotContain("???");
            texts.add(refused.select(".alert-danger li").eachText().stream()
                    .filter(text -> text.contains("https://provider.ontariohealth.ca")).findFirst().orElse(null));
        }
        assertThat(texts).doesNotContainNull().doesNotHaveDuplicates();
    }

    @Test
    @DisplayName("should store the limits, the logout notices and the trusted sign-in levels, show them again and let them be taken back")
    void shouldStoreTheLimitsAndSignInLevels_whenTheyAreTyped() throws Exception {
        Document page = open();
        assertThat(page.selectFirst("#maxIdleSeconds").val()).isEqualTo("900");
        assertThat(page.selectFirst("#maxGrantLifetimeSeconds").val()).isEqualTo("3600");
        assertThat(page.selectFirst("#gatewayReadTimeoutSeconds").val()).isEqualTo("60");

        page = save(page, Map.of("maxIdleSeconds", "600", "maxGrantLifetimeSeconds", " 1800 ",
                "gatewayReadTimeoutSeconds", "30", "inboundBackchannelLogoutEnabled", "true",
                "authTimeTrusted", "true", "permittedAcrValues", "urn:fake:acr:2  urn:fake:acr:3 urn:fake:acr:2",
                "permittedAmrValues", "otp"));
        // Saved once more as the page shows it: nothing may change.
        page = save(page, Map.of());
        assertThat(draft().getMaxIdleSeconds()).isEqualTo(600);
        assertThat(draft().getMaxGrantLifetimeSeconds()).isEqualTo(1800);
        assertThat(draft().getGatewayReadTimeoutSeconds()).isEqualTo(30);
        assertThat(draft().isInboundBackchannelLogoutEnabled()).isTrue();
        assertThat(draft().isAuthTimeTrusted()).isTrue();
        assertThat(draft().getPermittedAcrValues()).containsExactly("urn:fake:acr:2", "urn:fake:acr:3");
        assertThat(draft().getPermittedAmrValues()).containsExactly("otp");

        save(page, Map.of("inboundBackchannelLogoutEnabled", "", "authTimeTrusted", "",
                "permittedAcrValues", "", "permittedAmrValues", " "));
        assertThat(draft().isInboundBackchannelLogoutEnabled()).isFalse();
        assertThat(draft().isAuthTimeTrusted()).isFalse();
        assertThat(draft().getPermittedAcrValues()).isEmpty();
        assertThat(draft().getPermittedAmrValues()).isEmpty();
        assertThat(draft().getMaxIdleSeconds()).isEqualTo(600);
    }

    @Test
    @DisplayName("should name the limits that hold no number, save nothing, and refuse limits that are out of range")
    void shouldNameTheLimits_whenTheyCannotBeUsed() throws Exception {
        List<String> texts = new ArrayList<>();
        for (String each : LANGUAGES) {
            language = each;
            store(OneIdRegistrationProfile.defaultDraft(DEPLOY_ID, OneIdEnvironment.PST), ProfileSecrets.EMPTY);

            Document refused = save(open(), Map.of("clientId", "FAKE-client",
                    "maxIdleSeconds", "15 min", "gatewayReadTimeoutSeconds", "99999999999"));
            List<String> errors = refused.select(".alert-danger li").eachText();
            assertThat(errors).as(each).hasSize(3);
            assertThat(errors.subList(1, 3)).as(each).containsExactly(
                    label(refused, "maxIdleSeconds"), label(refused, "gatewayReadTimeoutSeconds"));
            assertThat(draft().getClientId()).as(each).isNull();

            Document saved = save(open(), Map.of("maxIdleSeconds", "15", "gatewayReadTimeoutSeconds", "90"));
            Document outOfRange = submit(saved, "Validate", Map.of("validateGateway", "true"));
            List<String> limits = outOfRange.select(".alert-danger li").eachText().stream()
                    .filter(text -> text.contains("300") || text.contains("65")).toList();
            assertThat(limits).as(each).hasSize(2);
            assertThat(refused.text() + outOfRange.text()).as(each).doesNotContain("???");
            texts.addAll(errors);
            texts.addAll(limits);
        }
        assertThat(texts).as("one translation for each language").doesNotHaveDuplicates();
    }

    @Test
    @DisplayName("should keep the former signing key published through a key change, and withdraw a stolen one at once")
    void shouldPublishTheFormerKey_untilItIsWithdrawn() throws Exception {
        store(completeDraft(), ProfileSecrets.EMPTY);
        Document page = save(open(), Map.of("signingKeystorePath", "keys.p12", "activeSigningKeyAlias", "old-key",
                "signingKeystorePassword", OneIdKeyFileFixture.STORE_PASSWORD));
        activate(page);
        assertThat(publishedKeys()).containsExactly("old-key");

        page = save(open(), Map.of("activeSigningKeyAlias", "new key", "previousPublicKeyAliases", " old-key \r\n\r\nold-key"));
        assertThat(page.selectFirst("#previousPublicKeyAliases").val()).isEqualTo("old-key");
        activate(page);
        assertThat(publishedKeys()).containsExactly("new key", "old-key");
        long generation = stored.getProfileGeneration();
        clearInvocations(grantDao);

        Document unconfirmed = submit(open(), "WithdrawKey", Map.of("withdrawKeyAlias", "old-key"));
        assertThat(unconfirmed.select(".alert-danger li")).hasSize(1);
        assertThat(publishedKeys()).containsExactly("new key", "old-key");
        verifyNoInteractions(grantDao);

        Document withdrawn = submit(unconfirmed, "WithdrawKey",
                Map.of("withdrawKeyAlias", "old-key", "confirmWithdrawKey", "true"));
        assertThat(withdrawn.select(".alert-success")).hasSize(1);
        assertThat(withdrawn.select(".alert-danger, .alert-warning[role=alert]")).isEmpty();
        assertThat(publishedKeys()).containsExactly("new key");
        assertThat(withdrawn.selectFirst("#previousPublicKeyAliases").val()).as("nor in the draft").isEmpty();
        assertThat(withdrawn.select("#withdrawKeyAlias option").eachText()).containsExactly("new key");
        assertThat(stored.getProfileGeneration()).isEqualTo(generation + 1);
        verify(grantDao).clearAccessTokensByDeployment(any(), any());
        verify(grantDao).revokeAllNonRevokedByDeployment(any(), any());
        assertThat(audited).contains("previousPublicKeyAliases: [\"old-key\"] -> []");

        Document lastOne = submit(withdrawn, "WithdrawKey",
                Map.of("withdrawKeyAlias", "new key", "confirmWithdrawKey", "true"));
        assertThat(lastOne.select(".alert-success")).hasSize(1);
        assertThat(lastOne.select(".alert-warning[role=alert] li")).as("another key is needed").hasSize(1);
        assertThat(publishedKeys()).isEmpty();
        assertThat(lastOne.selectFirst("#activeSigningKeyAlias").val()).isEmpty();
        assertThat(lastOne.select("#withdrawKeyAlias")).isEmpty();
    }

    @Test
    @DisplayName("should list the days left on every certificate, and say in every language what cannot be used")
    void shouldListTheDaysLeft_forEveryKey() throws Exception {
        List<String> texts = new ArrayList<>();
        for (String each : LANGUAGES) {
            language = each;
            store(completeDraft(), ProfileSecrets.EMPTY);
            Document page = save(open(), Map.of("signingKeystorePath", "keys.p12", "activeSigningKeyAlias", "new key",
                    "signingKeystorePassword", OneIdKeyFileFixture.STORE_PASSWORD,
                    "previousPublicKeyAliases", "old-key\noldest-key",
                    "gatewayMtlsKeystorePath", "keys.p12", "gatewayMtlsKeyAlias", "no-such-key",
                    "gatewayMtlsKeystorePassword", OneIdKeyFileFixture.STORE_PASSWORD));
            assertThat(page.select(".alert-success")).as(each).hasSize(1);

            List<Element> rows = page.select("#oneIdKeys tbody tr");
            assertThat(rows).as(each).extracting(row -> row.child(1).text())
                    .containsExactly("new key", "old-key", "oldest-key", "no-such-key");
            assertThat(Integer.parseInt(rows.get(0).child(2).text())).as(each).isBetween(398, 400);
            assertThat(Integer.parseInt(rows.get(1).child(2).text())).as(each).isBetween(10, 12);
            assertThat(rows).as(each).extracting(row -> row.hasClass("table-warning"))
                    .containsExactly(false, true, true, true);
            assertThat(page.text()).as(each).doesNotContain("???");
            texts.add(page.select("#oneIdKeys th").text());
            texts.add(rows.get(2).child(2).text());
            texts.add(rows.get(3).child(2).text());
            texts.add(rows.get(0).child(0).text() + rows.get(3).child(0).text());
        }
        assertThat(texts).as("one translation for each language").doesNotHaveDuplicates();
    }

    @Test
    @DisplayName("should store the keystore that decrypts ONE ID's answers and its earlier keys, and refuse more than four")
    void shouldStoreTheDecryptionKeys_whenOneIdEncryptsItsAnswers() throws Exception {
        store(completeDraft(), ProfileSecrets.EMPTY);
        Document page = save(open(), Map.of("signingKeystorePath", "keys.p12", "activeSigningKeyAlias", "new key",
                "signingKeystorePassword", OneIdKeyFileFixture.STORE_PASSWORD, "jweMode", "REQUIRED",
                "decryptionKeystorePath", "keys.p12", "activeDecryptionKeyAlias", "new key",
                "decryptionKeystorePassword", OneIdKeyFileFixture.STORE_PASSWORD,
                "previousDecryptionKeyAliases", "old-key\noldest-key"));
        page = save(page, Map.of());
        assertThat(draft().getJweMode()).isEqualTo(OneIdJweMode.REQUIRED);
        assertThat(draft().getDecryptionKeystorePath()).isEqualTo("keys.p12");
        assertThat(draft().getActiveDecryptionKeyAlias()).isEqualTo("new key");
        assertThat(draft().getPreviousDecryptionKeyAliases()).containsExactly("old-key", "oldest-key");
        assertThat(loader.decryptDraftSecrets(stored).decryptionKeystorePassword())
                .isEqualTo(OneIdKeyFileFixture.STORE_PASSWORD);
        // The certificate of the oldest key has expired; the change of keys goes on without it.
        activate(page);

        page = save(open(), Map.of("jweMode", "NONE", "previousPublicKeyAliases", "a\nb\nc\nd\ne"));
        assertThat(draft().getJweMode()).isEqualTo(OneIdJweMode.NONE);
        assertThat(submit(page, "Validate", Map.of()).select(".alert-danger li")).hasSize(1);
    }

    private void activate(Document page) throws Exception {
        assertThat(submit(page, "Validate", Map.of()).select(".alert-danger li").eachText()).isEmpty();
        assertThat(submit(page, "Activate", Map.of()).select(".alert-danger li").eachText()).isEmpty();
    }

    /** The names of the keys that ONE ID can read from CARLOS now. */
    private List<String> publishedKeys() throws Exception {
        OneIdFeatureAvailability ontario = OneIdActionScenario.ontario();
        OneIdProfileRuntimeLoader active = new OneIdProfileRuntimeLoader(configDao, trustRoots, ontario,
                cipher((byte) 7), null);
        try (OneIdActionScenario scenario = new OneIdActionScenario("GET")) {
            assertThat(new OneIdJwksController(ontario, providerOf(active), providerOf(keystoreAccess), registeredProvider(OneIdRateLimiter.class)).execute(scenario.request, scenario.response)).isEqualTo("none");
            return JWKSet.parse(scenario.response.getContentAsString()).getKeys().stream().map(JWK::getKeyID).toList();
        }
    }

    private static OneIdRegistrationProfile completeDraft() {
        OneIdRegistrationProfile draft = OneIdRegistrationProfile.defaultDraft(DEPLOY_ID, OneIdEnvironment.PST);
        draft.setClientId("FAKE-client");
        draft.setCallbackUri("https://emr.example/carlos/oneId/callback");
        draft.setPostLogoutRedirectUri("https://emr.example/carlos/oneId/logoutReturn");
        draft.setProvisionalFields(Set.of());
        return draft;
    }

    private OneIdRegistrationProfile draft() {
        return OneIdProfileRuntimeLoader.parseDraftProfileJson(stored.getDraftProfileJson());
    }

    private Document open() throws Exception {
        return serve("GET", "/admin/oneId/settings", Map.of());
    }

    /** Types these values into the draft form and presses its button; a {@code null} value unticks a box. */
    private Document save(Document page, Map<String, String> typed) throws Exception {
        return submit(page, "SaveDraft", typed);
    }

    private Document submit(Document page, String operation, Map<String, String> typed) throws Exception {
        FormElement form = (FormElement) page.selectFirst("form[action=/carlos/admin/oneId/settings" + operation + "]");
        assertThat(form.attr("method")).isEqualTo("post");
        assertThat(form.select("button[type=submit]")).isNotEmpty();
        typed.forEach((name, value) -> {
            Element field = form.selectFirst("[name=" + name + "]:not([type=hidden])");
            assertThat(field).as("a field for " + name).isNotNull();
            if ("checkbox".equals(field.attr("type"))) {
                field.attr("checked", value != null && !value.isEmpty());
            } else if ("select".equals(field.normalName())) {
                Element chosen = field.select("option").stream()
                        .filter(option -> option.val().equals(value)).findFirst().orElseThrow();
                field.select("option").forEach(option -> option.attr("selected", option == chosen));
            } else {
                field.val(value);
            }
        });
        return send(form, "/admin/oneId/settings" + operation);
    }

    private Document send(FormElement form, String address) throws Exception {
        Map<String, String[]> fields = new HashMap<>();
        form.formData().forEach(field -> fields.merge(field.key(), new String[] {field.value()}, ArrayUtils::addAll));
        return serve("POST", address, fields);
    }

    private Document serve(String method, String address, Map<String, String[]> fields) throws Exception {
        List<String> names;
        try (OneIdAdminPages pages = new OneIdAdminPages(OneIdAdminSettingsController.class, rights ->
                new OneIdAdminSettingsController(rights, providerOf(service), providerOf(loader)))) {
            if ("POST".equals(method)) {
                pages.grantOnly("_admin.oneid.config", "w");
            } else {
                pages.grantEverythingBut("none", "w");
            }
            pages.send(method, address, fields);
            assertThat(pages.response.getForwardedUrl()).isEqualTo(PAGE);
            names = Collections.list(pages.request.getAttributeNames()).stream()
                    .filter(name -> name.startsWith("oneId")).toList();
            return server.request(PAGE).header("Accept-Language", language)
                    .render(request -> names.forEach(name -> request.setAttribute(name, pages.shown(name))))
                    .assertOk().document();
        }
    }

    private static String label(Document page, String field) {
        return page.selectFirst("label[for=" + field + "]").text();
    }

    private OneIdProfileRuntimeLoader loaderWithKey(byte fill) {
        return new OneIdProfileRuntimeLoader(configDao, trustRoots, mock(OneIdFeatureAvailability.class),
                cipher(fill), null);
    }

    private static OneIdEnvelopeCipher cipher(byte fill) {
        byte[] key = new byte[32];
        java.util.Arrays.fill(key, fill);
        return new OneIdEnvelopeCipher(new OneIdKeyring(1, Map.of(1, key)));
    }

    private void store(OneIdRegistrationProfile draft, ProfileSecrets secrets) {
        stored.setDraftProfileJson(OneIdProfileRuntimeLoader.serializeProfileJson(draft));
        stored.setEncryptedSecretsJson(loader.encryptSecrets(DEPLOY_ID, secrets));
    }
}
