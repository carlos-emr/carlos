/**
 * Copyright (c) 2026. CARLOS EMR Project. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
package io.github.carlos_emr.carlos.webserv.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.when;

import java.util.Collections;
import java.util.List;

import io.github.carlos_emr.carlos.test.base.RestTestResponse;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.OscarLogManager;
import io.github.carlos_emr.carlos.managers.ProviderManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.CarlosRestTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * CXF local-transport endpoint tests for {@link ProviderService} using CXF local transport.
 *
 * <p>These tests verify path routing, JSON serialization, and HTTP status codes
 * for provider-related REST endpoints. All dependencies are mocked.</p>
 *
 * @since 2026-03-31
 * @see CarlosRestTestBase
 */
@Tag("unit")
@Tag("endpoint")
@Tag("rest")
@DisplayName("ProviderService REST endpoint tests")
class ProviderServiceEndpointTest extends CarlosRestTestBase {

    @Mock
    private ProviderDao mockProviderDao;

    @Mock
    private ProviderManager2 mockProviderManager;

    @Mock
    private OscarLogManager mockOscarLogManager;

    @Mock
    private DemographicManager mockDemographicManager;

    @Mock
    private SecurityInfoManager mockSecurityInfoManager;

    @Override
    protected Object getServiceBean() {
        ProviderService service = new ProviderService();
        injectDependency(service, "providerDao", mockProviderDao);
        injectDependency(service, "providerManager", mockProviderManager);
        injectDependency(service, "oscarLogManager", mockOscarLogManager);
        injectDependency(service, "demographicManager", mockDemographicManager);
        injectDependency(service, "securityInfoManager", mockSecurityInfoManager);
        return service;
    }

    private void grantAppointmentRead() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_appointment"), eq("r"), isNull()))
            .thenReturn(true);
    }

    private Provider createTestProvider(String providerNo, String firstName, String lastName) {
        Provider provider = new Provider();
        provider.setProviderNo(providerNo);
        provider.setFirstName(firstName);
        provider.setLastName(lastName);
        return provider;
    }

    /** Tests for GET /providerService/providers_json endpoint. */
    @Nested
    @DisplayName("GET /providerService/providers_json")
    class GetProvidersAsJSON {

        @Test
        @DisplayName("should return 200 with providers list as JSON")
        void shouldReturn200WithProviders_whenActiveProvidersExist() {
            Provider testProvider = createTestProvider("100", "John", "Smith");
            when(mockProviderDao.getActiveProviders()).thenReturn(List.of(testProvider));

            RestTestResponse response = request().path("/providerService/providers_json").get();

            assertThat(response.getStatus()).isEqualTo(200);
            var wireJson = responseJson(response);
            assertThat(wireJson.at("/total").intValue()).isEqualTo(1);
            assertThat(wireJson.at("/content").isArray()).isTrue();
            assertThat(wireJson.at("/content")).hasSize(1);
            assertThat(wireJson.at("/content/0/providerNo").textValue()).isEqualTo("100");
            assertThat(wireJson.at("/content/0/lastName").textValue()).isEqualTo("Smith");
            assertThat(wireJson.at("/content/0/firstName").textValue()).isEqualTo("John");
            assertThat(wireJson.at("/content/0/name").textValue()).isEqualTo("Smith, John");
        }

        @Test
        @DisplayName("should return 200 with empty list when no active providers")
        void shouldReturn200WithEmptyList_whenNoActiveProviders() {
            when(mockProviderDao.getActiveProviders()).thenReturn(Collections.emptyList());

            RestTestResponse response = request().path("/providerService/providers_json").get();

            assertThat(response.getStatus()).isEqualTo(200);
            var wireJson = responseJson(response);
            assertThat(wireJson.at("/total").intValue()).isEqualTo(0);
            assertThat(wireJson.at("/content").isArray()).isTrue();
            assertThat(wireJson.at("/content")).hasSize(0);
        }
    }

    /** Tests for GET /providerService/provider/me endpoint. */
    @Nested
    @DisplayName("GET /providerService/provider/me")
    class GetLoggedInProvider {

        @Test
        @DisplayName("should return 200 with provider JSON when logged in")
        void shouldReturn200WithProvider_whenProviderLoggedIn() {
            Provider testProvider = createTestProvider("100", "John", "Smith");
            when(mockLoggedInInfo.getLoggedInProvider()).thenReturn(testProvider);

            RestTestResponse response = request().path("/providerService/provider/me").get();

            assertThat(response.getStatus()).isEqualTo(200);
            var wireJson = responseJson(response);
            assertThat(wireJson.at("/providerNo").textValue()).isEqualTo("100");
            assertThat(wireJson.at("/lastName").textValue()).isEqualTo("Smith");
            assertThat(wireJson.at("/firstName").textValue()).isEqualTo("John");
            assertThat(wireJson.at("/id").textValue()).isEqualTo("100");
        }

        @Test
        @DisplayName("should return 404 when no provider logged in")
        void shouldReturn404_whenNoProviderLoggedIn() {
            when(mockLoggedInInfo.getLoggedInProvider()).thenReturn(null);

            RestTestResponse response = request().path("/providerService/provider/me").get();

            assertThat(response.getStatus()).isEqualTo(404);
            var wireJson = responseJson(response);
            assertThat(wireJson.at("/error").textValue()).isEqualTo("Provider not found");
        }
    }

    /** Tests for GET /providerService/getActiveTeams endpoint. */
    @Nested
    @DisplayName("GET /providerService/getActiveTeams")
    class GetActiveTeams {

        @Test
        @DisplayName("should return 200 with teams list")
        void shouldReturn200WithTeams_whenActiveTeamsExist() {
            grantAppointmentRead();
            when(mockProviderManager.getActiveTeams(any(LoggedInInfo.class)))
                .thenReturn(List.of("TeamA", "TeamB"));

            RestTestResponse response = request().path("/providerService/getActiveTeams").get();

            assertThat(response.getStatus()).isEqualTo(200);
            var wireJson = responseJson(response);
            assertThat(wireJson.at("/total").intValue()).isEqualTo(2);
            assertThat(wireJson.at("/content").isArray()).isTrue();
            assertThat(wireJson.at("/content")).hasSize(2);
            assertThat(wireJson.at("/content/0").textValue()).isEqualTo("TeamA");
            assertThat(wireJson.at("/content/1").textValue()).isEqualTo("TeamB");
        }

        @Test
        @DisplayName("should return 200 with empty list when no teams")
        void shouldReturn200WithEmptyList_whenNoActiveTeams() {
            grantAppointmentRead();
            when(mockProviderManager.getActiveTeams(any(LoggedInInfo.class)))
                .thenReturn(Collections.emptyList());

            RestTestResponse response = request().path("/providerService/getActiveTeams").get();

            assertThat(response.getStatus()).isEqualTo(200);
            var wireJson = responseJson(response);
            assertThat(wireJson.at("/total").intValue()).isEqualTo(0);
            assertThat(wireJson.at("/content").isArray()).isTrue();
            assertThat(wireJson.at("/content")).hasSize(0);
        }
    }
}
