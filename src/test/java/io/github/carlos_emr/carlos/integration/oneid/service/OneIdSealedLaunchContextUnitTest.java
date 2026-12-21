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
package io.github.carlos_emr.carlos.integration.oneid.service;

import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdCryptoContext;
import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdEnvelopeCipher;
import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdKeyring;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdLaunchContext;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdLaunchParameters;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdBrowserGrant;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdTokenValidator;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import org.apache.logging.log4j.Level;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The sealed launch context on a browser grant: its format in both directions
 * ({@link OneIdSealedLaunchContext}) and what a provincial service reads from a verified grant
 * ({@link OneIdLaunchContextResolver}).
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("security")
@DisplayName("ONE ID sealed launch context")
class OneIdSealedLaunchContextUnitTest {

    private static final Instant NOW = Instant.parse("2026-12-08T15:00:00Z");
    private static final String DEPLOY_ID = "carlos-on-clinic-1";
    private static final String ORG = "2.16.840.1.113883.3.239.9:100000000002";
    private static final String HANDLE_SHA = OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes("handle-1"));
    private static final String OTHER_HANDLE_SHA =
            OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes("handle-2"));

    private OneIdEnvelopeCipher cipher;
    private OneIdLaunchParameters parameters;

    @BeforeEach
    void setUp() {
        byte[] key = new byte[OneIdKeyring.KEY_BYTES];
        for (int i = 0; i < key.length; i++) {
            key[i] = (byte) (i + 7);
        }
        cipher = new OneIdEnvelopeCipher(new OneIdKeyring(1, Map.of(1, key)));
        Map<String, String> toolbar = new LinkedHashMap<>();
        toolbar.put("hub.url", "https://cms.example/fhir4/cms");
        toolbar.put("pcoi_url", "https://pcoi.example/viewlet?x=\"quoted\"&y=é");
        toolbar.put("FHIR_iss", "https://gateway.example");
        parameters = new OneIdLaunchParameters(toolbar, "authz-id-1",
                List.of("https://fhir.infoway-inforoute.ca/NamingSystem/ca-on-license-physician|12345", "URP"));
    }

    @Test
    @DisplayName("should open exactly what was sealed, in the same order, and store no value in the clear")
    void shouldRoundTripParameters_whenSealedForAGrant() {
        String sealed = OneIdSealedLaunchContext.seal(cipher, DEPLOY_ID, HANDLE_SHA, parameters);

        assertThat(sealed).startsWith("{ONEID1}")
                .doesNotContain("gateway.example").doesNotContain("authz-id-1").doesNotContain("12345");
        OneIdLaunchParameters opened = OneIdSealedLaunchContext.open(cipher, grant(HANDLE_SHA, sealed));
        assertThat(opened).isEqualTo(parameters);
        assertThat(opened.toolbarValues().keySet()).containsExactly("hub.url", "pcoi_url", "FHIR_iss");
    }

    @Test
    @DisplayName("should round-trip parameters that hold only some of the parts")
    void shouldRoundTripParameters_whenOnlySomePartsArePresent() {
        OneIdLaunchParameters authzidOnly = new OneIdLaunchParameters(null, "authz-id-1", null);
        OneIdLaunchParameters ridOnly = new OneIdLaunchParameters(null, null, List.of("URP"));

        assertThat(OneIdSealedLaunchContext.open(cipher, grant(HANDLE_SHA,
                OneIdSealedLaunchContext.seal(cipher, DEPLOY_ID, HANDLE_SHA, authzidOnly)))).isEqualTo(authzidOnly);
        assertThat(OneIdSealedLaunchContext.open(cipher, grant(HANDLE_SHA,
                OneIdSealedLaunchContext.seal(cipher, DEPLOY_ID, HANDLE_SHA, ridOnly)))).isEqualTo(ridOnly);
    }

    @Test
    @DisplayName("should store nothing when there are no parameters or no cipher")
    void shouldStoreNothing_whenThereIsNothingToSealOrNoCipher() {
        assertThat(OneIdSealedLaunchContext.seal(cipher, DEPLOY_ID, HANDLE_SHA, OneIdLaunchParameters.EMPTY)).isNull();
        assertThat(OneIdSealedLaunchContext.seal(cipher, DEPLOY_ID, HANDLE_SHA, null)).isNull();
        assertThat(OneIdSealedLaunchContext.seal(null, DEPLOY_ID, HANDLE_SHA, parameters)).isNull();
    }

    @Test
    @DisplayName("should store nothing, and warn without the content, when the parameters are larger than the format holds")
    void shouldStoreNothing_whenParametersAreTooLarge() {
        Map<String, String> huge = new LinkedHashMap<>();
        for (int i = 0; i < 40; i++) {
            huge.put("key-" + i, "https://secret-host.example/" + "v".repeat(2000));
        }
        try (LogCapture logs = LogCapture.forLogger(OneIdSealedLaunchContext.class)) {
            String sealed = OneIdSealedLaunchContext.seal(
                    cipher, DEPLOY_ID, HANDLE_SHA, new OneIdLaunchParameters(huge, null, null));

            assertThat(sealed).isNull();
            assertThat(logs.messages()).containsExactly("ONE ID launch parameters not stored: TOO_LARGE");
            assertThat(logs.events()).singleElement().extracting(event -> event.getLevel()).isEqualTo(Level.WARN);
        }
    }

    @Test
    @DisplayName("should read a grant that stored nothing as empty parameters")
    void shouldOpenEmptyParameters_whenGrantStoredNone() {
        assertThat(OneIdSealedLaunchContext.open(cipher, grant(HANDLE_SHA, null)))
                .isSameAs(OneIdLaunchParameters.EMPTY);
        // No cipher is needed to say that nothing was stored.
        assertThat(OneIdSealedLaunchContext.open(null, grant(HANDLE_SHA, null)))
                .isSameAs(OneIdLaunchParameters.EMPTY);
    }

    @Test
    @DisplayName("should refuse a value sealed for another grant, another deployment or another column")
    void shouldRefuseToOpen_whenValueWasSealedForSomethingElse() {
        String sealed = OneIdSealedLaunchContext.seal(cipher, DEPLOY_ID, HANDLE_SHA, parameters);
        OneIdBrowserGrant otherGrant = grant(OTHER_HANDLE_SHA, sealed);
        OneIdBrowserGrant otherDeployment = grant(HANDLE_SHA, sealed);
        otherDeployment.setDeploymentId(OneIdExactBytes.toUtf8Bytes("another-clinic"));
        // The same grant's sealed access token must not open as a launch context.
        String sealedAsToken = cipher.seal(new OneIdCryptoContext(
                DEPLOY_ID, "oneid_browser_grant", "encrypted_access_token", HANDLE_SHA, "grant_access_token"),
                "{\"toolbar\":{}}");

        assertThatThrownBy(() -> OneIdSealedLaunchContext.open(cipher, otherGrant))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> OneIdSealedLaunchContext.open(cipher, otherDeployment))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> OneIdSealedLaunchContext.open(cipher, grant(HANDLE_SHA, sealedAsToken)))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> OneIdSealedLaunchContext.open(null, grant(HANDLE_SHA, sealed)))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("should refuse stored text that is tampered with or not in the expected format, without echoing it")
    void shouldRefuseToOpen_whenStoredValueIsMalformed() {
        String sealed = OneIdSealedLaunchContext.seal(cipher, DEPLOY_ID, HANDLE_SHA, parameters);
        String tampered = sealed.substring(0, sealed.length() - 4) + "AAAA";
        String notAnObject = sealLaunchJson("[\"secret-value\"]");
        String numberInToolbar = sealLaunchJson("{\"toolbar\":{\"FHIR_iss\":5},\"rid\":[]}");
        String numberAuthzid = sealLaunchJson("{\"toolbar\":{},\"authzid\":7,\"rid\":[]}");
        String objectInRid = sealLaunchJson("{\"toolbar\":{},\"rid\":[{\"secret-value\":1}]}");

        for (String stored : List.of(tampered, "not-an-envelope", notAnObject, numberInToolbar,
                numberAuthzid, objectInRid)) {
            assertThatThrownBy(() -> OneIdSealedLaunchContext.open(cipher, grant(HANDLE_SHA, stored)))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageNotContaining("secret-value");
        }
    }

    @Test
    @DisplayName("should resolve the grant id, organisation, parameters and token expiry of a verified grant")
    void shouldResolveLaunchContext_forVerifiedGrant() {
        OneIdBrowserGrant grant = grant(HANDLE_SHA,
                OneIdSealedLaunchContext.seal(cipher, DEPLOY_ID, HANDLE_SHA, parameters));

        Optional<OneIdLaunchContext> context = new OneIdLaunchContextResolver(cipher).resolve(verified(grant));

        assertThat(context).isPresent();
        assertThat(context.get().grantId()).isEqualTo(77L);
        assertThat(context.get().uaoUpi()).isEqualTo(ORG);
        assertThat(context.get().uaoName()).isEqualTo("Clinic B");
        assertThat(context.get().parameters()).isEqualTo(parameters);
        assertThat(context.get().accessTokenExpiresAt()).isEqualTo(NOW.plusSeconds(600));
        assertThat(context.get().remainingTokenLife(NOW)).isEqualTo(Duration.ofSeconds(600));
        assertThat(context.get().remainingTokenLife(NOW.plusSeconds(900))).isEqualTo(Duration.ZERO);
        assertThat(context.get().toString())
                .doesNotContain(ORG).doesNotContain("Clinic B").doesNotContain("gateway.example");
    }

    @Test
    @DisplayName("should report the earliest of the token, idle, absolute and broker limits as the time the grant is usable until")
    void shouldResolveUsableUntil_fromEarliestLimitOfGrant() {
        OneIdLaunchContextResolver resolver = new OneIdLaunchContextResolver(cipher);
        OneIdBrowserGrant tokenFirst = grant(HANDLE_SHA, null);
        OneIdBrowserGrant idleFirst = grant(HANDLE_SHA, null);
        idleFirst.setIdleExpiresAt(NOW.plusSeconds(120));
        OneIdBrowserGrant absoluteFirst = grant(HANDLE_SHA, null);
        absoluteFirst.setAbsoluteExpiresAt(NOW.plusSeconds(60));
        OneIdBrowserGrant brokerFirst = grant(HANDLE_SHA, null);
        brokerFirst.setBrokerExpiresAt(NOW.plusSeconds(30));
        OneIdBrowserGrant brokerLater = grant(HANDLE_SHA, null);
        brokerLater.setBrokerExpiresAt(NOW.plusSeconds(90000));

        assertThat(resolver.resolve(verified(tokenFirst)).orElseThrow().usableUntil())
                .isEqualTo(NOW.plusSeconds(600));
        OneIdLaunchContext idle = resolver.resolve(verified(idleFirst)).orElseThrow();
        assertThat(idle.usableUntil()).isEqualTo(NOW.plusSeconds(120));
        assertThat(idle.remainingUsableLife(NOW)).isEqualTo(Duration.ofSeconds(120));
        assertThat(idle.remainingUsableLife(NOW.plusSeconds(121))).isEqualTo(Duration.ZERO);
        // The token's own expiry is still reported as it is.
        assertThat(idle.accessTokenExpiresAt()).isEqualTo(NOW.plusSeconds(600));
        assertThat(idle.remainingTokenLife(NOW)).isEqualTo(Duration.ofSeconds(600));
        assertThat(resolver.resolve(verified(absoluteFirst)).orElseThrow().usableUntil())
                .isEqualTo(NOW.plusSeconds(60));
        assertThat(resolver.resolve(verified(brokerFirst)).orElseThrow().usableUntil())
                .isEqualTo(NOW.plusSeconds(30));
        assertThat(resolver.resolve(verified(brokerLater)).orElseThrow().usableUntil())
                .isEqualTo(NOW.plusSeconds(600));
    }

    @Test
    @DisplayName("should resolve a grant that stored no parameters to a context with empty parameters")
    void shouldResolveEmptyParameters_whenGrantStoredNone() {
        Optional<OneIdLaunchContext> context =
                new OneIdLaunchContextResolver(cipher).resolve(verified(grant(HANDLE_SHA, null)));

        assertThat(context).isPresent();
        assertThat(context.get().parameters()).isSameAs(OneIdLaunchParameters.EMPTY);
        assertThat(context.get().uaoUpi()).isEqualTo(ORG);
    }

    @Test
    @DisplayName("should resolve nothing, and log the grant id only, when the stored context cannot be opened")
    void shouldResolveNothing_whenStoredContextCannotBeOpened() {
        String sealedForOther = OneIdSealedLaunchContext.seal(cipher, DEPLOY_ID, OTHER_HANDLE_SHA, parameters);
        try (LogCapture logs = LogCapture.forLogger(OneIdLaunchContextResolver.class)) {
            Optional<OneIdLaunchContext> context =
                    new OneIdLaunchContextResolver(cipher).resolve(verified(grant(HANDLE_SHA, sealedForOther)));

            assertThat(context).isEmpty();
            assertThat(logs.messages()).singleElement().asString()
                    .contains("grant 77").doesNotContain("gateway.example").doesNotContain("authz-id-1");
            assertThat(logs.events()).singleElement().extracting(event -> event.getLevel()).isEqualTo(Level.ERROR);
        }
    }

    private String sealLaunchJson(String json) {
        return cipher.seal(new OneIdCryptoContext(
                DEPLOY_ID, "oneid_browser_grant", "encrypted_launch_context", HANDLE_SHA, "grant_launch_context"), json);
    }

    private static OneIdGrantEnforcementService.VerifiedGatewayGrant verified(OneIdBrowserGrant grant) {
        return new OneIdGrantEnforcementService.VerifiedGatewayGrant(null, null, grant);
    }

    private static OneIdBrowserGrant grant(String handleSha, String sealedLaunchContext) {
        OneIdBrowserGrant grant = new OneIdBrowserGrant();
        grant.setId(77L);
        grant.setDeploymentId(OneIdExactBytes.toUtf8Bytes(DEPLOY_ID));
        grant.setGrantHandleSha256(handleSha);
        grant.setSelectedUaoUpi(ORG);
        grant.setSelectedUaoName("Clinic B");
        grant.setTokenUaoUpi(ORG);
        grant.setEncryptedAccessToken("{ONEID1}sealed-access-token");
        grant.setAccessTokenExpiresAt(NOW.plusSeconds(600));
        grant.setIdleExpiresAt(NOW.plusSeconds(1800));
        grant.setAbsoluteExpiresAt(NOW.plusSeconds(28800));
        grant.setEncryptedLaunchContext(sealedLaunchContext);
        return grant;
    }
}
