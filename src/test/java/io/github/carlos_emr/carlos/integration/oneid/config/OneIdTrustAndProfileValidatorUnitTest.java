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
package io.github.carlos_emr.carlos.integration.oneid.config;

import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import org.apache.logging.log4j.Level;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests for {@link OneIdDeploymentTrustRoots}, {@link OneIdEnvironment},
 * {@link OneIdRegistrationProfile}, and {@link OneIdRegistrationProfileValidator}.
 *
 * @since 2026-12-05
 */
@Tag("unit")
class OneIdTrustAndProfileValidatorUnitTest {

    private final OneIdRegistrationProfileValidator validator = new OneIdRegistrationProfileValidator();

    private static OneIdDeploymentTrustRoots defaultPstTrustRoots() {
        Properties props = new Properties();
        props.setProperty(OneIdDeploymentTrustRoots.PROP_DEPLOYMENT_ID, "clinic-on-1");
        props.setProperty(OneIdDeploymentTrustRoots.PROP_PUBLIC_BASE_URL, "https://emr.clinic.example.ca");
        props.setProperty(OneIdDeploymentTrustRoots.PROP_DEDICATED_ORIGIN_CONFIRMED, "true");
        return OneIdDeploymentTrustRoots.fromProperties(props);
    }

    private static OneIdRegistrationProfile validPstProfile() {
        OneIdRegistrationProfile profile = OneIdRegistrationProfile.defaultDraft("clinic-on-1", OneIdEnvironment.PST);
        profile.setClientId("carlos-pst-client-01");
        profile.setCallbackUri("https://emr.clinic.example.ca/carlos/oneId/callback");
        profile.setPostLogoutRedirectUri("https://emr.clinic.example.ca/carlos/oneId/logoutReturn");
        profile.setActiveSigningKeyAlias("oneid-sign-2026");
        profile.setProvisionalFields(Set.of());
        return profile;
    }

    @ParameterizedTest(name = "{0} publishes {1}")
    @CsvSource({
            "PROD, https://login.oneidfederation.ehealthontario.ca/sso/oauth2/realms/root/realms/idaasoidc",
            "PST, https://login.pst.oneidfederation.ehealthontario.ca/sso/oauth2/realms/root/realms/idaaspstoidc",
            "PPE, https://login.ppe.oneidfederation.ehealthontario.ca:3443/sso/oauth2/realms/root/realms/idaasppeoidc",
            "QA, https://login.qa.oneidfederation.ehealthontario.ca:2443/sso/oauth2/realms/root/realms/idaasqaoidc",
            "DEV, https://login.dev.oneidfederation.ehealthontario.ca:1443/sso/oauth2/realms/root/realms/idaasdevoidc"})
    @DisplayName("should start a draft with the issuer its environment publishes")
    void shouldStartWithThePublishedIssuer_forEachEnvironment(OneIdEnvironment environment, String issuer) {
        assertThat(environment.getPublishedIssuer()).isEqualTo(issuer);

        OneIdRegistrationProfile draft = OneIdRegistrationProfile.defaultDraft("clinic-on-1", environment);

        assertThat(draft.getIssuer()).isEqualTo(issuer);
        // A built-in value is still one the clinic confirms against its registration.
        assertThat(draft.getProvisionalFields()).contains("issuer");
    }

    @ParameterizedTest(name = "a {0} draft holding {1}")
    @CsvSource({
            "PST, https://login.pst.oneidfederation.ehealthontario.ca",
            "PST, https://login.pst.oneidfederation.ehealthontario.ca/",
            "PROD, https://login.oneidfederation.ehealthontario.ca",
            // The test service's host in a draft for the production service.
            "PROD, https://login.pst.oneidfederation.ehealthontario.ca"})
    @DisplayName("should correct a stored draft that holds a bare host as issuer, and ask for its confirmation again")
    void shouldCorrectTheIssuer_whenAStoredDraftHoldsABareHost(OneIdEnvironment environment, String storedIssuer) {
        OneIdRegistrationProfile stored = validPstProfile();
        stored.setEnvironment(environment);
        stored.setIssuer(storedIssuer);

        OneIdRegistrationProfile draft = OneIdProfileRuntimeLoader.parseDraftProfileJson(
                OneIdProfileRuntimeLoader.serializeProfileJson(stored));

        assertThat(draft.getIssuer()).isEqualTo(environment.getPublishedIssuer()).contains("/realms/");
        assertThat(draft.getProvisionalFields()).containsExactly("issuer");
        assertThat(validator.validateForIdentityActivation(draft, defaultPstTrustRoots()).errors())
                .anyMatch(error -> error.contains("provisional") && error.contains("issuer"));
    }

    @Test
    @DisplayName("should leave an issuer with a path, a missing one and the confirmations alone when a stored draft is read")
    void shouldKeepTheIssuer_whenAStoredDraftHoldsAnotherValue() {
        OneIdRegistrationProfile stored = validPstProfile();
        for (String issuer : new String[] {
                "https://login.pst.oneidfederation.ehealthontario.ca/sso/oauth2/realms/root/realms/idaaspstoidc",
                "https://login.pst.oneidfederation.ehealthontario.ca/fake/registered", null}) {
            stored.setIssuer(issuer);

            OneIdRegistrationProfile draft = OneIdProfileRuntimeLoader.parseDraftProfileJson(
                    OneIdProfileRuntimeLoader.serializeProfileJson(stored));

            assertThat(draft.getIssuer()).isEqualTo(issuer);
            assertThat(draft.getProvisionalFields()).isEmpty();
        }
    }

    private static OneIdRegistrationProfile validProdProfile() {
        OneIdRegistrationProfile profile = OneIdRegistrationProfile.defaultDraft("clinic-on-1", OneIdEnvironment.PROD);
        profile.setClientId("carlos-prod-client-01");
        profile.setCallbackUri("https://emr.clinic.example.ca/carlos/oneId/callback");
        profile.setPostLogoutRedirectUri("https://emr.clinic.example.ca/carlos/oneId/logoutReturn");
        profile.setActiveSigningKeyAlias("prod-sign-2026");
        profile.setProvisionalFields(Set.of());
        return profile;
    }

    @Test
    @DisplayName("should frame no viewlet origin by default and only the origins the server lists")
    void shouldAllowViewletOrigins_onlyWhenServerListsThem() {
        OneIdDeploymentTrustRoots defaults = OneIdDeploymentTrustRoots.fromProperties(new Properties());
        assertThat(defaults.getAllowedViewletOrigins()).isEmpty();
        assertThat(defaults.isAllowedViewletUrl("https://consent.ehealthontario.ca/pcoi/launch")).isFalse();
        // A gateway origin is not a viewlet origin: the two lists are separate.
        assertThat(defaults.isAllowedViewletUrl("https://provider.ehealthontario.ca/viewlet")).isFalse();

        Properties props = new Properties();
        props.setProperty(OneIdDeploymentTrustRoots.PROP_ALLOWED_VIEWLET_ORIGINS,
                " https://Consent.EHealthOntario.ca , https://viewlet.example.test:8443/ignored/path ");
        OneIdDeploymentTrustRoots listed = OneIdDeploymentTrustRoots.fromProperties(props);

        assertThat(listed.getAllowedViewletOrigins())
                .containsExactly("https://consent.ehealthontario.ca", "https://viewlet.example.test:8443");
        assertThat(listed.isAllowedViewletUrl("https://consent.ehealthontario.ca/pcoi/launch?x=1")).isTrue();
        assertThat(listed.isAllowedViewletUrl("https://consent.ehealthontario.ca:443/pcoi")).isTrue();
        assertThat(listed.isAllowedViewletUrl("https://viewlet.example.test:8443/")).isTrue();
        assertThat(listed.isAllowedViewletUrl("https://viewlet.example.test/")).isFalse();
        assertThat(listed.isAllowedViewletUrl("http://consent.ehealthontario.ca/pcoi")).isFalse();
        assertThat(listed.isAllowedViewletUrl("https://user@consent.ehealthontario.ca/pcoi")).isFalse();
        assertThat(listed.isAllowedViewletUrl("https://consent.ehealthontario.ca.evil.example/pcoi")).isFalse();
        assertThat(listed.isAllowedViewletUrl("javascript:alert(1)")).isFalse();
        assertThat(listed.isAllowedViewletUrl("not a url")).isFalse();
        assertThat(listed.isAllowedViewletUrl("")).isFalse();
        assertThat(listed.isAllowedViewletUrl(null)).isFalse();
        // Listing viewlet origins leaves the gateway list at its defaults.
        assertThat(listed.isAllowedGatewayUrl("https://consent.ehealthontario.ca/pcoi")).isFalse();
        assertThat(listed.isAllowedGatewayUrl("https://provider.ehealthontario.ca/fhir")).isTrue();

        // The earlier constructor, kept for existing callers, allows no viewlet origin.
        OneIdDeploymentTrustRoots viaEarlierConstructor = new OneIdDeploymentTrustRoots(
                "clinic-on-1", Set.of(), Set.of("https://provider.ehealthontario.ca"),
                null, null, null, null, false);
        assertThat(viaEarlierConstructor.getAllowedViewletOrigins()).isEmpty();
        assertThatThrownBy(() -> listed.getAllowedViewletOrigins().add("https://added.example.test"))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    @DisplayName("should allow no viewlet origin, and still start, when the viewlet list holds an entry that is not an HTTPS origin")
    void shouldAllowNoViewletOrigin_whenListHoldsMalformedEntry() {
        for (String mistyped : List.of(
                "https://consent.ehealthontario.ca, http://viewlet.example.test",
                "https://consent.ehealthontario.ca, viewlet.example.test",
                "https://user:secret-value@viewlet.example.test",
                "https://consent.ehealthontario.ca, not a url")) {
            Properties props = new Properties();
            props.setProperty(OneIdDeploymentTrustRoots.PROP_ALLOWED_VIEWLET_ORIGINS, mistyped);
            try (LogCapture logs = LogCapture.forLogger(OneIdDeploymentTrustRoots.class)) {
                OneIdDeploymentTrustRoots roots = OneIdDeploymentTrustRoots.fromProperties(props);

                // Nothing is framed, not even the well-formed entry beside the mistake.
                assertThat(roots.getAllowedViewletOrigins()).as(mistyped).isEmpty();
                assertThat(roots.isAllowedViewletUrl("https://consent.ehealthontario.ca/pcoi")).isFalse();
                // The other lists are read as before.
                assertThat(roots.isAllowedGatewayUrl("https://provider.ehealthontario.ca/fhir")).isTrue();
                assertThat(logs.events()).singleElement()
                        .extracting(event -> event.getLevel()).isEqualTo(Level.ERROR);
                assertThat(logs.messages()).singleElement().asString()
                        .contains(OneIdDeploymentTrustRoots.PROP_ALLOWED_VIEWLET_ORIGINS)
                        .doesNotContain("viewlet.example.test")
                        .doesNotContain("secret-value");
            }
        }

        // The two lists that decide where tokens are sent still refuse to load with a mistake.
        Properties gateway = new Properties();
        gateway.setProperty(OneIdDeploymentTrustRoots.PROP_ALLOWED_GATEWAY_ORIGINS, "http://gateway.example.test");
        assertThatThrownBy(() -> OneIdDeploymentTrustRoots.fromProperties(gateway))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("should allow only PROD and PST origins by default and require opt-in for PPE/QA/DEV")
    void shouldAllowOnlyProdAndPst_whenDefaultTrustRootsLoaded() {
        OneIdDeploymentTrustRoots defaults = OneIdDeploymentTrustRoots.fromProperties(new Properties());

        assertThat(defaults.isAllowedOidcUrl(OneIdEnvironment.PROD.getDefaultAuthorizeUrl())).isTrue();
        assertThat(defaults.isAllowedOidcUrl(OneIdEnvironment.PST.getDefaultTokenUrl())).isTrue();
        assertThat(defaults.isAllowedOidcUrl(OneIdEnvironment.PPE.getDefaultAuthorizeUrl())).isFalse();
        assertThat(defaults.isAllowedOidcUrl(OneIdEnvironment.QA.getDefaultAuthorizeUrl())).isFalse();
        assertThat(defaults.isAllowedOidcUrl(OneIdEnvironment.DEV.getDefaultAuthorizeUrl())).isFalse();
        assertThat(defaults.isAllowedOidcUrl("http://login.pst.oneidfederation.ehealthontario.ca/oidc/authorize"))
                .isFalse();

        assertThat(defaults.isAllowedGatewayUrl("https://provider.ehealthontario.ca/fhir/Immunization")).isTrue();
        assertThat(defaults.isAllowedGatewayUrl("https://provider.pst.ehealthontario.ca/fhir/Immunization")).isTrue();
        assertThat(defaults.isAllowedGatewayUrl("https://provider.ontariohealth.ca/fhir/Immunization")).isTrue();
        assertThat(defaults.isAllowedGatewayUrl("https://provider.pst.ontariohealth.ca/fhir/Immunization")).isTrue();
        assertThat(defaults.isAllowedGatewayUrl("https://evil.example.com/fhir/Immunization")).isFalse();
    }

    @Test
    @DisplayName("should enforce PathValidationUtils containment for keystore resolution")
    void shouldRejectTraversalKeystorePath_whenOutsideServerKeystoreDir(@TempDir Path tempDir) throws Exception {
        Path ksDir = tempDir.resolve("keystores");
        Path outsideDir = tempDir.resolve("outside");
        Files.createDirectories(ksDir);
        Files.createDirectories(outsideDir);
        Path insideKeystore = Files.writeString(ksDir.resolve("sign.p12"), "synthetic");
        Path outsideKeystore = Files.writeString(outsideDir.resolve("escape.p12"), "synthetic");

        Properties props = new Properties();
        props.setProperty(OneIdDeploymentTrustRoots.PROP_KEYSTORE_DIR, ksDir.toString());
        OneIdDeploymentTrustRoots roots = OneIdDeploymentTrustRoots.fromProperties(props);

        assertThat(roots.resolveValidatedKeystoreFile("sign.p12").toPath().toRealPath())
                .isEqualTo(insideKeystore.toRealPath());
        assertThatThrownBy(() -> roots.resolveValidatedKeystoreFile(outsideKeystore.toString()))
                .isInstanceOf(SecurityException.class);
        assertThatThrownBy(() -> roots.resolveValidatedKeystoreFile("../outside/escape.p12"))
                .isInstanceOf(SecurityException.class);
    }

    @Test
    @DisplayName("should validate complete PST identity profile when provisional fields are cleared")
    void shouldPassIdentityValidation_whenProfileMatchesTrustRootsAndInvariants() {
        OneIdRegistrationProfileValidator.ValidationResult result =
                validator.validateForIdentityActivation(validPstProfile(), defaultPstTrustRoots());

        assertThat(result.isValid()).isTrue();
        assertThat(result.errors()).isEmpty();
    }

    @Test
    @DisplayName("should reject offline_access, OPAQUE replay mode, excessive clock skew, and provisional fields")
    void shouldRejectInvalidProfile_whenSecurityInvariantsViolated() {
        OneIdRegistrationProfile profile = validPstProfile();
        profile.setApprovedIdentityScopes(List.of("openid", "offline_access"));
        profile.setAccessTokenReplayMode(OneIdAccessTokenReplayMode.OPAQUE);
        profile.setClockSkewSeconds(61);
        profile.setProvisionalFields(Set.of("clientId"));

        OneIdRegistrationProfileValidator.ValidationResult result =
                validator.validateForIdentityActivation(profile, defaultPstTrustRoots());

        assertThat(result.isValid()).isFalse();
        assertThat(result.errors())
                .anyMatch(e -> e.contains("offline_access"))
                .anyMatch(e -> e.contains("JWT_JTI"))
                .anyMatch(e -> e.contains("clockSkewSeconds"))
                .anyMatch(e -> e.contains("provisional"));
    }

    @Test
    @DisplayName("should require dedicated origin confirmation for PROD activation")
    void shouldRequireDedicatedOrigin_whenActivatingProdProfile() {
        Properties props = new Properties();
        props.setProperty(OneIdDeploymentTrustRoots.PROP_DEPLOYMENT_ID, "clinic-on-1");
        props.setProperty(OneIdDeploymentTrustRoots.PROP_PUBLIC_BASE_URL, "https://emr.clinic.example.ca");
        props.setProperty(OneIdDeploymentTrustRoots.PROP_DEDICATED_ORIGIN_CONFIRMED, "false");
        OneIdDeploymentTrustRoots roots = OneIdDeploymentTrustRoots.fromProperties(props);

        OneIdRegistrationProfile prodProfile =
                OneIdRegistrationProfile.defaultDraft("clinic-on-1", OneIdEnvironment.PROD);
        prodProfile.setClientId("carlos-prod-client-01");
        prodProfile.setCallbackUri("https://emr.clinic.example.ca/carlos/oneId/callback");
        prodProfile.setPostLogoutRedirectUri("https://emr.clinic.example.ca/carlos/oneId/logoutReturn");
        prodProfile.setActiveSigningKeyAlias("prod-sign-2026");
        prodProfile.setProvisionalFields(Set.of());

        OneIdRegistrationProfileValidator.ValidationResult result =
                validator.validateForIdentityActivation(prodProfile, roots);

        assertThat(result.isValid()).isFalse();
        assertThat(result.errors()).anyMatch(e -> e.contains("dedicatedOriginConfirmed"));

        // Mislabelling PROD endpoints as PST must still fail validation & dedicated-origin gate.
        prodProfile.setEnvironment(OneIdEnvironment.PST);
        OneIdRegistrationProfileValidator.ValidationResult disguised =
                validator.validateForIdentityActivation(prodProfile, roots);
        assertThat(disguised.isValid()).isFalse();
        assertThat(disguised.errors())
                .anyMatch(e -> e.contains("Non-PROD environment cannot reference Ontario Health PROD"))
                .anyMatch(e -> e.contains("dedicatedOriginConfirmed"));
    }

    @Test
    @DisplayName("should refuse a PROD profile when any one of its addresses or audiences belongs to another environment")
    void shouldRefuseProdProfile_whenAnAddressBelongsToAnotherEnvironment() {
        OneIdEnvironment pst = OneIdEnvironment.PST;
        String pstGateway = pst.getDefaultGatewayOrigin().orElseThrow();
        Map<String, java.util.function.Consumer<OneIdRegistrationProfile>> strays = new java.util.LinkedHashMap<>();
        strays.put("issuer", p -> p.setIssuer(pst.getOidcOrigin()));
        strays.put("authorizeUrl", p -> p.setAuthorizeUrl(pst.getDefaultAuthorizeUrl()));
        strays.put("tokenUrl", p -> p.setTokenUrl(pst.getDefaultTokenUrl()));
        strays.put("revocationUrl", p -> p.setRevocationUrl(pst.getDefaultRevocationUrl()));
        strays.put("jwksUrl", p -> p.setJwksUrl(pst.getDefaultJwksUrl()));
        strays.put("endSessionUrl", p -> p.setEndSessionUrl(pst.getDefaultEndSessionUrl()));
        strays.put("discoveryUrl", p -> p.setDiscoveryUrl(pst.getOidcOrigin() + "/.well-known"));
        strays.put("canonicalAssertionAudience",
                p -> p.setCanonicalAssertionAudience(pst.getCanonicalAssertionAudience()));
        strays.put("revocationAssertionAudience",
                p -> p.setRevocationAssertionAudience(pst.getCanonicalAssertionAudience()));
        strays.put("gatewayBaseOrigin", p -> p.setGatewayBaseOrigin(pstGateway));
        strays.put("allowedCoAudiences", p -> p.setAllowedCoAudiences(List.of(pstGateway)));

        assertThat(validator.validateForIdentityActivation(validProdProfile(), defaultPstTrustRoots()).errors())
                .isEmpty();
        strays.forEach((field, stray) -> {
            OneIdRegistrationProfile profile = validProdProfile();
            stray.accept(profile);

            assertThat(validator.validateForIdentityActivation(profile, defaultPstTrustRoots()).errors())
                    .as(field)
                    .singleElement().asString()
                    .contains("PROD environment cannot reference addresses of another Ontario Health environment");
        });
    }

    @Test
    @DisplayName("should validate ONE Access Provider Gateway prerequisites independently from Identity")
    void shouldGateGatewayActivation_whenGatewayFieldsIncompleteOrValid() {
        OneIdRegistrationProfile profile = validPstProfile();
        profile.setProvisionalFields(Set.of("gatewayClientId"));

        // Identity-only activation still passes while gateway-only provisional fields remain.
        assertThat(validator.validateForIdentityActivation(profile, defaultPstTrustRoots()).isValid()).isTrue();

        // Gateway activation fails until gateway origin, client id, mTLS, and 4-part versions are valid.
        OneIdRegistrationProfileValidator.ValidationResult failed =
                validator.validateForGatewayActivation(profile, defaultPstTrustRoots());
        assertThat(failed.isValid()).isFalse();
        assertThat(failed.errors())
                .anyMatch(e -> e.contains("gatewayClientId"))
                .anyMatch(e -> e.contains("gatewayMtlsKeystorePath"))
                .as("a registration gives out no client secret (gateway specification 1.1.0, section 3.0)")
                .noneMatch(e -> e.contains("gatewayClientSecret"));

        profile.setProvisionalFields(Set.of());
        profile.setGatewayClientId("gtwy-client-01");
        profile.setGatewayMtlsKeystorePath("gateway-mtls.p12");
        profile.setGatewayMtlsKeyAlias("gtwy-mtls-2026");
        profile.setGatewaySubscribedProductVersions(Map.of("DHIR", "1.0.0.1", "DHDR", "2.1.0.0"));

        OneIdRegistrationProfileValidator.ValidationResult passed =
                validator.validateForGatewayActivation(profile, defaultPstTrustRoots());
        assertThat(passed.isValid()).isTrue();

        profile.setGatewaySubscribedProductVersions(Map.of("DHIR", "1.0"));
        OneIdRegistrationProfileValidator.ValidationResult badVersion =
                validator.validateForGatewayActivation(profile, defaultPstTrustRoots());
        assertThat(badVersion.isValid()).isFalse();
        assertThat(badVersion.errors()).anyMatch(e -> e.contains("<Major>.<minor>.<revision>.<build>"));
    }

    @Test
    @DisplayName("should accept resource profile addresses that are absolute, free of white space and listed once")
    void shouldAcceptResourceProfiles_whenEachIsAnAbsoluteAddress() {
        OneIdRegistrationProfile profile = validPstProfile();
        profile.setApprovedResourceProfiles(List.of(
                "http://ehealthontario.ca/StructureDefinition/ca-on-dhdr-profile-MedicationDispense",
                "https://fake.example:8443/fhir/StructureDefinition/a_b~c%20d"));

        assertThat(validator.validateForIdentityActivation(profile, defaultPstTrustRoots()).isValid()).isTrue();
        // None at all is valid too: most registrations have no profile to name.
        profile.setApprovedResourceProfiles(List.of());
        assertThat(validator.validateForIdentityActivation(profile, defaultPstTrustRoots()).isValid()).isTrue();
    }

    @Test
    @DisplayName("should refuse a resource profile that is blank, relative, of another scheme, or carries white space or markup")
    void shouldRefuseResourceProfile_whenItIsNotOneAbsoluteAddress() {
        String[] refused = {
                " ",
                "StructureDefinition/a",
                "/StructureDefinition/a",
                "ftp://fake.example/StructureDefinition/a",
                "javascript:alert(1)",
                "http://fake.example/a http://fake.example/b",
                "http://fake.example/a\thttp://fake.example/b",
                "http://fake.example/a\"onmouseover=\"x",
                "http://fake.example/<script>",
                "http://fake.example/a?x=1",
                "http://fake.example/a#frag",
                "http://user@fake.example/a",
                "http://",
                "http://fake.example/" + "a".repeat(OneIdRegistrationProfileValidator.MAX_RESOURCE_PROFILE_LENGTH),
        };
        for (String address : refused) {
            OneIdRegistrationProfile profile = validPstProfile();
            profile.setApprovedResourceProfiles(List.of(address));

            OneIdRegistrationProfileValidator.ValidationResult result =
                    validator.validateForIdentityActivation(profile, defaultPstTrustRoots());

            assertThat(result.isValid()).as("resource profile '%s'", address).isFalse();
            assertThat(result.errors()).as("resource profile '%s'", address)
                    .anyMatch(e -> e.contains("approvedResourceProfiles"));
            // The message never repeats what was typed.
            if (!address.isBlank()) {
                assertThat(result.errors()).noneMatch(e -> e.contains(address));
            }
        }
    }

    @Test
    @DisplayName("should refuse a repeated resource profile and more of them than the limit")
    void shouldRefuseResourceProfiles_whenRepeatedOrTooMany() {
        OneIdRegistrationProfile repeated = validPstProfile();
        repeated.setApprovedResourceProfiles(List.of("http://fake.example/a", "http://fake.example/a"));
        assertThat(validator.validateForIdentityActivation(repeated, defaultPstTrustRoots()).errors())
                .anyMatch(e -> e.contains("must not repeat"));

        OneIdRegistrationProfile tooMany = validPstProfile();
        List<String> addresses = new java.util.ArrayList<>();
        for (int i = 0; i <= OneIdRegistrationProfileValidator.MAX_RESOURCE_PROFILES; i++) {
            addresses.add("http://fake.example/StructureDefinition/p" + i);
        }
        tooMany.setApprovedResourceProfiles(addresses);
        assertThat(validator.validateForIdentityActivation(tooMany, defaultPstTrustRoots()).errors())
                .anyMatch(e -> e.contains("cannot exceed " + OneIdRegistrationProfileValidator.MAX_RESOURCE_PROFILES));

        addresses.remove(0);
        tooMany.setApprovedResourceProfiles(addresses);
        assertThat(validator.validateForIdentityActivation(tooMany, defaultPstTrustRoots()).isValid()).isTrue();
    }

    @Test
    @DisplayName("should apply the resource profile checks to gateway activation as well")
    void shouldRefuseGatewayActivation_whenAResourceProfileIsInvalid() {
        OneIdRegistrationProfile profile = validGatewayProfile();
        assertThat(validator.validateForGatewayActivation(profile, defaultPstTrustRoots()).isValid()).isTrue();

        profile.setApprovedResourceProfiles(List.of("not an address"));

        assertThat(validator.validateForGatewayActivation(profile, defaultPstTrustRoots()).errors())
                .anyMatch(e -> e.contains("approvedResourceProfiles"));
    }

    @Test
    @DisplayName("should refuse a gateway product whose name is not a plain service code, without repeating the name")
    void shouldRefuseGatewayProduct_whenItsNameIsNotAPlainCode() {
        String[] refused = {"=1.0.0.0", "DHDR 1.0.0.0", "DH/DR", "-DHDR", ".DHDR", "DHDR<script>", "D".repeat(65), " "};
        for (String name : refused) {
            OneIdRegistrationProfile profile = validGatewayProfile();
            profile.setGatewaySubscribedProductVersions(Map.of(name, "1.0.0.0"));

            OneIdRegistrationProfileValidator.ValidationResult result =
                    validator.validateForGatewayActivation(profile, defaultPstTrustRoots());

            assertThat(result.isValid()).as("product name '%s'", name).isFalse();
            assertThat(result.errors()).as("product name '%s'", name)
                    .anyMatch(e -> e.contains("Gateway API product names"));
            if (!name.isBlank()) {
                assertThat(result.errors()).noneMatch(e -> e.contains(name));
            }
        }

        for (String name : new String[] {"DHDR", "dhdr", "DHDR-R4", "OLIS_2", "PCOI.v1", "1DHDR", "D".repeat(64)}) {
            OneIdRegistrationProfile profile = validGatewayProfile();
            profile.setGatewaySubscribedProductVersions(Map.of(name, "1.0.0.0"));
            assertThat(validator.validateForGatewayActivation(profile, defaultPstTrustRoots()).isValid())
                    .as("product name '%s'", name).isTrue();
        }
    }

    @Test
    @DisplayName("should name the product whose version is missing or not four-part")
    void shouldNameTheProduct_whenItsVersionIsMissing() {
        OneIdRegistrationProfile profile = validGatewayProfile();
        profile.setGatewaySubscribedProductVersions(Map.of("DHDR", ""));

        assertThat(validator.validateForGatewayActivation(profile, defaultPstTrustRoots()).errors())
                .anyMatch(e -> e.contains("<Major>.<minor>.<revision>.<build> for DHDR"));
    }

    @Test
    @DisplayName("should refuse more gateway products than the limit")
    void shouldRefuseGatewayProducts_whenThereAreTooMany() {
        OneIdRegistrationProfile profile = validGatewayProfile();
        Map<String, String> products = new java.util.LinkedHashMap<>();
        for (int i = 0; i <= OneIdRegistrationProfileValidator.MAX_SUBSCRIBED_PRODUCTS; i++) {
            products.put("P" + i, "1.0.0.0");
        }
        profile.setGatewaySubscribedProductVersions(products);
        assertThat(validator.validateForGatewayActivation(profile, defaultPstTrustRoots()).errors())
                .anyMatch(e -> e.contains("cannot exceed " + OneIdRegistrationProfileValidator.MAX_SUBSCRIBED_PRODUCTS));

        products.remove("P0");
        profile.setGatewaySubscribedProductVersions(products);
        assertThat(validator.validateForGatewayActivation(profile, defaultPstTrustRoots()).isValid()).isTrue();
    }

    @Test
    @DisplayName("should leave an empty resource profile list out of the stored profile and read a profile stored without it")
    void shouldOmitEmptyResourceProfiles_fromTheStoredProfile() {
        OneIdRegistrationProfile profile = validPstProfile();

        String withoutField = io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader
                .serializeProfileJson(profile);
        assertThat(withoutField).doesNotContain("approvedResourceProfiles");
        // What an earlier release wrote, and what this one writes while the list is empty, reads back empty.
        assertThat(io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader
                .parseProfileJson(withoutField).getApprovedResourceProfiles()).isEmpty();

        profile.setApprovedResourceProfiles(List.of("http://fake.example/a", "http://fake.example/b"));
        String withField = io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader
                .serializeProfileJson(profile);
        assertThat(withField).contains("\"approvedResourceProfiles\"");
        assertThat(io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader
                .parseProfileJson(withField).getApprovedResourceProfiles())
                .containsExactly("http://fake.example/a", "http://fake.example/b");

        // Emptied again, the property goes away again.
        profile.setApprovedResourceProfiles(List.of());
        assertThat(io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader
                .serializeProfileJson(profile)).isEqualTo(withoutField);
    }

    @Test
    @DisplayName("should refuse the gateway for a profile that registers the ONE ID picker as the selection source")
    void shouldRefuseGatewayActivation_whenBrokerIsTheSelectionSource() {
        OneIdRegistrationProfile profile = validGatewayProfile();
        assertThat(profile.getUaoSelectionSource()).isEqualTo(OneIdUaoSelectionSource.RP_PICKER);

        profile.setUaoSelectionSource(OneIdUaoSelectionSource.BROKER);

        // OntarioMD SSO03.01: the organisation is chosen in the EMR, never at Ontario Health's picker.
        assertThat(validator.validateForGatewayActivation(profile, defaultPstTrustRoots()).errors())
                .anyMatch(e -> e.contains("uaoSelectionSource must be RP_PICKER"));
        // Without the gateway the registered source is still accepted.
        assertThat(validator.validateForIdentityActivation(profile, defaultPstTrustRoots()).isValid()).isTrue();
    }

    /** A PST profile that passes gateway activation with a secret present. */
    private static OneIdRegistrationProfile validGatewayProfile() {
        OneIdRegistrationProfile profile = validPstProfile();
        profile.setGatewayClientId("gtwy-client-01");
        profile.setGatewayMtlsKeystorePath("gateway-mtls.p12");
        profile.setGatewayMtlsKeyAlias("gtwy-mtls-2026");
        profile.setGatewaySubscribedProductVersions(Map.of("DHDR", "1.0.0.0"));
        return profile;
    }

    @ParameterizedTest(name = "{0} at {1}")
    @CsvSource({
            // Gateway Transport Specification v1.1.0, section 8.0, table 4.
            "PROD, https://provider.ontariohealth.ca", "PST, https://provider.pst.ontariohealth.ca",
            // The addresses of its version 1.0, which clinics have stored.
            "PROD, https://provider.ehealthontario.ca", "PST, https://provider.pst.ehealthontario.ca",
            "PST, https://Provider.PST.ontariohealth.ca:443/"})
    @DisplayName("should accept the published and the earlier gateway address of the environment, and know each as that environment's")
    void shouldAcceptTheGatewayAddress_whenItIsPublishedForTheEnvironment(OneIdEnvironment environment, String address) {
        OneIdRegistrationProfile profile = validGatewayProfile();
        profile.useEnvironment(environment);
        profile.setGatewayBaseOrigin(address);
        assertThat(validator.validateForGatewayActivation(profile, defaultPstTrustRoots()).errors()).isEmpty();

        OneIdEnvironment other = environment == OneIdEnvironment.PROD ? OneIdEnvironment.PST : OneIdEnvironment.PROD;
        profile.useEnvironment(other);
        assertThat(OneIdRegistrationProfileValidator.holdsAddressOfAnotherEnvironment(profile)).isFalse();
        profile.setGatewayBaseOrigin(address);
        assertThat(OneIdRegistrationProfileValidator.holdsAddressOfAnotherEnvironment(profile)).isTrue();
    }

    @ParameterizedTest(name = "idle {0}, longest {1}: usable {2}")
    @CsvSource({"900,3600,true", "60,300,true", "300,300,true", "59,3600,false", "0,3600,false", "-1,3600,false",
            "60,299,false", "3601,3600,false"})
    @DisplayName("should accept only limits that a connection is really given")
    void shouldCheckTheLimitsOfAConnection_whenTheProfileIsValidated(int idle, int longest, boolean usable) {
        OneIdRegistrationProfile profile = validPstProfile();
        profile.setMaxIdleSeconds(idle);
        profile.setMaxGrantLifetimeSeconds(longest);
        List<String> errors = validator.validateForIdentityActivation(profile, defaultPstTrustRoots()).errors();
        if (usable) {
            assertThat(errors).isEmpty();
        } else {
            assertThat(errors).containsExactly("oneid.admin.settings.error.connectionLimits");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"/fhir", "/?tenant=1", "#gateway"})
    @DisplayName("should refuse a gateway address that holds more than the host")
    void shouldRefuseTheGatewayAddress_whenItHoldsMoreThanTheHost(String rest) {
        OneIdRegistrationProfile profile = validGatewayProfile();
        profile.setGatewayBaseOrigin("https://provider.pst.ontariohealth.ca" + rest);
        assertThat(validator.validateForGatewayActivation(profile, defaultPstTrustRoots()).errors())
                .containsExactly("oneid.admin.settings.error.gatewayOriginPath");
    }

    @Test
    @DisplayName("should purge compromised key alias across signing, decryption, and mTLS slots")
    void shouldPurgeCompromisedAlias_whenWithdrawInvoked() {
        OneIdRegistrationProfile profile = validPstProfile();
        profile.setPreviousPublicKeyAliases(List.of("old-sign-key", "compromised-key"));
        profile.setActiveDecryptionKeyAlias("compromised-key");
        profile.setGatewayMtlsKeyAlias("compromised-key");

        boolean removed = profile.withdrawCompromisedKeyAlias("compromised-key");

        assertThat(removed).isTrue();
        assertThat(profile.getPreviousPublicKeyAliases()).containsExactly("old-sign-key");
        assertThat(profile.getActiveDecryptionKeyAlias()).isNull();
        assertThat(profile.getGatewayMtlsKeyAlias()).isNull();
    }

    @Test
    @DisplayName("should enforce bounded size, length, and printable ASCII rules on permittedAcrValues and permittedAmrValues")
    void shouldValidatePermittedAssuranceValues_whenBoundedAndPrintableAscii() {
        OneIdRegistrationProfile profile = validPstProfile();
        profile.configureAssuranceValues(List.of("urn:fake:acr:2", "urn:fake:acr:3"), List.of("otp", "hwk"));
        assertThat(validator.validateForIdentityActivation(profile, defaultPstTrustRoots()).isValid()).isTrue();

        // Passing null leaves the existing list intact; passing empty clears it.
        profile.configureAssuranceValues(null, List.of());
        assertThat(profile.getPermittedAcrValues()).containsExactly("urn:fake:acr:2", "urn:fake:acr:3");
        assertThat(profile.getPermittedAmrValues()).isEmpty();

        // Exceeding MAX_ASSURANCE_VALUES is rejected.
        List<String> tooMany = new java.util.ArrayList<>();
        for (int i = 0; i <= OneIdRegistrationProfileValidator.MAX_ASSURANCE_VALUES; i++) {
            tooMany.add("urn:fake:acr:" + i);
        }
        profile.configureAssuranceValues(tooMany, null);
        assertThat(validator.validateForIdentityActivation(profile, defaultPstTrustRoots()).errors())
                .anyMatch(e -> e.contains("permittedAcrValues")
                        && e.contains("cannot exceed " + OneIdRegistrationProfileValidator.MAX_ASSURANCE_VALUES));

        // Blank, oversized, control-character, and non-ASCII entries are rejected without echoing input.
        String[] refused = {
                " ",
                "a".repeat(OneIdRegistrationProfileValidator.MAX_ASSURANCE_VALUE_LENGTH + 1),
                "FAKE\nvalue",
                "FAKE\tvalue",
                "FAKE-\u00e9",
        };
        for (String bad : refused) {
            OneIdRegistrationProfile badAcr = validPstProfile();
            badAcr.configureAssuranceValues(List.of(bad), List.of());
            OneIdRegistrationProfileValidator.ValidationResult acrResult =
                    validator.validateForIdentityActivation(badAcr, defaultPstTrustRoots());
            assertThat(acrResult.isValid()).as("permittedAcrValues '%s'", bad).isFalse();
            assertThat(acrResult.errors()).anyMatch(e -> e.contains("permittedAcrValues"));
            if (!bad.isBlank()) {
                assertThat(acrResult.errors()).noneMatch(e -> e.contains(bad));
            }

            OneIdRegistrationProfile badAmr = validPstProfile();
            badAmr.configureAssuranceValues(List.of(), List.of(bad));
            OneIdRegistrationProfileValidator.ValidationResult amrResult =
                    validator.validateForIdentityActivation(badAmr, defaultPstTrustRoots());
            assertThat(amrResult.isValid()).as("permittedAmrValues '%s'", bad).isFalse();
            assertThat(amrResult.errors()).anyMatch(e -> e.contains("permittedAmrValues"));
        }
    }
}
