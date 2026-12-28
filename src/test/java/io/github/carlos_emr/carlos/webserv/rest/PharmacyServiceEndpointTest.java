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
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.util.Collections;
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

import io.github.carlos_emr.carlos.commn.dao.PharmacyInfoDao;
import io.github.carlos_emr.carlos.commn.model.PharmacyInfo;
import io.github.carlos_emr.carlos.test.base.CarlosRestTestBase;

/**
 * CXF local-transport endpoint tests for {@link PharmacyService} using CXF local transport.
 *
 * @since 2026-03-31
 * @see CarlosRestTestBase
 */
@Tag("unit")
@Tag("endpoint")
@Tag("rest")
@DisplayName("PharmacyService REST endpoint tests")
class PharmacyServiceEndpointTest extends CarlosRestTestBase {

    @Mock
    private PharmacyInfoDao mockPharmacyInfoDao;

    @Test
    void shouldPreserveXml_whenPharmacyClientRequestsIt() throws Exception {
        PharmacyInfo pharmacy = new PharmacyInfo();
        pharmacy.setId(1);
        pharmacy.setName("Legacy XML Pharmacy");
        when(mockPharmacyInfoDao.find((Object) 1)).thenReturn(pharmacy);
        try (RestTestResponse response = request().path("/pharmacies/1")
                .replaceHeader("Accept", "application/xml").get()) {
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.getMediaType().toString()).startsWith("application/xml");
            var xml = io.github.carlos_emr.carlos.utility.XmlUtils.toDocument(response.readEntity(String.class));
            assertThat(xml.getElementsByTagName("name").item(0).getTextContent()).isEqualTo("Legacy XML Pharmacy");
        }
    }

    /**
     * A caller that states no preference must keep the representation it had before JSON was
     * advertised. The inherited {@code AbstractServiceImpl} contract was XML-only, so XML stays
     * first in the class-level {@code @Produces}: listing JSON first would silently re-point every
     * legacy {@code Accept: *}{@code /*} client at a different format.
     */
    @Test
    void shouldStillDefaultToXml_whenTheClientStatesNoPreference() throws Exception {
        PharmacyInfo pharmacy = new PharmacyInfo();
        pharmacy.setId(1);
        pharmacy.setName("Legacy XML Pharmacy");
        when(mockPharmacyInfoDao.find((Object) 1)).thenReturn(pharmacy);
        try (RestTestResponse response = request().path("/pharmacies/1")
                .replaceHeader("Accept", "*/*").get()) {
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.getMediaType().toString()).startsWith("application/xml");
        }
    }

    @Override
    protected Object getServiceBean() {
        var security = authorizeEndpoint("r", "_rx");
        grantEndpointPrivileges(security, "w", "_rx");
        return new PharmacyService(mockPharmacyInfoDao, security);
    }

    @Nested
    @DisplayName("GET /pharmacies/")
    class GetPharmacies {

        @ParameterizedTest
        @ValueSource(strings = {"application/json", "application/xml"})
        void shouldPreserveActiveAndInactiveStatuses_whenListingTheDirectory(String mediaType) throws Exception {
            PharmacyInfo inactive = new PharmacyInfo();
            inactive.setId(201);
            inactive.setName("Synthetic inactive pharmacy");
            inactive.setStatus('0');
            PharmacyInfo active = new PharmacyInfo();
            active.setId(202);
            active.setName("Synthetic active pharmacy");
            active.setStatus('1');
            when(mockPharmacyInfoDao.findAll(0, 2)).thenReturn(List.of(inactive, active));

            try (RestTestResponse response = request().path("/pharmacies/").query("offset", 0).query("limit", 2)
                    .replaceHeader("Accept", mediaType).get()) {
                assertThat(response.getStatus()).isEqualTo(200);
                if ("application/json".equals(mediaType)) {
                    var rows = responseJson(response).at("/Item");
                    assertThat(rows).hasSize(2);
                    assertThat(rows.get(0).get("id").intValue()).isEqualTo(201);
                    assertThat(rows.get(0).get("status").textValue()).isEqualTo("0");
                    assertThat(rows.get(1).get("id").intValue()).isEqualTo(202);
                    assertThat(rows.get(1).get("status").textValue()).isEqualTo("1");
                } else {
                    var xml = io.github.carlos_emr.carlos.utility.XmlUtils.toDocument(response.readEntity(String.class));
                    var statuses = xml.getElementsByTagName("status");
                    assertThat(statuses.getLength()).isEqualTo(2);
                    assertThat(statuses.item(0).getTextContent()).isEqualTo("0");
                    assertThat(statuses.item(1).getTextContent()).isEqualTo("1");
                }
                verify(mockPharmacyInfoDao).findAll(0, 2);
            }
        }

        @ParameterizedTest
        @CsvSource({"0,5001", "0,2147483647", "0,-1", "-1,10"})
        @DisplayName("should return 400 without querying for invalid pagination")
        void shouldReturn400_whenPaginationIsInvalid(int offset, int limit) {
            try (RestTestResponse response = request().path("/pharmacies/")
                    .query("offset", offset).query("limit", limit).get()) {
                assertThat(response.getStatus()).isEqualTo(400);
                verifyNoInteractions(mockPharmacyInfoDao);
            }
        }

        @ParameterizedTest
        @CsvSource({"0,0", "0,1", "0,5000", "2147483647,10"})
        @DisplayName("should preserve supported pagination boundaries")
        void shouldReturn200_whenPaginationIsWithinBounds(int offset, int limit) {
            when(mockPharmacyInfoDao.findAll(offset, limit)).thenReturn(Collections.emptyList());
            try (RestTestResponse response = request().path("/pharmacies/")
                    .query("offset", offset).query("limit", limit).get()) {
                assertThat(response.getStatus()).isEqualTo(200);
                verify(mockPharmacyInfoDao).findAll(offset, limit);
            }
        }

        @Test
        @DisplayName("should return 200 with pharmacy list")
        void shouldReturn200_whenPharmaciesExist() {
            PharmacyInfo pharmacy = new PharmacyInfo();
            pharmacy.setId(1);
            pharmacy.setName("Test Pharmacy");
            when(mockPharmacyInfoDao.findAll(any(), any())).thenReturn(List.of(pharmacy));

            RestTestResponse response = request().path("/pharmacies/").get();

            assertThat(response.getStatus()).isEqualTo(200);
            var wireJson = responseJson(response);
            assertThat(wireJson.at("/total").intValue()).isEqualTo(0);
            assertThat(wireJson.at("/Item").isArray()).isTrue();
            assertThat(wireJson.at("/Item")).hasSize(1);
            assertThat(wireJson.at("/Item/0/id").intValue()).isEqualTo(1);
            assertThat(wireJson.at("/Item/0/name").textValue()).isEqualTo("Test Pharmacy");
        }

        @Test
        @DisplayName("should return 200 with empty list when no pharmacies")
        void shouldReturn200WithEmptyList_whenNoPharmaciesExist() {
            when(mockPharmacyInfoDao.findAll(any(), any())).thenReturn(Collections.emptyList());

            RestTestResponse response = request().path("/pharmacies/").get();

            assertThat(response.getStatus()).isEqualTo(200);
            var wireJson = responseJson(response);
            assertThat(wireJson.at("/total").intValue()).isEqualTo(0);
            assertThat(wireJson.at("/Item").isArray()).isTrue();
            assertThat(wireJson.at("/Item")).hasSize(0);
            verify(mockPharmacyInfoDao).findAll(null, null);
        }
    }

    @Nested
    @DisplayName("GET /pharmacies/{pharmacyId}")
    class GetPharmacy {

        @Test
        @DisplayName("should return 200 with pharmacy details")
        void shouldReturn200_whenPharmacyFound() {
            PharmacyInfo pharmacy = new PharmacyInfo();
            pharmacy.setId(1);
            pharmacy.setName("Downtown Pharmacy");
            when(mockPharmacyInfoDao.find((Object) 1)).thenReturn(pharmacy);

            RestTestResponse response = request().path("/pharmacies/1").get();

            assertThat(response.getStatus()).isEqualTo(200);
            var wireJson = responseJson(response);
            assertThat(wireJson.at("/id").intValue()).isEqualTo(1);
            assertThat(wireJson.at("/name").textValue()).isEqualTo("Downtown Pharmacy");
        }
    }

    @Nested
    @DisplayName("DELETE /pharmacies/{pharmacyId}")
    class DeletePharmacy {

        @Test
        @DisplayName("should return 200 when pharmacy soft-deleted")
        void shouldReturn200_whenPharmacySoftDeleted() {
            PharmacyInfo pharmacy = new PharmacyInfo();
            pharmacy.setId(1);
            pharmacy.setName("Old Pharmacy");
            when(mockPharmacyInfoDao.find((Object) 1)).thenReturn(pharmacy);
            when(mockPharmacyInfoDao.saveEntity(any(PharmacyInfo.class))).thenReturn(pharmacy);

            RestTestResponse response = request().path("/pharmacies/1").delete();

            assertThat(response.getStatus()).isEqualTo(200);
            var wireJson = responseJson(response);
            assertThat(wireJson.at("/id").intValue()).isEqualTo(1);
            assertThat(wireJson.at("/name").textValue()).isEqualTo("Old Pharmacy");
            assertThat(wireJson.at("/status").textValue()).isEqualTo("0");
        }
    }
}
