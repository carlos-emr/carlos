/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.oneid.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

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
    @DisplayName("should validate ONE Access Provider Gateway prerequisites independently from Identity")
    void shouldGateGatewayActivation_whenGatewayFieldsIncompleteOrValid() {
        OneIdRegistrationProfile profile = validPstProfile();
        profile.setProvisionalFields(Set.of("gatewayClientId"));

        // Identity-only activation still passes while gateway-only provisional fields remain.
        assertThat(validator.validateForIdentityActivation(profile, defaultPstTrustRoots()).isValid()).isTrue();

        // Gateway activation fails until gateway origin, client id, secret, mTLS, and 4-part versions are valid.
        OneIdRegistrationProfileValidator.ValidationResult failed =
                validator.validateForGatewayActivation(profile, defaultPstTrustRoots(), false);
        assertThat(failed.isValid()).isFalse();
        assertThat(failed.errors())
                .anyMatch(e -> e.contains("gatewayClientId"))
                .anyMatch(e -> e.contains("gatewayClientSecret"))
                .anyMatch(e -> e.contains("gatewayMtlsKeystorePath"));

        profile.setProvisionalFields(Set.of());
        profile.setGatewayClientId("gtwy-client-01");
        profile.setGatewayMtlsKeystorePath("gateway-mtls.p12");
        profile.setGatewayMtlsKeyAlias("gtwy-mtls-2026");
        profile.setGatewaySubscribedProductVersions(Map.of("DHIR", "1.0.0.1", "DHDR", "2.1.0.0"));

        OneIdRegistrationProfileValidator.ValidationResult passed =
                validator.validateForGatewayActivation(profile, defaultPstTrustRoots(), true);
        assertThat(passed.isValid()).isTrue();

        profile.setGatewaySubscribedProductVersions(Map.of("DHIR", "1.0"));
        OneIdRegistrationProfileValidator.ValidationResult badVersion =
                validator.validateForGatewayActivation(profile, defaultPstTrustRoots(), true);
        assertThat(badVersion.isValid()).isFalse();
        assertThat(badVersion.errors()).anyMatch(e -> e.contains("<Major>.<minor>.<revision>.<build>"));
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
}
