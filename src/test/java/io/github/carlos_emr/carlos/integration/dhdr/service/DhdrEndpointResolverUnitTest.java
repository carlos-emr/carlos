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

import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrEndpoint;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrQueryProfile;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchDefault;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSettings;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdDeploymentTrustRoots;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdLaunchParameters;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The address of a DHDR search, built from the FHIR issuer the ONE ID toolbar returned and the
 * endpoint value an administrator configured (DHDR01.02), and every reason none can be built.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("dhdr")
class DhdrEndpointResolverUnitTest {

    private final DhdrEndpointResolver resolver = new DhdrEndpointResolver(new OneIdDeploymentTrustRoots(
            "dep-fake", Set.of("https://login.pst.oneid.ehealthontario.ca"), Set.of("https://fhir.example.test"),
            null, null, null, null, false));

    private static DhdrSettings settings(String endpointValue) {
        return new DhdrSettings(true, "DHDR", DhdrQueryProfile.DOCUMENT_BUNDLE_2025, endpointValue, "FHIR_iss",
                "PCOI_url", "hub.url", List.of(), DhdrSearchDefault.STANDARD, LocalDate.of(1900, 1, 1), 50, 1000,
                120, 300, null, null, null, 1L);
    }

    private static OneIdLaunchParameters toolbar(String issuer) {
        return new OneIdLaunchParameters(issuer == null ? Map.of() : Map.of("fhir_iss", issuer), null, List.of());
    }

    @Test
    @DisplayName("should join the issuer's path and the endpoint value under the issuer's origin")
    void shouldBuildEndpoint_fromIssuerAndValue() {
        DhdrEndpoint endpoint = resolver.resolve(settings("dhdr/Bundle"), toolbar("https://FHIR.example.test/api/v1/"));

        assertThat(endpoint.isUsable()).isTrue();
        assertThat(endpoint.origin()).isEqualTo("https://fhir.example.test");
        assertThat(endpoint.path()).isEqualTo("/api/v1/dhdr/Bundle");
    }

    @Test
    @DisplayName("should accept an issuer with no path")
    void shouldBuildEndpoint_forBareOrigin() {
        DhdrEndpoint endpoint = resolver.resolve(settings("Bundle"), toolbar("https://fhir.example.test"));

        assertThat(endpoint.path()).isEqualTo("/Bundle");
    }

    @Test
    @DisplayName("should name a missing endpoint value or one that is not a plain relative path")
    void shouldRefuse_forBadEndpointValue() {
        assertThat(resolver.resolve(settings(null), toolbar("https://fhir.example.test")).problem())
                .isEqualTo(DhdrEndpoint.Problem.ENDPOINT_VALUE_MISSING);
        for (String bad : new String[] {"/dhdr", "../dhdr", "dhdr/../x", "dhdr?x=1", "dhdr//x", "dhdr/"}) {
            assertThat(resolver.resolve(settings(bad), toolbar("https://fhir.example.test")).problem())
                    .as(bad).isEqualTo(DhdrEndpoint.Problem.ENDPOINT_VALUE_INVALID);
        }
    }

    @Test
    @DisplayName("should name a missing issuer")
    void shouldRefuse_whenIssuerMissing() {
        assertThat(resolver.resolve(settings("dhdr"), toolbar(null)).problem())
                .isEqualTo(DhdrEndpoint.Problem.ISSUER_MISSING);
        assertThat(resolver.resolve(settings("dhdr"), toolbar(" ")).problem())
                .isEqualTo(DhdrEndpoint.Problem.ISSUER_MISSING);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"http://fhir.example.test/api", "https://user@fhir.example.test/api",
            "https://fhir.example.test/api?x=1", "https://fhir.example.test/api#x", "https://fhir.example.test/a/../b",
            "https://fhir.example.test/a b", "fhir.example.test/api", "https://fhir.example.test/a\\b"})
    @DisplayName("should refuse an issuer that is not a plain https address")
    void shouldRefuse_forInvalidIssuer(String issuer) {
        assertThat(resolver.resolve(settings("dhdr"), toolbar(issuer)).problem())
                .isEqualTo(DhdrEndpoint.Problem.ISSUER_INVALID);
    }

    @Test
    @DisplayName("should refuse an issuer whose origin the server does not allow")
    void shouldRefuse_forOriginNotAllowed() {
        assertThat(resolver.resolve(settings("dhdr"), toolbar("https://other.example.test/api")).problem())
                .isEqualTo(DhdrEndpoint.Problem.ORIGIN_NOT_ALLOWED);
        assertThat(resolver.resolve(settings("dhdr"), toolbar("https://fhir.example.test:8443/api")).problem())
                .isEqualTo(DhdrEndpoint.Problem.ORIGIN_NOT_ALLOWED);
    }
}
