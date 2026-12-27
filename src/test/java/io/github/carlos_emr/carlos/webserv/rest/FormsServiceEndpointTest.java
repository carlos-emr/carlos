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
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import io.github.carlos_emr.carlos.test.base.RestTestResponse;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.springframework.test.util.ReflectionTestUtils;

import io.github.carlos_emr.carlos.commn.dao.AppDefinitionDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDao.EFormSortOrder;
import io.github.carlos_emr.carlos.commn.model.EForm;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.EncounterForm;
import io.github.carlos_emr.carlos.form.engine.history.FormHistory;
import io.github.carlos_emr.carlos.managers.FormsManager;
import io.github.carlos_emr.carlos.test.base.CarlosRestTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.rest.to.model.FormListTo1;

/**
 * CXF local-transport endpoint tests for {@link FormsService} using CXF local transport.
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
@DisplayName("FormsService REST endpoint tests")
class FormsServiceEndpointTest extends CarlosRestTestBase {

    @Mock
    private FormsManager mockFormsManager;

    @Mock
    private AppDefinitionDao mockAppDefinitionDao;

    @Override
    protected Object getServiceBean() {
        FormsService service = new FormsService(mockFormsManager, mock(FormHistory.class));
        injectDependency(service, "appDefinitionDao", mockAppDefinitionDao);
        var security = authorizeEndpoint("r", "_eform", "_newCasemgmt.forms");
        org.mockito.Mockito.when(security.isAllowedAccessToPatientRecord(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.anyInt())).thenReturn(true);
        injectDependency(service, "securityInfoManager", security);
        return service;
    }

    /** Tests for GET /forms/{demographicNo}/all endpoint. */
    @Nested
    @DisplayName("GET /forms/{demographicNo}/all")
    class GetFormsForHeading {

        @org.junit.jupiter.params.ParameterizedTest
        @org.junit.jupiter.params.provider.NullAndEmptySource
        @org.junit.jupiter.params.provider.ValueSource(strings = {"Unknown", "completed"})
        void shouldUseTheAvailableFormList_whenHeadingIsOmittedOrNotCompleted(String heading) {
            EForm later = new EForm();
            ReflectionTestUtils.setField(later, "id", 12);
            later.setFormName("Delta referral");
            EForm first = new EForm();
            ReflectionTestUtils.setField(first, "id", 11);
            first.setFormName("Alpha referral");
            when(mockFormsManager.findByStatus(any(LoggedInInfo.class), eq(true), isNull()))
                .thenReturn(new ArrayList<>(List.of(later, first)));

            var client = request().path("/forms/123/all");
            if (heading != null) client.query("heading", heading);
            try (RestTestResponse response = client.get()) {
                assertThat(response.getStatus()).isEqualTo(200);
                FormListTo1 body = response.readEntity(FormListTo1.class);
                assertThat(body.getList()).extracting(form -> form.getName())
                    .containsExactly("Alpha referral", "Delta referral");
                assertThat(body.getList()).extracting(form -> form.getFormId()).containsExactly(11, 12);
                assertThat(body.getList()).allSatisfy(form -> assertThat(form.getDemographicNo()).isEqualTo(123));
            }
            org.mockito.Mockito.verify(mockFormsManager, org.mockito.Mockito.never()).findByDemographicId(any(), any());
        }

        @Test
        @DisplayName("should return 200 with completed eforms")
        void shouldReturn200WithCompletedEForms_whenHeadingIsCompleted() {
            EFormData eformData = new EFormData();
            eformData.setId(1);
            eformData.setFormId(10);
            eformData.setFormName("Blood Pressure Form");
            eformData.setSubject("BP Check");

            when(mockFormsManager.findByDemographicId(any(LoggedInInfo.class), eq(123)))
                .thenReturn(new ArrayList<>(List.of(eformData)));

            RestTestResponse response = request().path("/forms/123/all")
                .query("heading", "Completed")
                .get();

            assertThat(response.getStatus()).isEqualTo(200);
            FormListTo1 body = response.readEntity(FormListTo1.class);
            assertThat(body).isNotNull();
        }

        @Test
        @DisplayName("should return 200 with available eforms when heading is not Completed")
        void shouldReturn200WithAvailableEForms_whenHeadingIsNotCompleted() {
            EForm eform = new EForm();
            ReflectionTestUtils.setField(eform, "id", 1);
            eform.setFormName("Referral Form");
            eform.setSubject("Specialist Referral");

            when(mockFormsManager.findByStatus(any(LoggedInInfo.class), eq(true), isNull()))
                .thenReturn(new ArrayList<>(List.of(eform)));

            RestTestResponse response = request().path("/forms/123/all")
                .query("heading", "Available")
                .get();

            assertThat(response.getStatus()).isEqualTo(200);
            FormListTo1 body = response.readEntity(FormListTo1.class);
            assertThat(body).isNotNull();
        }
    }

    /** Tests for GET /forms/allEForms endpoint. */
    @Nested
    @DisplayName("GET /forms/allEForms")
    class GetAllEForms {

        @Test
        @DisplayName("should return 200 with all eform names")
        void shouldReturn200WithAllEFormNames_whenEFormsExist() {
            EForm eform = new EForm();
            eform.setFormName("Intake Form");

            when(mockFormsManager.findByStatus(any(LoggedInInfo.class), eq(true), eq(EFormSortOrder.NAME)))
                .thenReturn(List.of(eform));

            RestTestResponse response = request().path("/forms/allEForms").get();

            assertThat(response.getStatus()).isEqualTo(200);
            var wireJson = responseJson(response);
            assertThat(wireJson.at("/total").intValue()).isEqualTo(1);
            assertThat(wireJson.at("/content").isArray()).isTrue();
            assertThat(wireJson.at("/content")).hasSize(1);
            assertThat(wireJson.at("/content/0/formName").textValue()).isEqualTo("Intake Form");
        }

        @Test
        @DisplayName("should return 200 with empty list when no eforms exist")
        void shouldReturn200WithEmptyList_whenNoEFormsExist() {
            when(mockFormsManager.findByStatus(any(LoggedInInfo.class), eq(true), eq(EFormSortOrder.NAME)))
                .thenReturn(Collections.emptyList());

            RestTestResponse response = request().path("/forms/allEForms").get();

            assertThat(response.getStatus()).isEqualTo(200);
            var wireJson = responseJson(response);
            assertThat(wireJson.at("/total").intValue()).isEqualTo(0);
            assertThat(wireJson.at("/content").isArray()).isTrue();
            assertThat(wireJson.at("/content")).hasSize(0);
        }
    }

    /** Tests for GET /forms/allEncounterForms endpoint. */
    @Nested
    @DisplayName("GET /forms/allEncounterForms")
    class GetAllEncounterForms {

        @Test
        @DisplayName("should return 200 with all encounter form names")
        void shouldReturn200WithAllEncounterForms_whenFormsExist() {
            EncounterForm form = new EncounterForm();
            form.setFormName("Physical Exam");
            form.setFormTable("formPhysicalExam");

            when(mockFormsManager.getAllEncounterForms()).thenReturn(List.of(form));

            RestTestResponse response = request().path("/forms/allEncounterForms").get();

            assertThat(response.getStatus()).isEqualTo(200);
            var wireJson = responseJson(response);
            assertThat(wireJson.at("/total").intValue()).isEqualTo(1);
            assertThat(wireJson.at("/content").isArray()).isTrue();
            assertThat(wireJson.at("/content")).hasSize(1);
            assertThat(wireJson.at("/content/0/formName").textValue()).isEqualTo("Physical Exam");
            assertThat(wireJson.at("/content/0/formTable").textValue()).isEqualTo("formPhysicalExam");
        }
    }

    /** Tests for GET /forms/groupNames endpoint. */
    @Nested
    @DisplayName("GET /forms/groupNames")
    class GetGroupNames {

        @Test
        @DisplayName("should return 200 with group names")
        void shouldReturn200WithGroupNames_whenGroupsExist() {
            when(mockFormsManager.getGroupNames()).thenReturn(List.of("Cardiology", "Neurology"));

            RestTestResponse response = request().path("/forms/groupNames").get();

            assertThat(response.getStatus()).isEqualTo(200);
            var wireJson = responseJson(response);
            assertThat(wireJson.at("/total").intValue()).isEqualTo(2);
            assertThat(wireJson.at("/content").isArray()).isTrue();
            assertThat(wireJson.at("/content")).hasSize(2);
            assertThat(wireJson.at("/content/0").textValue()).isEqualTo("Cardiology");
            assertThat(wireJson.at("/content/1").textValue()).isEqualTo("Neurology");
        }

        @Test
        @DisplayName("should return 200 with empty list when no groups exist")
        void shouldReturn200WithEmptyList_whenNoGroupsExist() {
            when(mockFormsManager.getGroupNames()).thenReturn(Collections.emptyList());

            RestTestResponse response = request().path("/forms/groupNames").get();

            assertThat(response.getStatus()).isEqualTo(200);
            var wireJson = responseJson(response);
            assertThat(wireJson.at("/total").intValue()).isEqualTo(0);
            assertThat(wireJson.at("/content").isArray()).isTrue();
            assertThat(wireJson.at("/content")).hasSize(0);
        }
    }
}
