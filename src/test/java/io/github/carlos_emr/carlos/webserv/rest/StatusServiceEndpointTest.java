/**
 * Copyright (c) 2026. CARLOS EMR Project. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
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
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.webserv.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.test.base.RestTestResponse;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;

import io.github.carlos_emr.carlos.PMmodule.service.ProviderManager;
import io.github.carlos_emr.carlos.test.base.CarlosRestTestBase;

/**
 * Spring MVC servlet endpoint tests for {@link StatusService}.
 *
 * @since 2026-03-31
 * @see CarlosRestTestBase
 */
@Tag("unit")
@Tag("endpoint")
@Tag("rest")
@DisplayName("StatusService REST endpoint tests")
class StatusServiceEndpointTest extends CarlosRestTestBase {

    @Mock
    private ProviderManager mockProviderManager;

    @Override
    protected Object getServiceBean() {
        StatusService service = new StatusService();
        injectDependency(service, "providerManager", mockProviderManager);
        return service;
    }

    @ParameterizedTest
    @ValueSource(strings = {"/status/checkIfAuthed", "/status/checkIfAuthed.json"})
    @DisplayName("should return 200 with provider number when authenticated")
    void shouldReturn200WithProviderNo_whenAuthenticated(String path) {
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("999998");

        try (RestTestResponse response = request().path(path).get()) {
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.getMediaType().getSubtype()).isEqualTo("json");
            assertThat(response.readEntity(String.class)).contains("999998");
        }
    }
}
