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

import java.util.List;

import io.github.carlos_emr.carlos.test.base.RestTestResponse;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;

import io.github.carlos_emr.carlos.managers.DrugLookUp;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.CarlosRestTestBase;
import io.github.carlos_emr.carlos.utility.XmlUtils;
import io.github.carlos_emr.carlos.webserv.rest.to.model.DrugSearchTo1;

/**
 * Spring MVC servlet endpoint tests for {@link RxLookupService}.
 *
 * @since 2026-03-31
 * @see CarlosRestTestBase
 */
@Tag("unit")
@Tag("endpoint")
@Tag("rest")
@DisplayName("RxLookupService REST endpoint tests")
class RxLookupServiceEndpointTest extends CarlosRestTestBase {
    @org.junit.jupiter.api.BeforeEach
    void authorizeFixture() {
        org.mockito.Mockito.when(mockSecurityInfoManager.hasPrivilege(
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.isNull())).thenReturn(true);
    }

    @Test
    void shouldRejectAccessBeforeLookup_whenPrivilegeIsDenied() {
        org.mockito.Mockito.when(mockSecurityInfoManager.hasPrivilege(
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.isNull())).thenReturn(false);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> request().path("/rxlookup/search").get())
                .hasRootCauseInstanceOf(SecurityException.class);
        org.mockito.Mockito.verify(mockSecurityInfoManager).hasPrivilege(
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.isNull());
        org.mockito.Mockito.verifyNoInteractions(mockDrugLookUpManager);
    }


    @Mock
    private SecurityInfoManager mockSecurityInfoManager;

    @Mock
    private DrugLookUp mockDrugLookUpManager;

    @Override
    protected Object getServiceBean() {
        RxLookupService service = new RxLookupService();
        injectDependency(service, "securityInfoManager", mockSecurityInfoManager);
        injectDependency(service, "drugLookUpManager", mockDrugLookUpManager);
        return service;
    }

    @Nested
    @DisplayName("POST /rxlookup/parse")
    class Parse {

        @ParameterizedTest
        @CsvSource({
                "application/json, application/json",
                "text/json, text/json",
                "application/x-json, application/x-json",
                "text/javascript, text/javascript",
                "application/vnd.carlos.rx+json, application/vnd.carlos.rx+json",
                "application/vnd.carlos.rx+json;charset=ISO-8859-1, application/vnd.carlos.rx+json"
        })
        void shouldPreserveFractionalWeeks_whenParsingJson(String accept, String mediaType) {
            try (RestTestResponse response = request().path("/rxlookup/parse").accept(accept)
                    .query("input", "Take 1 tablet BID for 1.5 weeks").post(null)) {
                assertThat(response.getStatus()).isEqualTo(200);
                assertThat(response.getMediaType().toString()).isEqualTo(mediaType);
                var drug = responseJson(response).path("drug");
                assertThat(drug.hasNonNull("duration")).isFalse();
                assertThat(drug.path("durationText").textValue()).isEqualTo("1.5");
                assertThat(drug.path("durationUnit").textValue()).isEqualTo("W");
                assertThat(drug.path("frequency").textValue()).isEqualTo("BID");
            }
        }

        @ParameterizedTest
        @ValueSource(strings = {"2", "2.0"})
        void shouldKeepIntegerDuration_whenCourseIsWhole(String duration) {
            try (RestTestResponse response = request().path("/rxlookup/parse")
                    .query("input", "Take 1 tablet BID for " + duration + " weeks").post(null)) {
                assertThat(response.getStatus()).isEqualTo(200);
                var drug = responseJson(response).path("drug");
                assertThat(drug.path("duration").isIntegralNumber()).isTrue();
                assertThat(drug.path("duration").intValue()).isEqualTo(2);
                assertThat(drug.has("durationText")).isFalse();
                assertThat(drug.path("durationUnit").textValue()).isEqualTo("W");
            }
        }

        @ParameterizedTest
        @ValueSource(strings = {"application/xml", "text/xml", "application/vnd.carlos.rx+xml"})
        void shouldPreserveFractionalWeeks_whenParsingXml(String mediaType) throws Exception {
            try (RestTestResponse response = request().path("/rxlookup/parse").accept(mediaType)
                    .query("input", "Take 1 tablet BID for .5 weeks").post(null)) {
                assertThat(response.getStatus()).isEqualTo(200);
                assertThat(response.getMediaType().toString()).isEqualTo(mediaType);
                var document = XmlUtils.toDocument(response.readEntity(String.class));
                assertThat(document.getElementsByTagName("duration").getLength()).isZero();
                assertThat(document.getElementsByTagName("durationText").item(0).getTextContent()).isEqualTo("0.5");
                assertThat(document.getElementsByTagName("durationUnit").item(0).getTextContent()).isEqualTo("W");
            }
        }
    }

    @Nested
    @DisplayName("GET /rxlookup/search")
    class Search {

        @Test
        @DisplayName("should return 200 with drug search results")
        void shouldReturn200_whenDrugsFound() {
            DrugSearchTo1 drug = new DrugSearchTo1();
            drug.setName("Aspirin");
            when(mockDrugLookUpManager.search("aspirin")).thenReturn(List.of(drug));

            RestTestResponse response = request().path("/rxlookup/search")
                .query("string", "aspirin")
                .get();

            assertThat(response.getStatus()).isEqualTo(200);
            var wireJson = responseJson(response);
            assertThat(wireJson.at("/success").booleanValue()).isTrue();
            assertThat(wireJson.at("/drugs")).hasSize(1);
            assertThat(wireJson.at("/drugs/0/name").textValue()).isEqualTo("Aspirin");
        }

        @Test
        @DisplayName("should return 200 with failure when no drugs found")
        void shouldReturn200WithFailure_whenNoDrugsFound() {
            when(mockDrugLookUpManager.search("nonexistent")).thenReturn(null);

            RestTestResponse response = request().path("/rxlookup/search")
                .query("string", "nonexistent")
                .get();

            assertThat(response.getStatus()).isEqualTo(200);
            var wireJson = responseJson(response);
            assertThat(wireJson.at("/success").booleanValue()).isFalse();
            assertThat(wireJson.at("/message").textValue()).isEqualTo("Failed to find drugs that match: nonexistent");
        }
    }

    @Nested
    @DisplayName("GET /rxlookup/details")
    class Details {

        @Test
        void shouldReturn400BeforeLookup_whenMedicationDetailPreferenceIsInvalid() {
            try (RestTestResponse response = request().path("/rxlookup/details").query("id", "42")
                    .query("includeMedicationDetails", "sometimes").get()) {
                assertThat(response.getStatus()).isEqualTo(400);
            }
            org.mockito.Mockito.verifyNoInteractions(mockDrugLookUpManager);
        }

        @Test
        @DisplayName("should return 200 with drug details")
        void shouldReturn200_whenDrugFound() throws Exception {
            DrugSearchTo1 drug = new DrugSearchTo1();
            drug.setName("Aspirin");
            when(mockDrugLookUpManager.details("12345")).thenReturn(drug);

            RestTestResponse response = request().path("/rxlookup/details")
                .query("id", "12345")
                .get();

            assertThat(response.getStatus()).isEqualTo(200);
            var wireJson = responseJson(response);
            assertThat(wireJson.at("/success").booleanValue()).isTrue();
            assertThat(wireJson.at("/drugs")).hasSize(1);
            assertThat(wireJson.at("/drugs/0/name").textValue()).isEqualTo("Aspirin");
        }

        @Test
        @DisplayName("should return 200 with failure when drug not found")
        void shouldReturn200WithFailure_whenDrugNotFound() throws Exception {
            when(mockDrugLookUpManager.details("99999")).thenReturn(null);

            RestTestResponse response = request().path("/rxlookup/details")
                .query("id", "99999")
                .get();

            assertThat(response.getStatus()).isEqualTo(200);
            var wireJson = responseJson(response);
            assertThat(wireJson.at("/success").booleanValue()).isFalse();
            assertThat(wireJson.at("/message").textValue()).isEqualTo("Failed to find drugs that have an id: 99999");
        }
    }
}
