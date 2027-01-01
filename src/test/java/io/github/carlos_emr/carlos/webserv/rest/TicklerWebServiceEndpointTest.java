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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Collections;
import java.util.List;

import io.github.carlos_emr.carlos.test.base.RestTestEntity;
import io.github.carlos_emr.carlos.test.base.RestTestResponse;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;

import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.CustomFilter;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.commn.model.TicklerTextSuggest;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.test.base.CarlosRestTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.rest.to.TicklerResponse;

/**
 * CXF local-transport endpoint tests for {@link TicklerWebService} using CXF local transport.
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
@DisplayName("TicklerWebService REST endpoint tests")
class TicklerWebServiceEndpointTest extends CarlosRestTestBase {

    @Mock
    private TicklerManager mockTicklerManager;

    @Mock
    private SecurityInfoManager mockSecurityInfoManager;

    @Mock
    private ProgramManager2 mockProgramManager;

    @Override
    protected Object getServiceBean() {
        TicklerWebService service = new TicklerWebService();
        injectDependency(service, "ticklerManager", mockTicklerManager);
        injectDependency(service, "securityInfoManager", mockSecurityInfoManager);
        injectDependency(service, "programManager", mockProgramManager);
        injectDependency(service, "userPropertyDAO", mock(UserPropertyDAO.class));
        injectDependency(service, "providerDao", mock(io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao.class));
        injectDependency(service, "demographicDao", mock(io.github.carlos_emr.carlos.commn.dao.DemographicDao.class));
        injectDependency(service, "ticklerDocsDao", mock(io.github.carlos_emr.carlos.commn.dao.TicklerDocsDao.class));
        injectDependency(service, "programDao", mock(io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao.class));
        injectDependency(service, "ticklerAttachmentService", mock(io.github.carlos_emr.carlos.documentManager.TicklerAttachmentService.class));
        return service;
    }

    @BeforeEach
    void setUpSecurity() {
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(), eq(123))).thenReturn(true);
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), any(), any(), any()))
            .thenReturn(true);
        registerMock(UserPropertyDAO.class, mock(UserPropertyDAO.class));
    }

    /** Tests for POST /tickler/search endpoint. */
    @Nested
    @DisplayName("POST /tickler/search")
    class SearchTicklers {

        @Test
        @DisplayName("should return 200 with empty list when no ticklers match")
        void shouldReturn200WithEmptyList_whenNoTicklersMatch() {
            when(mockTicklerManager.getTicklers(any(LoggedInInfo.class), any(CustomFilter.class), eq(0), eq(500), eq(false), eq(false), eq(false), eq(false)))
                .thenReturn(Collections.emptyList());

            String searchJson = "{\"status\":\"C\"}";

            RestTestResponse response = request().path("/tickler/search")
                .query("startIndex", 0)
                .query("limit", 10)
                .post(RestTestEntity.json(searchJson));

            assertThat(response.getStatus()).isEqualTo(200);
            TicklerResponse body = response.readEntity(TicklerResponse.class);
            assertThat(body.getContent()).isEmpty();
        }
    }

    /** Tests for GET /tickler/mine endpoint. */
    @Nested
    @DisplayName("GET /tickler/mine")
    class GetMyTicklers {

        @Test
        @DisplayName("should return 200 with empty list when provider has no ticklers")
        void shouldReturn200WithEmptyList_whenNoTicklersForProvider() {
            when(mockTicklerManager.getTicklers(any(LoggedInInfo.class), any(CustomFilter.class), eq(0), eq(500), eq(false), eq(false), eq(false), eq(false)))
                .thenReturn(Collections.emptyList());

            RestTestResponse response = request().path("/tickler/mine")
                .query("limit", 10)
                .get();

            assertThat(response.getStatus()).isEqualTo(200);
            TicklerResponse body = response.readEntity(TicklerResponse.class);
            assertThat(body.getContent()).isEmpty();
        }
    }

    /** Tests for GET /tickler/{demographicNo}/count/overdue endpoint. */
    @Nested
    @DisplayName("GET /tickler/{demographicNo}/count/overdue")
    class GetTicklerOverdueCount {

        @Test
        @DisplayName("should return 200 with overdue count")
        void shouldReturn200WithCount_whenOverdueTicklersExist() {
            when(mockTicklerManager.getActiveTicklerByDemoCount(any(LoggedInInfo.class), eq(123)))
                .thenReturn(5);

            RestTestResponse response = request().path("/tickler/123/count/overdue").get();

            assertThat(response.getStatus()).isEqualTo(200);
            var wireJson = responseJson(response);
            assertThat(wireJson.intValue()).isEqualTo(5);
        }
    }

    @Test
    void shouldDenyScopedTicklerCount_beforeQueryingTheManager() {
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo,"_tickler","r","123")).thenReturn(false);
        assertThat(request().path("/tickler/123/count/overdue").get().getStatus()).isEqualTo(403);
        org.mockito.Mockito.verifyNoInteractions(mockTicklerManager);
    }

    @Test
    void shouldDenyBlockedChartCount_beforeQueryingTheManager() {
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(mockLoggedInInfo,123)).thenReturn(false);
        assertThat(request().path("/tickler/123/count/overdue").get().getStatus()).isEqualTo(403);
        org.mockito.Mockito.verifyNoInteractions(mockTicklerManager);
    }

    @Test
    void shouldRejectNonpositiveCountPatient_beforeQueryingTheManager() {
        assertThat(request().path("/tickler/0/count/overdue").get().getStatus()).isEqualTo(400);
        org.mockito.Mockito.verifyNoInteractions(mockTicklerManager);
    }

    @Test
    void shouldApplyPatientOverridesToJsonSearch_beforeQueryingTicklers() {
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo,"_tickler","r","123")).thenReturn(false);
        assertThat(request().path("/tickler/search").query("startIndex",0).query("limit",10)
                .post(io.github.carlos_emr.carlos.test.base.RestTestEntity.json("{\"demographicNo\":123}")).getStatus()).isEqualTo(403);
        org.mockito.Mockito.verifyNoInteractions(mockTicklerManager);
    }

    @Test
    void shouldApplyPatientOverridesToLegacyListFilters_beforeCountingOrQueryingTicklers() {
        mockServletRequest.setParameter("demographicNo","123"); mockServletRequest.setParameter("count","20");
        mockServletRequest.setParameter("page","1");
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo,"_tickler","r","123")).thenReturn(false);
        assertThat(request().path("/tickler/ticklers").get().getStatus()).isEqualTo(403);
        org.mockito.Mockito.verifyNoInteractions(mockTicklerManager);
    }

    /** Tests for GET /tickler/textSuggestions endpoint. */
    @Nested
    @DisplayName("GET /tickler/textSuggestions")
    class GetTextSuggestions {

        @Test
        @DisplayName("should return 200 with text suggestions")
        void shouldReturn200WithSuggestions_whenSuggestionsExist() {
            TicklerTextSuggest suggestion = new TicklerTextSuggest();
            suggestion.setId(1);
            suggestion.setSuggestedText("Follow up in 2 weeks");

            when(mockTicklerManager.getActiveTextSuggestions(any(LoggedInInfo.class)))
                .thenReturn(List.of(suggestion));

            RestTestResponse response = request().path("/tickler/textSuggestions").get();

            assertThat(response.getStatus()).isEqualTo(200);
            var wireJson = responseJson(response);
            assertThat(wireJson.at("/total").intValue()).isEqualTo(1);
            assertThat(wireJson.at("/content").isArray()).isTrue();
            assertThat(wireJson.at("/content")).hasSize(1);
            assertThat(wireJson.at("/content/0/id").intValue()).isEqualTo(1);
        }
    }

    /** Tests for POST /tickler/add endpoint. */
    @Nested
    @DisplayName("POST /tickler/add")
    class AddTickler {

        @Test
        @DisplayName("should create tickler with expected defaults and ignore server-controlled fields")
        void shouldCreateTickler_withExpectedDefaultsAndIgnoredServerFields() {
            when(mockTicklerManager.addTickler(eq(mockLoggedInInfo), any(Tickler.class))).thenReturn(true);

            String json = "{\"id\":999,\"creator\":\"spoofed\",\"demographicNo\":123,"
                    + "\"message\":\"Check lab results\",\"taskAssignedTo\":\"999998\","
                    + "\"serviceDate\":\"2027-02-04\",\"priority\":\"High\",\"categoryId\":7}";

            RestTestResponse response = request().path("/tickler/add").post(RestTestEntity.json(json));

            assertThat(response.getStatus()).isEqualTo(200);
            var wireJson = responseJson(response);
            assertThat(wireJson.at("/status").textValue()).isEqualTo("SUCCESS");

            var captor = org.mockito.ArgumentCaptor.forClass(Tickler.class);
            org.mockito.Mockito.verify(mockTicklerManager).addTickler(eq(mockLoggedInInfo), captor.capture());
            Tickler saved = captor.getValue();
            assertThat(saved.getId()).isNull();
            assertThat(saved.getDemographicNo()).isEqualTo(123);
            assertThat(saved.getMessage()).isEqualTo("Check lab results");
            assertThat(saved.getTaskAssignedTo()).isEqualTo("999998");
            assertThat(saved.getStatus()).isEqualTo(Tickler.STATUS.A);
            assertThat(saved.getPriority()).isEqualTo(Tickler.PRIORITY.High);
            assertThat(saved.getCategoryId()).isEqualTo(7);
            assertThat(saved.getCreator()).isEqualTo(mockLoggedInInfo.getLoggedInProviderNo());
        }

        @Test
        @DisplayName("should reject JPA association fields in JSON payload")
        void shouldRejectJpaAssociationFields_whenProvidedInJsonPayload() {
            String json = "{\"demographicNo\":123,\"message\":\"Test\",\"taskAssignedTo\":\"999998\","
                    + "\"updates\":[{\"status\":\"C\"}]}";

            RestTestResponse response = request().path("/tickler/add").post(RestTestEntity.json(json));

            assertThat(response.getStatus()).isEqualTo(400);
            org.mockito.Mockito.verifyNoInteractions(mockTicklerManager);
        }
    }
}
