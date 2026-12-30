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
import static org.mockito.Mockito.when;

import java.util.Collections;
import java.util.List;

import io.github.carlos_emr.carlos.test.base.RestTestResponse;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;

import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.managers.AllergyManager;
import io.github.carlos_emr.carlos.test.base.CarlosRestTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.rest.to.AllergyResponse;

/**
 * CXF local-transport endpoint tests for {@link AllergyService} using CXF local transport.
 *
 * <p>These tests verify the full CXF JAX-RS pipeline: path routing,
 * JSON serialization via Jackson, query parameter binding, and HTTP
 * status codes. Dependencies are mocked — no database required.</p>
 *
 * @since 2026-03-31
 * @see CarlosRestTestBase
 */
@Tag("unit")
@Tag("endpoint")
@Tag("rest")
@DisplayName("AllergyService REST endpoint tests")
class AllergyServiceEndpointTest extends CarlosRestTestBase {

    @Mock
    private AllergyManager mockAllergyManager;
    @Mock
    private io.github.carlos_emr.carlos.commn.dao.PartialDateDao partialDates;

    @Override
    protected Object getServiceBean() {
        AllergyService service = new AllergyService();
        injectDependency(service, "legacyProjection", org.mockito.Mockito.mock(
                io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsLegacyProjectionService.class));
        injectDependency(service, "allergyManager", mockAllergyManager);
        injectDependency(service, "dates",
                new io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsTemporalReadService(partialDates));
        return service;
    }

    private Allergy createTestAllergy(int id, String description) {
        Allergy allergy = new Allergy();
        allergy.setId(id);
        allergy.setDescription(description);
        allergy.setArchived(false);
        allergy.setDemographicNo(123);
        return allergy;
    }

    @Test
    void shouldKeepLegacyAnchorPayload_forNativePartialDateAllergy() {
        Allergy source = createTestAllergy(42, "Synthetic allergy");
        source.setStartDate(java.sql.Date.valueOf("2020-01-01"));
        when(partialDates.getFormat(1, 42, 1)).thenReturn("YYYY");
        when(mockAllergyManager.getActiveAllergies(any(LoggedInInfo.class), eq(123))).thenReturn(List.of(source));
        RestTestResponse response = request().path("/allergies/active").query("demographicNo", 123).get();
        assertThat(response.getStatus()).isEqualTo(200);
        AllergyResponse payload = response.readEntity(AllergyResponse.class);
        assertThat(payload.getAllergies()).singleElement()
                .satisfies(row -> assertThat(row.getStartDate()).isEqualTo(java.sql.Date.valueOf("2020-01-01")));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"No reaction noted", "  Hives & swelling  ", "NULL"})
    void shouldPreserveStoredReaction_whenReadingActiveAllergiesWithOrWithoutPrecision(String reaction) {
        Allergy source = createTestAllergy(42, "Synthetic allergy");
        // Match JPA field access. The write-side setter normalizes empty strings to null.
        injectDependency(source, "reaction", reaction);
        when(mockAllergyManager.getActiveAllergies(any(LoggedInInfo.class), eq(123))).thenReturn(List.of(source));

        for (String path : List.of("/allergies/active", "/allergies/active/precision")) {
            try (RestTestResponse response = request().path(path).query("demographicNo", 123).get()) {
                assertThat(response.getStatus()).as(path).isEqualTo(200);
                var value = responseJson(response).at("/allergies/0/reaction");
                assertThat(value.isNull()).as(path).isEqualTo(reaction == null);
                assertThat(value.textValue()).as(path).isEqualTo(reaction);
            }
        }
    }

    /** Tests for GET /allergies/active endpoint. */
    @Nested
    @DisplayName("GET /allergies/active")
    class GetActiveAllergies {

        @Test
        @DisplayName("should return 200 with allergies as JSON")
        void shouldReturn200WithAllergies_whenActiveAllergiesExist() {
            Allergy testAllergy = createTestAllergy(1, "Penicillin");
            when(mockAllergyManager.getActiveAllergies(any(LoggedInInfo.class), eq(123)))
                .thenReturn(List.of(testAllergy));

            RestTestResponse response = request().path("/allergies/active")
                .query("demographicNo", 123)
                .get();

            assertThat(response.getStatus()).isEqualTo(200);
            AllergyResponse body = response.readEntity(AllergyResponse.class);
            assertThat(body.getAllergies()).isNotNull();
        }

        @Test
        @DisplayName("should return 200 with empty list when no active allergies")
        void shouldReturn200WithEmptyList_whenNoActiveAllergies() {
            when(mockAllergyManager.getActiveAllergies(any(LoggedInInfo.class), eq(456)))
                .thenReturn(Collections.emptyList());

            RestTestResponse response = request().path("/allergies/active")
                .query("demographicNo", 456)
                .get();

            assertThat(response.getStatus()).isEqualTo(200);
            AllergyResponse body = response.readEntity(AllergyResponse.class);
            assertThat(body.getAllergies()).isEmpty();
        }

        @Test
        @DisplayName("should return multiple allergies in JSON response")
        void shouldReturnMultipleAllergies_whenMultipleActiveAllergiesExist() {
            List<Allergy> allergies = List.of(
                createTestAllergy(1, "Penicillin"),
                createTestAllergy(2, "Aspirin")
            );
            when(mockAllergyManager.getActiveAllergies(any(LoggedInInfo.class), eq(789)))
                .thenReturn(allergies);

            RestTestResponse response = request().path("/allergies/active")
                .query("demographicNo", 789)
                .get();

            assertThat(response.getStatus()).isEqualTo(200);
            AllergyResponse body = response.readEntity(AllergyResponse.class);
            assertThat(body.getAllergies()).hasSize(2);
        }
    }
}
