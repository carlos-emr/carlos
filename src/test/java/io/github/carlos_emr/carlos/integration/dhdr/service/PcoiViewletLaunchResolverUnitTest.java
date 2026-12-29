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
package io.github.carlos_emr.carlos.integration.dhdr.service;

import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrQueryProfile;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchDefault;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSettings;
import io.github.carlos_emr.carlos.integration.dhdr.dto.PcoiViewletLaunch;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdDeploymentTrustRoots;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdLaunchParameters;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.net.URI;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Building the PCOI consent viewlet's launch address from the ONE ID toolbar of the consent
 * step's grant (DHDR09.01, plan section 6.4): the exact address with its {@code launch},
 * {@code iss} and {@code inheritanceID} parameters, the server's viewlet allowlist, and every
 * reason no address can be built. The trust roots are real, listing only
 * {@code https://viewlet.fake.example}.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("dhdr")
@DisplayName("PcoiViewletLaunchResolver: the consent viewlet's launch address")
class PcoiViewletLaunchResolverUnitTest {

    private static final String VIEWLET_ORIGIN = "https://viewlet.fake.example";
    private static final String VIEWLET = VIEWLET_ORIGIN + "/pcoi";
    private static final String ISSUER_ORIGIN = "https://fhir.fake.example";
    private static final String ISSUER = ISSUER_ORIGIN + "/api/v1";
    private static final String ENCODED_ISSUER = "https%3A%2F%2Ffhir.fake.example%2Fapi%2Fv1";
    private static final String AUTHZID = "FAKE-authz-0001";
    private static final String TOPIC = "FAKE-TOPIC-0001";

    private final PcoiViewletLaunchResolver resolver = new PcoiViewletLaunchResolver(trustRoots(VIEWLET_ORIGIN));

    private static OneIdDeploymentTrustRoots trustRoots(String... viewletOrigins) {
        return new OneIdDeploymentTrustRoots("dep-fake", Set.of(), Set.of(), Set.of(viewletOrigins), null, null, null,
                null, false);
    }

    private static DhdrSettings settings(String pcoiKey) {
        return new DhdrSettings(true, "DHDR", DhdrQueryProfile.DOCUMENT_BUNDLE_2025, "dhdr/Bundle", "FHIR_iss",
                pcoiKey, "hub.url", List.of(), DhdrSearchDefault.STANDARD, LocalDate.of(1900, 1, 1), 50, 1000, 120,
                300, null, null, null, 1L);
    }

    private static DhdrSettings settings() {
        return settings("PCOI_url");
    }

    /** A grant whose toolbar holds the given PCOI address and FHIR issuer; a {@code null} is left out. */
    private static OneIdLaunchParameters grant(String pcoi, String issuer, String authzid) {
        Map<String, String> toolbar = new LinkedHashMap<>();
        if (pcoi != null) {
            toolbar.put("PCOI_url", pcoi);
        }
        if (issuer != null) {
            toolbar.put("FHIR_iss", issuer);
        }
        return new OneIdLaunchParameters(toolbar, authzid, List.of());
    }

    private PcoiViewletLaunch resolve(OneIdLaunchParameters parameters) {
        return resolver.resolve(settings(), parameters, TOPIC);
    }

    /** {@code origin} followed by a path that makes the address exactly {@code length} characters long. */
    private static String addressOfLength(String origin, int length) {
        return origin + "/" + "p".repeat(length - origin.length() - 1);
    }

    @Nested
    @DisplayName("a usable launch")
    class UsableLaunch {

        @Test
        @DisplayName("should add the hub topic, the FHIR issuer and the inheritance identifier to the PCOI address")
        void shouldBuildLaunchUrl_withTopicIssuerAndInheritanceId() {
            PcoiViewletLaunch launch = resolve(grant(VIEWLET, ISSUER, AUTHZID));

            assertThat(launch.isUsable()).isTrue();
            assertThat(launch.problem()).isNull();
            assertThat(launch.origin()).isEqualTo(VIEWLET_ORIGIN);
            assertThat(launch.path()).isEqualTo("/pcoi");
            assertThat(launch.endpoint()).isEqualTo(VIEWLET);
            assertThat(launch.launchUrl()).isEqualTo(VIEWLET + "?launch=" + TOPIC + "&iss=" + ENCODED_ISSUER
                    + "&inheritanceID=" + AUTHZID);
        }

        @Test
        @DisplayName("should URL-encode each value so none can add or end a parameter")
        void shouldEncodeValues_whenHoldingReservedCharacters() {
            PcoiViewletLaunch launch = resolver.resolve(settings(), grant(VIEWLET, ISSUER, "FAKE id=1&2#3?"),
                    "FAKE topic&x=1/\u00E9+");

            assertThat(launch.launchUrl()).isEqualTo(VIEWLET + "?launch=FAKE+topic%26x%3D1%2F%C3%A9%2B"
                    + "&iss=" + ENCODED_ISSUER + "&inheritanceID=FAKE+id%3D1%262%233%3F");
            URI parsed = URI.create(launch.launchUrl());
            String[] parameters = parsed.getRawQuery().split("&");
            assertThat(parsed.getRawFragment()).isNull();
            assertThat(parameters).hasSize(3);
            assertThat(parameters[0]).startsWith("launch=");
            assertThat(parameters[1]).startsWith("iss=");
            assertThat(parameters[2]).startsWith("inheritanceID=");
        }

        @ValueSource(strings = {"https://viewlet.fake.example", "https://viewlet.fake.example/"})
        @DisplayName("should launch the root path as a single slash")
        @ParameterizedTest(name = "{0}")
        void shouldUseRootPath_whenAddressHasNoPath(String address) {
            PcoiViewletLaunch launch = resolve(grant(address, ISSUER, AUTHZID));

            assertThat(launch.path()).isEqualTo("/");
            assertThat(launch.endpoint()).isEqualTo(VIEWLET_ORIGIN + "/");
            assertThat(launch.launchUrl()).startsWith(VIEWLET_ORIGIN + "/?launch=" + TOPIC + "&");
        }

        @ValueSource(strings = {"/pcoi/", "/pcoi/consent/v1", "/~fake/pcoi.v1_a-b"})
        @DisplayName("should keep a plain path as it is, trailing slash included")
        @ParameterizedTest(name = "{0}")
        void shouldKeepPath_whenPlain(String path) {
            PcoiViewletLaunch launch = resolve(grant(VIEWLET_ORIGIN + path, ISSUER, AUTHZID));

            assertThat(launch.path()).isEqualTo(path);
            assertThat(launch.launchUrl()).startsWith(VIEWLET_ORIGIN + path + "?launch=");
        }

        @Test
        @DisplayName("should launch from the canonical origin when the address spells it in capitals or with port 443")
        void shouldCanonicaliseOrigin_whenSpelledDifferently() {
            PcoiViewletLaunch launch = resolve(grant("HTTPS://VIEWLET.FAKE.EXAMPLE:443/pcoi", ISSUER, AUTHZID));

            assertThat(launch.isUsable()).isTrue();
            assertThat(launch.origin()).isEqualTo(VIEWLET_ORIGIN);
            assertThat(launch.launchUrl()).startsWith(VIEWLET + "?launch=");
        }

        @Test
        @DisplayName("should keep a port that is not the default when the allowlist lists it")
        void shouldKeepPort_whenAllowlistedWithPort() {
            PcoiViewletLaunchResolver withPort = new PcoiViewletLaunchResolver(trustRoots(VIEWLET_ORIGIN + ":8443"));

            PcoiViewletLaunch launch = withPort.resolve(settings(),
                    grant(VIEWLET_ORIGIN + ":8443/pcoi", ISSUER, AUTHZID), TOPIC);

            assertThat(launch.origin()).isEqualTo(VIEWLET_ORIGIN + ":8443");
            assertThat(launch.launchUrl()).startsWith(VIEWLET_ORIGIN + ":8443/pcoi?launch=");
        }

        @Test
        @DisplayName("should trim the toolbar's address and issuer")
        void shouldTrimToolbarValues_beforeUse() {
            PcoiViewletLaunch launch = resolve(grant("  " + VIEWLET + " \n", " " + ISSUER + " ", AUTHZID));

            assertThat(launch.launchUrl()).isEqualTo(VIEWLET + "?launch=" + TOPIC + "&iss=" + ENCODED_ISSUER
                    + "&inheritanceID=" + AUTHZID);
        }

        @Test
        @DisplayName("should find the toolbar keys without regard to case")
        void shouldFindToolbarKeys_withoutRegardToCase() {
            OneIdLaunchParameters lowerCaseKeys = new OneIdLaunchParameters(
                    Map.of("pcoi_url", VIEWLET, "fhir_iss", ISSUER), AUTHZID, List.of());

            assertThat(resolve(lowerCaseKeys).isUsable()).isTrue();
        }

        @Test
        @DisplayName("should accept an address of 512 characters")
        void shouldAcceptAddress_whenExactly512Characters() {
            String longest = addressOfLength(VIEWLET_ORIGIN, 512);

            PcoiViewletLaunch launch = resolve(grant(longest, ISSUER, AUTHZID));

            assertThat(launch.isUsable()).isTrue();
            assertThat(launch.endpoint()).isEqualTo(longest);
        }

        @Test
        @DisplayName("should say there is no problem when the viewlet can be launched")
        void shouldReportNoProblem_whenLaunchable() {
            assertThat(resolver.problem(settings(), grant(VIEWLET, ISSUER, AUTHZID))).isEmpty();
        }

        @Test
        @DisplayName("should not show the launch address, the topic or the identifier in its text form")
        void shouldHideLaunchValues_inTextForm() {
            PcoiViewletLaunch launch = resolve(grant(VIEWLET, ISSUER, AUTHZID));

            assertThat(launch.toString()).contains(VIEWLET_ORIGIN).doesNotContain(TOPIC).doesNotContain(AUTHZID)
                    .doesNotContain("launch=");
        }
    }

    @Nested
    @DisplayName("why there is no launch")
    class Problems {

        @Test
        @DisplayName("should name a missing address when there is no grant, no entry, or a blank one")
        void shouldReportAddressMissing_whenNoUsableEntry() {
            assertThat(resolve(null).problem()).isEqualTo(PcoiViewletLaunch.Problem.ADDRESS_MISSING);
            assertThat(resolve(OneIdLaunchParameters.EMPTY).problem())
                    .isEqualTo(PcoiViewletLaunch.Problem.ADDRESS_MISSING);
            assertThat(resolve(grant(null, ISSUER, AUTHZID)).problem())
                    .isEqualTo(PcoiViewletLaunch.Problem.ADDRESS_MISSING);
            assertThat(resolve(grant("   ", ISSUER, AUTHZID)).problem())
                    .isEqualTo(PcoiViewletLaunch.Problem.ADDRESS_MISSING);
            assertThat(resolver.resolve(settings(null), grant(VIEWLET, ISSUER, AUTHZID), TOPIC).problem())
                    .isEqualTo(PcoiViewletLaunch.Problem.ADDRESS_MISSING);
        }

        @Test
        @DisplayName("should name a missing address when two spellings of the key hold different addresses")
        void shouldReportAddressMissing_whenKeyAmbiguous() {
            Map<String, String> toolbar = new LinkedHashMap<>();
            toolbar.put("pcoi_URL", VIEWLET);
            toolbar.put("Pcoi_Url", "https://other.fake.example/pcoi");
            toolbar.put("FHIR_iss", ISSUER);

            assertThat(resolve(new OneIdLaunchParameters(toolbar, AUTHZID, List.of())).problem())
                    .isEqualTo(PcoiViewletLaunch.Problem.ADDRESS_MISSING);
        }

        @ValueSource(strings = {"http://viewlet.fake.example/pcoi", "https://viewlet.fake.example/pcoi?x=1",
                "https://viewlet.fake.example/pcoi?", "https://viewlet.fake.example/pcoi#frame",
                "https://viewlet.fake.example/pcoi#", "https://FAKE-user@viewlet.fake.example/pcoi",
                "viewlet.fake.example/pcoi", "https:///pcoi", "https:viewlet.fake.example",
                "https://viewlet.fake.example/pc oi", "https://viewlet.fake.example//pcoi",
                "https://viewlet.fake.example/pcoi%20x", "https://viewlet.fake.example/pcoi;v=1",
                "https://viewlet.fake.example/caf\u00E9", "javascript:alert(1)"})
        @DisplayName("should refuse an address that is not a plain https address with a plain path")
        @ParameterizedTest(name = "{0}")
        void shouldReportAddressInvalid_whenNotPlainHttps(String address) {
            assertThat(resolve(grant(address, ISSUER, AUTHZID)).problem())
                    .isEqualTo(PcoiViewletLaunch.Problem.ADDRESS_INVALID);
        }

        @Test
        @DisplayName("should refuse an address longer than 512 characters")
        void shouldReportAddressInvalid_whenLongerThan512Characters() {
            assertThat(resolve(grant(addressOfLength(VIEWLET_ORIGIN, 513), ISSUER, AUTHZID)).problem())
                    .isEqualTo(PcoiViewletLaunch.Problem.ADDRESS_INVALID);
        }

        @ValueSource(strings = {"https://other.fake.example/pcoi", "https://viewlet.fake.example:8443/pcoi",
                "https://viewlet.fake.example.other.example/pcoi"})
        @DisplayName("should refuse an address whose origin the server does not allow")
        @ParameterizedTest(name = "{0}")
        void shouldReportOriginNotAllowed_whenOriginNotListed(String address) {
            assertThat(resolve(grant(address, ISSUER, AUTHZID)).problem())
                    .isEqualTo(PcoiViewletLaunch.Problem.ORIGIN_NOT_ALLOWED);
        }

        @Test
        @DisplayName("should refuse every address on a deployment that lists no viewlet origin")
        void shouldReportOriginNotAllowed_whenAllowlistEmpty() {
            PcoiViewletLaunchResolver none = new PcoiViewletLaunchResolver(new OneIdDeploymentTrustRoots("dep-fake",
                    Set.of(), Set.of(), null, null, null, null, false));

            assertThat(none.resolve(settings(), grant(VIEWLET, ISSUER, AUTHZID), TOPIC).problem())
                    .isEqualTo(PcoiViewletLaunch.Problem.ORIGIN_NOT_ALLOWED);
        }

        @NullAndEmptySource
        @ValueSource(strings = {" ", "http://fhir.fake.example/api", "fhir.fake.example/api",
                "https://FAKE-user@fhir.fake.example/api", "https://fhir.fake.example/api#x", "https:///api",
                "https://fhir.fake.example/a b", "javascript:alert(1)"})
        @DisplayName("should name a missing issuer when the toolbar has no plain https issuer")
        @ParameterizedTest(name = "[{0}]")
        void shouldReportIssuerMissing_whenNoPlainHttpsIssuer(String issuer) {
            assertThat(resolve(grant(VIEWLET, issuer, AUTHZID)).problem())
                    .isEqualTo(PcoiViewletLaunch.Problem.ISSUER_MISSING);
        }

        @Test
        @DisplayName("should accept an issuer of 512 characters and refuse one of 513")
        void shouldReportIssuerMissing_whenLongerThan512Characters() {
            assertThat(resolve(grant(VIEWLET, addressOfLength(ISSUER_ORIGIN, 512), AUTHZID)).isUsable()).isTrue();
            assertThat(resolve(grant(VIEWLET, addressOfLength(ISSUER_ORIGIN, 513), AUTHZID)).problem())
                    .isEqualTo(PcoiViewletLaunch.Problem.ISSUER_MISSING);
        }

        @NullAndEmptySource
        @ValueSource(strings = {" ", "\t"})
        @DisplayName("should name a missing authorisation when the grant holds no inheritance identifier")
        @ParameterizedTest(name = "[{0}]")
        void shouldReportAuthorizationMissing_whenNoInheritanceId(String authzid) {
            assertThat(resolve(grant(VIEWLET, ISSUER, authzid)).problem())
                    .isEqualTo(PcoiViewletLaunch.Problem.AUTHORIZATION_MISSING);
        }

        @Test
        @DisplayName("should report the first problem, checking address, origin, issuer and authorisation in turn")
        void shouldReportFirstProblem_inFixedOrder() {
            assertThat(resolve(grant(null, null, null)).problem())
                    .isEqualTo(PcoiViewletLaunch.Problem.ADDRESS_MISSING);
            assertThat(resolve(grant("http://viewlet.fake.example/pcoi", null, null)).problem())
                    .isEqualTo(PcoiViewletLaunch.Problem.ADDRESS_INVALID);
            assertThat(resolve(grant("https://other.fake.example/pcoi", null, null)).problem())
                    .isEqualTo(PcoiViewletLaunch.Problem.ORIGIN_NOT_ALLOWED);
            assertThat(resolve(grant(VIEWLET, null, null)).problem())
                    .isEqualTo(PcoiViewletLaunch.Problem.ISSUER_MISSING);
        }

        @Test
        @DisplayName("should give no address, origin or path with a problem")
        void shouldLeaveLaunchEmpty_whenUnusable() {
            PcoiViewletLaunch launch = resolve(grant(VIEWLET, ISSUER, null));

            assertThat(launch.isUsable()).isFalse();
            assertThat(launch.origin()).isNull();
            assertThat(launch.path()).isNull();
            assertThat(launch.launchUrl()).isNull();
            assertThat(launch.endpoint()).isNull();
        }

        @Test
        @DisplayName("should name the same problem before anything is sent")
        void shouldReportProblem_beforeLaunch() {
            assertThat(resolver.problem(settings(), grant(VIEWLET, ISSUER, null)))
                    .contains(PcoiViewletLaunch.Problem.AUTHORIZATION_MISSING);
            assertThat(resolver.problem(settings(), null)).contains(PcoiViewletLaunch.Problem.ADDRESS_MISSING);
        }

        @Test
        @DisplayName("should require the settings and the hub topic")
        void shouldRequireSettingsAndTopic_whenResolving() {
            OneIdLaunchParameters parameters = grant(VIEWLET, ISSUER, AUTHZID);

            assertThatThrownBy(() -> resolver.resolve(null, parameters, TOPIC))
                    .isInstanceOf(NullPointerException.class).hasMessage("settings");
            assertThatThrownBy(() -> resolver.resolve(settings(), parameters, null))
                    .isInstanceOf(NullPointerException.class).hasMessage("hubTopic");
            assertThatThrownBy(() -> new PcoiViewletLaunchResolver(null))
                    .isInstanceOf(NullPointerException.class).hasMessage("trustRoots");
        }
    }
}
