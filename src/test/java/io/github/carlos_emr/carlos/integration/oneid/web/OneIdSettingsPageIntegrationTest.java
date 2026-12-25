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

import io.github.carlos_emr.carlos.integration.oneid.audit.OneIdSecurityAuditService;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdDeploymentTrustRoots;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdEnvironment;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability;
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
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdKeystoreAccess;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileConfigService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader.ProfileSecrets;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import org.jsoup.Connection;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.FormElement;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The ONE ID settings page with its real action and service: the page is rendered, its form is filled in
 * and posted as a browser posts it, and the answer is rendered again. FAKE data only.
 */
@Tag("integration")
@Tag("oneid")
@DisplayName("ONE ID settings page: what the administrator sees, types and saves")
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
    private OneIdDeploymentTrustRoots trustRoots;
    private OneIdProfileRuntimeLoader loader;
    private OneIdProfileConfigService service;
    private String language = "en";

    @BeforeAll
    static void start() throws Exception {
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
        service = new OneIdProfileConfigService(
                configDao, mock(OneIdBrowserGrantDao.class), mock(OneIdTokenCleanupQueueDao.class),
                mock(OneIdAccountLinkDao.class), loader, new OneIdRegistrationProfileValidator(), schema,
                mock(OneIdKeystoreAccess.class), mock(OneIdSecurityAuditService.class),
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
            assertThat(notice).as(each).hasSize(4);
            assertThat(notice.subList(2, 4)).as(each).containsExactly(
                    label(saved, "gatewayClientSecret"), label(saved, "gatewayMtlsKeystorePassword"));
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
            Document refused = submit(page, "validate", Map.of("validateGateway", "true"));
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
            Document outOfRange = submit(saved, "validate", Map.of("validateGateway", "true"));
            List<String> limits = outOfRange.select(".alert-danger li").eachText().stream()
                    .filter(text -> text.contains("300") || text.contains("65")).toList();
            assertThat(limits).as(each).hasSize(2);
            assertThat(refused.text() + outOfRange.text()).as(each).doesNotContain("???");
            texts.addAll(errors);
            texts.addAll(limits);
        }
        assertThat(texts).as("one translation for each language").doesNotHaveDuplicates();
    }

    private OneIdRegistrationProfile draft() {
        return OneIdProfileRuntimeLoader.parseDraftProfileJson(stored.getDraftProfileJson());
    }

    private Document open() throws Exception {
        return serve("GET", List.of());
    }

    /** Types these values into the draft form and presses its button; a {@code null} value unticks a box. */
    private Document save(Document page, Map<String, String> typed) throws Exception {
        return submit(page, "saveDraft", typed);
    }

    private Document submit(Document page, String operation, Map<String, String> typed) throws Exception {
        FormElement form = (FormElement) page.selectFirst("form:has(input[name=operation][value=" + operation + "])");
        assertThat(form.attr("method")).isEqualTo("post");
        assertThat(form.attr("action")).isEqualTo("/carlos/admin/oneId/settings");
        assertThat(form.select("button[type=submit]")).isNotEmpty();
        typed.forEach((name, value) -> {
            Element field = form.selectFirst("[name=" + name + "]:not([type=hidden])");
            assertThat(field).as("a field for " + name).isNotNull();
            if ("checkbox".equals(field.attr("type"))) {
                field.attr("checked", value != null && !value.isEmpty());
            } else {
                field.val(value);
            }
        });
        return serve("POST", form.formData());
    }

    private Document serve(String method, List<Connection.KeyVal> fields) throws Exception {
        List<String> names;
        OneIdActionScenario scenario = new OneIdActionScenario(method);
        try (scenario) {
            scenario.grantOnly("_admin.oneid.config", "POST".equals(method) ? "w" : "r");
            when(scenario.securityInfoManager.hasPrivilege(
                    scenario.loggedInInfo, "_admin.oneid.config", "w", null)).thenReturn(true);
            fields.forEach(field -> scenario.request.addParameter(field.key(), field.value()));
            assertThat(new OneIdAdminSettings2Action(OneIdActionScenario.ontario(), scenario.securityInfoManager,
                    service, loader).execute()).isEqualTo("success");
            names = Collections.list(scenario.request.getAttributeNames());
        }
        return server.request(PAGE).header("Accept-Language", language)
                .render(request -> names.forEach(name -> request.setAttribute(name, scenario.request.getAttribute(name))))
                .assertOk().document();
    }

    private static String label(Document page, String field) {
        return page.selectFirst("label[for=" + field + "]").text();
    }

    private OneIdProfileRuntimeLoader loaderWithKey(byte fill) {
        byte[] key = new byte[32];
        java.util.Arrays.fill(key, fill);
        return new OneIdProfileRuntimeLoader(configDao, trustRoots, mock(OneIdFeatureAvailability.class),
                new OneIdEnvelopeCipher(new OneIdKeyring(1, Map.of(1, key))), null);
    }

    private void store(OneIdRegistrationProfile draft, ProfileSecrets secrets) {
        stored.setDraftProfileJson(OneIdProfileRuntimeLoader.serializeProfileJson(draft));
        stored.setEncryptedSecretsJson(loader.encryptSecrets(DEPLOY_ID, secrets));
    }
}
