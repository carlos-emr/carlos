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
 * Modifications made by CARLOS Contributors in 2026: enforce CDS maintenance and disclosure compatibility.
 */
package io.github.carlos_emr.carlos.webserv.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import java.util.Collections;
import java.util.List;

import io.github.carlos_emr.carlos.test.base.RestTestResponse;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;

import io.github.carlos_emr.carlos.commn.model.Prevention;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.prevention.PreventionDateService;
import io.github.carlos_emr.carlos.managers.PreventionManager;
import io.github.carlos_emr.carlos.test.base.CarlosRestTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.rest.to.PreventionResponse;

/**
 * CXF local-transport endpoint tests for {@link PreventionService} using CXF local transport.
 *
 * @since 2026-03-31
 * @see CarlosRestTestBase
 */
@Tag("unit")
@Tag("endpoint")
@Tag("rest")
@DisplayName("PreventionService REST endpoint tests")
class PreventionServiceEndpointTest extends CarlosRestTestBase {

    @Mock
    private PreventionManager mockPreventionManager;
    @Mock
    private PartialDateDao partialDateDao;
    @Mock
    private io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsLegacyProjectionService projections;

    @Override
    protected Object getServiceBean() {
        return new PreventionService(mockPreventionManager, new PreventionDateService(partialDateDao), projections);
    }

    @Test
    void shouldReturnExplicitConflict_whenStructuredImmunizationsCannotBeProjected() {
        when(mockPreventionManager.getPreventionsByDemographicNo(any(LoggedInInfo.class), eq(123))).thenReturn(List.of());
        org.mockito.Mockito.doThrow(io.github.carlos_emr.carlos.webserv.rest.util.RestHttpException.text(409, "Structured projection requires review"))
                .when(projections).requireRestSupported(123,java.util.Set.of("Immunizations"));
        RestTestResponse response=request().path("/preventions/active/precision").query("demographicNo",123).get();
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.readEntity(String.class)).contains("requires review");
    }

    @Test
    void shouldReturnBothRows_whenOneOutcomeIsUnknown() {
        Prevention unknown = partialRecord();
        org.springframework.test.util.ReflectionTestUtils.setField(unknown, "refused", null);
        Prevention given = new Prevention();
        given.setPreventionType("HepB");
        given.setPreventionDate(java.sql.Date.valueOf("2025-02-03"));
        when(mockPreventionManager.getPreventionsByDemographicNo(any(LoggedInInfo.class), eq(123)))
                .thenReturn(List.of(unknown, given));

        for (String path : List.of("/preventions/active", "/preventions/active/precision")) {
            RestTestResponse response = request().path(path).query("demographicNo", 123).get();
            assertThat(response.getStatus()).isEqualTo(200);
            var rows = responseJson(response).path("preventions");
            assertThat(rows).hasSize(2);
            assertThat(rows.get(0).path("statusUnknown").asBoolean()).isTrue();
            if (path.endsWith("/precision")) {
                assertThat(rows.get(0).path("preventionDate").isNull()).isTrue();
                assertThat(rows.get(0).at("/preventionDateInfo/precision").asText()).isEqualTo("YEAR");
                assertThat(rows.get(0).at("/preventionDateInfo/originalValue").asText()).isEqualTo("2019");
            } else {
                assertThat(rows.get(0).path("preventionDate").asLong()).isEqualTo(unknown.getPreventionDate().getTime());
            }
            assertThat(rows.get(0).path("refused").asBoolean()).isFalse();
            assertThat(rows.get(0).path("ineligible").asBoolean()).isFalse();
            assertThat(rows.get(1).has("statusUnknown")).isFalse();
            assertThat(rows.get(1).path("preventionType").asText()).isEqualTo("HepB");
        }
    }

    @Test
    void shouldKeepLegacyAnchorPayload_forNativeYearOnlyPrevention() {
        Prevention record = partialRecord();
        when(mockPreventionManager.getPreventionsByDemographicNo(any(LoggedInInfo.class), eq(123)))
                .thenReturn(List.of(record));
        RestTestResponse response = request().path("/preventions/active").query("demographicNo", 123).get();
        assertThat(response.getStatus()).isEqualTo(200);
        var expected = new io.github.carlos_emr.carlos.webserv.rest.to.model.PreventionTo1();
        expected.setId(41);
        expected.setPreventionType("Td");
        expected.setPreventionDate(java.sql.Date.valueOf("2019-01-01"));
        expected.setDeleted(false);
        // Retain the legacy clinical anchor while correcting flags and original timestamps.
        var actual = (com.fasterxml.jackson.databind.node.ObjectNode) responseJson(response).at("/preventions/0");
        var golden = (com.fasterxml.jackson.databind.node.ObjectNode) createTestObjectMapper().valueToTree(expected);
        golden.put("creationDate", record.getCreationDate().getTime());
        assertThat(actual).isEqualTo(golden);
    }

    @Test
    void shouldRefuseLegacyDateOnlyResponse_forExistingPartialHistory() {
        Prevention record = partialRecord();
        markImported(record);
        when(mockPreventionManager.getPreventionsByDemographicNo(any(LoggedInInfo.class), eq(123)))
                .thenReturn(List.of(record));
        RestTestResponse response = request().path("/preventions/active").query("demographicNo", 123).get();
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.readEntity(String.class)).contains("precision-aware", "/precision");
    }

    @Test
    void shouldRetainPartialAndUnknownRecords_inPrecisionResponse() {
        Prevention partial = partialRecord();
        Prevention undated = new Prevention();
        undated.setPreventionType("Td");
        when(mockPreventionManager.getPreventionsByDemographicNo(any(LoggedInInfo.class), eq(123)))
                .thenReturn(List.of(partial, undated));
        RestTestResponse response = request().path("/preventions/active/precision").query("demographicNo", 123).get();
        assertThat(response.getStatus()).isEqualTo(200);
        var json = responseJson(response);
        assertThat(json.at("/preventions")).hasSize(2);
        assertThat(json.at("/preventions/0/preventionDate").isNull()).isTrue();
        assertThat(json.at("/preventions/0/preventionDateInfo/precision").asText()).isEqualTo("YEAR");
        assertThat(json.at("/preventions/0/preventionDateInfo/originalValue").asText()).isEqualTo("2019");
        assertThat(json.at("/preventions/0/preventionDateInfo/intervalEnd").asText()).isEqualTo("2019-12-31");
        assertThat(json.at("/preventions/1/preventionDateInfo/precision").asText()).isEqualTo("UNKNOWN");
    }

    @Test
    void shouldRefuseLegacyResponse_forUndatedHistory() {
        Prevention record = new Prevention();
        markImported(record);
        when(mockPreventionManager.getImmunizationsByDemographic(any(LoggedInInfo.class), eq(123)))
                .thenReturn(List.of(record));
        RestTestResponse response = request().path("/preventions/immunizations/123").get();
        assertThat(response.getStatus()).isEqualTo(409);
    }

    private static void markImported(Prevention prevention) {
        var provenance = new io.github.carlos_emr.carlos.commn.model.PreventionExt();
        provenance.setKeyval("cdsDatePrecision");
        prevention.addPreventionExt(provenance);
    }

    private Prevention partialRecord() {
        Prevention record = new Prevention();
        org.springframework.test.util.ReflectionTestUtils.setField(record, "id", 41);
        record.setPreventionType("Td");
        record.setPreventionDate(java.sql.Date.valueOf("2019-01-01"));
        when(partialDateDao.getFormat(4, 41, 7)).thenReturn("YYYY");
        return record;
    }

    @Nested
    @DisplayName("GET /preventions/active")
    class GetActivePreventions {

        @Test
        @DisplayName("should return 200 with preventions")
        void shouldReturn200_whenPreventionsExist() {
            Prevention prevention = new Prevention();
            prevention.setPreventionType("Flu");
            prevention.setPreventionDate(java.sql.Date.valueOf("2019-01-01"));
            when(mockPreventionManager.getPreventionsByDemographicNo(any(LoggedInInfo.class), eq(123)))
                .thenReturn(List.of(prevention));

            RestTestResponse response = request().path("/preventions/active")
                .query("demographicNo", 123)
                .get();

            assertThat(response.getStatus()).isEqualTo(200);
            var wireJson = responseJson(response);
            assertThat(wireJson.at("/preventions").isArray()).isTrue();
            assertThat(wireJson.at("/preventions")).hasSize(1);
            assertThat(wireJson.at("/preventions/0/preventionType").textValue()).isEqualTo("Flu");
        }

        @Test
        @DisplayName("should return 200 with empty list when no preventions")
        void shouldReturn200WithEmptyList_whenNoPreventions() {
            when(mockPreventionManager.getPreventionsByDemographicNo(any(LoggedInInfo.class), eq(456)))
                .thenReturn(Collections.emptyList());

            RestTestResponse response = request().path("/preventions/active")
                .query("demographicNo", 456)
                .get();

            assertThat(response.getStatus()).isEqualTo(200);
            PreventionResponse body = response.readEntity(PreventionResponse.class);
            assertThat(body.getPreventions()).isEmpty();
        }
    }

    @Nested
    @DisplayName("GET /preventions/immunizations/{demographicNo}")
    class GetImmunizations {

        @Test
        @DisplayName("should return 200 with immunizations")
        void shouldReturn200_whenImmunizationsExist() {
            Prevention immunization = new Prevention();
            immunization.setPreventionType("Flu");
            immunization.setPreventionDate(java.sql.Date.valueOf("2019-01-01"));
            when(mockPreventionManager.getImmunizationsByDemographic(any(LoggedInInfo.class), eq(789)))
                .thenReturn(List.of(immunization));

            RestTestResponse response = request().path("/preventions/immunizations/789").get();

            assertThat(response.getStatus()).isEqualTo(200);
            var wireJson = responseJson(response);
            assertThat(wireJson.at("/preventions").isArray()).isTrue();
            assertThat(wireJson.at("/preventions")).hasSize(1);
            assertThat(wireJson.at("/preventions/0/preventionType").textValue()).isEqualTo("Flu");
        }

        @Test
        @DisplayName("should return 200 with empty list when no immunizations")
        void shouldReturn200WithEmptyList_whenNoImmunizations() {
            when(mockPreventionManager.getImmunizationsByDemographic(any(LoggedInInfo.class), eq(100)))
                .thenReturn(Collections.emptyList());

            RestTestResponse response = request().path("/preventions/immunizations/100").get();

            assertThat(response.getStatus()).isEqualTo(200);
            PreventionResponse body = response.readEntity(PreventionResponse.class);
            assertThat(body.getPreventions()).isEmpty();
        }
    }
}
