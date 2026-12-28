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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Collections;
import java.util.List;

import io.github.carlos_emr.carlos.test.base.RestTestEntity;
import io.github.carlos_emr.carlos.test.base.RestTestResponse;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.model.ConsentType;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.OscarLogManager;
import io.github.carlos_emr.carlos.managers.PatientConsentManager;
import io.github.carlos_emr.carlos.managers.ProviderManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.CarlosRestTestBase;
import io.github.carlos_emr.carlos.webserv.rest.to.model.ConsentTypeTo1;

/**
 * CXF local-transport endpoint tests for {@link ConsentService} using CXF local transport.
 *
 * <p>The fixture grants exactly what each endpoint checks ({@code _demographic} read for the
 * catalogue reads, {@code _admin} write for adding a type); the deny tests reset the grants and
 * expect a 403 before the consent manager is touched (#2798).</p>
 *
 * @since 2026-03-31
 * @see CarlosRestTestBase
 */
@Tag("unit")
@Tag("endpoint")
@Tag("rest")
@DisplayName("ConsentService REST endpoint tests")
class ConsentServiceEndpointTest extends CarlosRestTestBase {

    @Mock
    private ProviderDao mockProviderDao;

    @Mock
    private ProviderManager2 mockProviderManager;

    @Mock
    private OscarLogManager mockOscarLogManager;

    @Mock
    private DemographicManager mockDemographicManager;

    @Mock
    private PatientConsentManager mockPatientConsentManager;

    private SecurityInfoManager security;

    @Override
    protected Object getServiceBean() {
        security = authorizeEndpoint("r", "_demographic");
        grantEndpointPrivileges(security, "w", "_admin");
        ConsentService service = new ConsentService();
        injectDependency(service, "securityInfoManager", security);
        injectDependency(service, "providerDao", mockProviderDao);
        injectDependency(service, "providerManager", mockProviderManager);
        injectDependency(service, "oscarLogManager", mockOscarLogManager);
        injectDependency(service, "demographicManager", mockDemographicManager);
        injectDependency(service, "patientConsentManager", mockPatientConsentManager);
        return service;
    }

    @Nested
    @DisplayName("GET /consentService/consentTypes")
    class GetActiveConsentTypes {

        @Test
        @DisplayName("should return 200 with consent types")
        void shouldReturn200_whenConsentTypesExist() {
            ConsentType ct = new ConsentType();
            ct.setId(1);
            ct.setName("Informed Consent");
            ct.setActive(true);
            when(mockPatientConsentManager.getActiveConsentTypes()).thenReturn(List.of(ct));

            RestTestResponse response = request().path("/consentService/consentTypes").get();

            assertThat(response.getStatus()).isEqualTo(200);
            var wireJson = responseJson(response);
            assertThat(wireJson.at("/total").intValue()).isEqualTo(1);
            assertThat(wireJson.at("/content").isArray()).isTrue();
            assertThat(wireJson.at("/content")).hasSize(1);
            assertThat(wireJson.at("/content/0/id").intValue()).isEqualTo(1);
            assertThat(wireJson.at("/content/0/name").textValue()).isEqualTo("Informed Consent");
        }

        @Test
        @DisplayName("should return 200 with empty list when no consent types")
        void shouldReturn200WithEmptyList_whenNoConsentTypes() {
            when(mockPatientConsentManager.getActiveConsentTypes()).thenReturn(Collections.emptyList());

            RestTestResponse response = request().path("/consentService/consentTypes").get();

            assertThat(response.getStatus()).isEqualTo(200);
            var wireJson = responseJson(response);
            assertThat(wireJson.at("/total").intValue()).isEqualTo(0);
            assertThat(wireJson.at("/content").isArray()).isTrue();
            assertThat(wireJson.at("/content")).hasSize(0);
        }

        @Test
        @DisplayName("should return 403 without reading the catalogue when demographic read is denied")
        void shouldReturn403_whenDemographicReadDenied() {
            reset(security);
            grantEndpointPrivileges(security, "w", "_admin");

            RestTestResponse response = request().path("/consentService/consentTypes").get();

            assertThat(response.getStatus()).isEqualTo(403);
            verifyNoInteractions(mockPatientConsentManager);
        }
    }

    @Nested
    @DisplayName("GET /consentService/consentType/{id}")
    class GetConsentType {

        @Test
        @DisplayName("should return 200 with consent type when found")
        void shouldReturn200_whenConsentTypeFound() {
            ConsentType ct = new ConsentType();
            ct.setId(1);
            ct.setName("Test Consent");
            ct.setActive(true);
            when(mockPatientConsentManager.getConsentTypeByConsentTypeId(1)).thenReturn(ct);

            RestTestResponse response = request().path("/consentService/consentType/1").get();

            assertThat(response.getStatus()).isEqualTo(200);
            var wireJson = responseJson(response);
            assertThat(wireJson.at("/id").intValue()).isEqualTo(1);
            assertThat(wireJson.at("/name").textValue()).isEqualTo("Test Consent");
        }

        @Test
        @DisplayName("should return 404 when consent type not found")
        void shouldReturn404_whenConsentTypeNotFound() {
            when(mockPatientConsentManager.getConsentTypeByConsentTypeId(999)).thenReturn(null);

            RestTestResponse response = request().path("/consentService/consentType/999").get();

            assertThat(response.getStatus()).isEqualTo(404);
        }

        @Test
        @DisplayName("should return 403, not 404, for any id when demographic read is denied")
        void shouldReturn403_whenDemographicReadDenied() {
            reset(security);

            RestTestResponse response = request().path("/consentService/consentType/999").get();

            assertThat(response.getStatus()).isEqualTo(403);
            verifyNoInteractions(mockPatientConsentManager);
        }
    }

    @Nested
    @DisplayName("POST /consentService/consentType")
    class AddConsentType {

        @Test
        @DisplayName("should return 200 when consent type added successfully")
        void shouldReturn200_whenConsentTypeAdded() {
            ConsentTypeTo1 input = new ConsentTypeTo1();
            input.setName("New Consent");
            input.setDescription("Test description");
            input.setType("1");
            input.setActive(true);

            RestTestResponse response = request().path("/consentService/consentType")
                .post(RestTestEntity.json(input));

            assertThat(response.getStatus()).isEqualTo(200);
            var wireJson = responseJson(response);
            assertThat(wireJson.at("/body").textValue()).isEqualTo("Consent type added successfully.");
            assertThat(wireJson.at("/status").textValue()).isEqualTo("SUCCESS");
        }

        @Test
        @DisplayName("should return 403 without saving when only demographic read is granted")
        void shouldReturn403_whenAdminWriteNotGranted() {
            reset(security);
            grantEndpointPrivileges(security, "r", "_demographic", "_admin");
            ConsentTypeTo1 input = new ConsentTypeTo1();
            input.setName("New Consent");
            input.setType("1");
            input.setActive(true);

            RestTestResponse response = request().path("/consentService/consentType")
                .post(RestTestEntity.json(input));

            assertThat(response.getStatus()).isEqualTo(403);
            verifyNoInteractions(mockPatientConsentManager);
        }

        @Test
        @DisplayName("should return 403, not a server error, when the user lacks admin write privilege")
        void shouldReturn403_whenAdminWriteDenied() {
            ConsentTypeTo1 input = new ConsentTypeTo1();
            input.setName("New Consent");
            input.setDescription("Test description");
            input.setType("1");
            input.setActive(true);
            when(mockPatientConsentManager.addConsentType(any(), any()))
                .thenThrow(new SecurityException("missing required sec object (_admin)"));

            RestTestResponse response = request().path("/consentService/consentType")
                .post(RestTestEntity.json(input));

            assertThat(response.getStatus()).isEqualTo(403);
        }
    }
}
