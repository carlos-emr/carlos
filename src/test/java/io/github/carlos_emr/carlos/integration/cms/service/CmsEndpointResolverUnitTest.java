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
package io.github.carlos_emr.carlos.integration.cms.service;

import io.github.carlos_emr.carlos.integration.cms.dto.CmsEndpoint;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdDeploymentTrustRoots;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdLaunchParameters;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Reading the CMS address from the ONE ID toolbar: only a plain {@code https} address whose
 * origin the server lists is used.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("cms")
class CmsEndpointResolverUnitTest {

    private final OneIdDeploymentTrustRoots trustRoots = mock(OneIdDeploymentTrustRoots.class);
    private final CmsEndpointResolver resolver = new CmsEndpointResolver(trustRoots);

    private static OneIdLaunchParameters toolbar(String value) {
        return new OneIdLaunchParameters(Map.of("hub.url", value), null, List.of());
    }

    @Test
    @DisplayName("should keep the origin and base path of an allowed address")
    void shouldResolveAddress_whenOriginAllowed() {
        when(trustRoots.isAllowedGatewayUrl("https://cms.example.test")).thenReturn(true);

        CmsEndpoint endpoint = resolver.resolve("hub.url", toolbar("https://cms.example.test/api/cms/hub/"));

        assertThat(endpoint.isUsable()).isTrue();
        assertThat(endpoint.origin()).isEqualTo("https://cms.example.test");
        assertThat(endpoint.path()).isEqualTo("/api/cms/hub");
    }

    @Test
    @DisplayName("should refuse an address whose origin the server does not list")
    void shouldRefuseAddress_whenOriginNotListed() {
        when(trustRoots.isAllowedGatewayUrl(anyString())).thenReturn(false);
        assertThat(resolver.resolve("hub.url", toolbar("https://cms.example.test/hub")).problem())
                .isEqualTo(CmsEndpoint.Problem.ORIGIN_NOT_ALLOWED);
    }

    @Test
    @DisplayName("should report a missing key or value")
    void shouldReportMissing_whenNoValue() {
        assertThat(resolver.resolve("hub.url", OneIdLaunchParameters.EMPTY).problem())
                .isEqualTo(CmsEndpoint.Problem.ADDRESS_MISSING);
        assertThat(resolver.resolve(" ", toolbar("https://cms.example.test")).problem())
                .isEqualTo(CmsEndpoint.Problem.ADDRESS_MISSING);
        assertThat(resolver.resolve("other", toolbar("https://cms.example.test")).problem())
                .isEqualTo(CmsEndpoint.Problem.ADDRESS_MISSING);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "http://cms.example.test/hub",
            "https://cms.example.test/hub?x=1",
            "https://cms.example.test/hub#f",
            "https://user@cms.example.test/hub",
            "https://cms.example.test/a/../hub",
            "https://cms.example.test/a%2Fb",
            "https://cms.example.test/a b",
            "https://cms.example.test/a\\b",
            "not an address"})
    @DisplayName("should refuse an address that is not plain https with plain segments")
    void shouldRefuseAddress_whenNotPlain(String value) {
        when(trustRoots.isAllowedGatewayUrl(anyString())).thenReturn(true);
        assertThat(resolver.resolve("hub.url", toolbar(value)).problem())
                .isEqualTo(CmsEndpoint.Problem.ADDRESS_INVALID);
    }
}
