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
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import java.util.Collections;
import java.util.List;

import io.github.carlos_emr.carlos.test.base.RestTestResponse;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;

import io.github.carlos_emr.carlos.commn.dao.PreventionReportDao;
import io.github.carlos_emr.carlos.commn.model.DemographicSets;
import io.github.carlos_emr.carlos.commn.model.EFormReportTool;
import io.github.carlos_emr.carlos.commn.model.PreventionReport;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.DemographicSetsManager;
import io.github.carlos_emr.carlos.managers.EFormReportToolManager;
import io.github.carlos_emr.carlos.test.base.CarlosRestTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * CXF local-transport endpoint tests for {@link ReportingService} using CXF local transport.
 *
 * <p>These tests verify path routing, JSON serialization, and HTTP status codes
 * for the reporting REST API (demographic sets, eForm report tool, prevention
 * reports). All dependencies are mocked.</p>
 *
 * @since 2026-03-31
 * @see CarlosRestTestBase
 */
@Tag("unit")
@Tag("endpoint")
@Tag("rest")
@DisplayName("ReportingService REST endpoint tests")
class ReportingServiceEndpointTest extends CarlosRestTestBase {
    @org.junit.jupiter.api.BeforeEach
    void authorizeFixture() {
        registerMock(io.github.carlos_emr.carlos.commn.dao.EFormDao.class,
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.EFormDao.class));
        registerMock(EFormReportToolManager.class, mockEformReportToolManager);
        org.mockito.Mockito.when(mockSecurityInfoManager.hasPrivilege(
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.isNull())).thenReturn(true);
    }

    @Test
    void shouldRejectAccessBeforeLookup_whenPrivilegeIsDenied() {
        org.mockito.Mockito.when(mockSecurityInfoManager.hasPrivilege(
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.isNull())).thenReturn(false);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> request().path("/reporting/demographicSets/list").get())
                .hasRootCauseInstanceOf(SecurityException.class);
        org.mockito.Mockito.verify(mockSecurityInfoManager).hasPrivilege(
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.isNull());
        org.mockito.Mockito.verifyNoInteractions(mockDemographicSetsManager);
    }

    @Mock private SecurityInfoManager mockSecurityInfoManager;

    @Mock
    private DemographicSetsManager mockDemographicSetsManager;
    @Mock
    private DemographicManager mockDemographicManager;
    @Mock
    private EFormReportToolManager mockEformReportToolManager;
    @Mock
    private PreventionReportDao mockPreventionReportDao;

    @Override
    protected Object getServiceBean() {
        ReportingService service = new ReportingService();
        injectDependency(service, "securityInfoManager", mockSecurityInfoManager);
        injectDependency(service, "demographicSetsManager", mockDemographicSetsManager);
        injectDependency(service, "demographicManager", mockDemographicManager);
        injectDependency(service, "eformReportToolManager", mockEformReportToolManager);
        injectDependency(service, "eformDao", org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.EFormDao.class));
        injectDependency(service, "preventionReportDao", mockPreventionReportDao);
        return service;
    }

    /** Tests for GET /reporting/demographicSets/list endpoint. */
    @Nested
    @DisplayName("GET /reporting/demographicSets/list")
    class ListDemographicSets {

        @Test
        @DisplayName("should return 200 with demographic set names")
        void shouldReturn200WithSetNames_whenSetsExist() {
            when(mockDemographicSetsManager.getNames(any(LoggedInInfo.class)))
                .thenReturn(List.of("Diabetes Patients", "Heart Failure Cohort"));

            RestTestResponse response = request().path("/reporting/demographicSets/list").get();

            assertThat(response.getStatus()).isEqualTo(200);
            var wireJson = responseJson(response);
            assertThat(wireJson.at("/total").intValue()).isEqualTo(2);
            assertThat(wireJson.at("/content").isArray()).isTrue();
            assertThat(wireJson.at("/content")).hasSize(2);
            assertThat(wireJson.at("/content/0").textValue()).isEqualTo("Diabetes Patients");
            assertThat(wireJson.at("/content/1").textValue()).isEqualTo("Heart Failure Cohort");
        }

        @Test
        @DisplayName("should return 200 with empty list when no demographic sets")
        void shouldReturn200WithEmptyList_whenNoSetsExist() {
            when(mockDemographicSetsManager.getNames(any(LoggedInInfo.class)))
                .thenReturn(Collections.emptyList());

            RestTestResponse response = request().path("/reporting/demographicSets/list").get();

            assertThat(response.getStatus()).isEqualTo(200);
            var wireJson = responseJson(response);
            assertThat(wireJson.at("/total").intValue()).isEqualTo(0);
            assertThat(wireJson.at("/content").isArray()).isTrue();
            assertThat(wireJson.at("/content")).hasSize(0);
        }
    }

    /**
     * Patient-set names are free text, so one can hold a literal "%". The path form of the
     * lookup cannot carry it (CanonicalRequestPathFilter refuses its {@code %25} escape, see
     * CanonicalRequestPathFilterUnitTest), so the lookup also takes the name as a query parameter,
     * under the same report privilege and per-patient filtering.
     */
    @Nested
    @DisplayName("GET /reporting/demographicSets/demographicSet?name=")
    class DemographicSetByQueryName {
        private static final String NAME = "A1c over 8%";

        @org.junit.jupiter.api.BeforeEach
        void storeTheSet() {
            when(mockDemographicSetsManager.getNames(any(LoggedInInfo.class))).thenReturn(List.of(NAME));
            DemographicSets row = new DemographicSets();
            row.setId(7);
            row.setDemographicNo(42);
            row.setName(NAME);
            row.setEligibility("eligible");
            when(mockDemographicSetsManager.getByNamePage(any(LoggedInInfo.class), eq(NAME), anyInt(), anyInt()))
                    .thenAnswer(call -> ((Integer) call.getArgument(2)) == 0 ? List.of(row) : List.of());
            when(mockSecurityInfoManager.hasPrivilegeReadOnly(any(), eq("_report"), eq("r"), eq("42"))).thenReturn(true);
            when(mockSecurityInfoManager.hasPrivilegeReadOnly(any(), eq("_demographic"), eq("r"), eq("42")))
                    .thenReturn(true);
            when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(), eq(42))).thenReturn(true);
        }

        @Test
        @DisplayName("should return the listed set when its name holds a percent sign")
        void shouldReturnTheListedSet_whenItsNameHoldsAPercentSign() {
            String listed = responseJson(request().path("/reporting/demographicSets/list").get())
                    .at("/content/0").textValue();
            assertThat(listed).isEqualTo(NAME);

            RestTestResponse response = request().path("/reporting/demographicSets/demographicSet")
                    .query("name", listed).get();

            assertThat(response.getStatus()).isEqualTo(200);
            var wireJson = responseJson(response);
            assertThat(wireJson.at("/total").intValue()).isEqualTo(1);
            assertThat(wireJson.at("/content/0/demographicNo").intValue()).isEqualTo(42);
            assertThat(wireJson.at("/content/0/name").textValue()).isEqualTo(NAME);
            org.mockito.Mockito.verify(mockDemographicSetsManager)
                    .getByNamePage(any(LoggedInInfo.class), eq(NAME), eq(0), anyInt());
        }

        @Test
        @DisplayName("should refuse the query lookup without the report privilege")
        void shouldRefuseTheQueryLookup_whenReportPrivilegeIsDenied() {
            when(mockSecurityInfoManager.hasPrivilege(any(), eq("_report"), eq("r"),
                    org.mockito.ArgumentMatchers.isNull())).thenReturn(false);

            org.assertj.core.api.Assertions.assertThatThrownBy(() -> request()
                            .path("/reporting/demographicSets/demographicSet").query("name", NAME).get())
                    .hasRootCauseInstanceOf(SecurityException.class);
            org.mockito.Mockito.verifyNoInteractions(mockDemographicSetsManager);
        }

        @Test
        @DisplayName("should answer 400 when the name is missing")
        void shouldAnswer400_whenTheNameIsMissing() {
            RestTestResponse response = request().path("/reporting/demographicSets/demographicSet").get();

            assertThat(response.getStatus()).isEqualTo(400);
            org.mockito.Mockito.verifyNoInteractions(mockDemographicSetsManager);
        }

        @Test
        @DisplayName("should answer 400 when the name is empty")
        void shouldAnswer400_whenTheNameIsEmpty() {
            RestTestResponse response = request().path("/reporting/demographicSets/demographicSet")
                    .query("name", "").get();

            assertThat(response.getStatus()).isEqualTo(400);
            org.mockito.Mockito.verifyNoInteractions(mockDemographicSetsManager);
        }
    }

    /** Tests for GET /reporting/eformReportTool/list endpoint. */
    @Nested
    @DisplayName("GET /reporting/eformReportTool/list")
    class EformReportToolList {

        @Test

        @DisplayName("should return 200 with eForm report tool entries")
        void shouldReturn200WithEntries_whenReportToolsExist() {
            EFormReportTool tool = new EFormReportTool();
            tool.setId(1);
            tool.setName("Blood Pressure Tracker");
            tool.setEformId(10);

            when(mockEformReportToolManager.findAll(any(LoggedInInfo.class), eq(0), anyInt()))
                .thenReturn(List.of(tool));

            RestTestResponse response = request().path("/reporting/eformReportTool/list").get();

            assertThat(response.getStatus()).isEqualTo(200);
            var wireJson = responseJson(response);
            assertThat(wireJson.at("/total").intValue()).isEqualTo(1);
            assertThat(wireJson.at("/content").isArray()).isTrue();
            assertThat(wireJson.at("/content")).hasSize(1);
            assertThat(wireJson.at("/content/0/id").intValue()).isEqualTo(1);
            assertThat(wireJson.at("/content/0/name").textValue()).isEqualTo("Blood Pressure Tracker");
        }

        @Test

        @DisplayName("should return 200 with empty list when no report tools")
        void shouldReturn200WithEmptyList_whenNoReportToolsExist() {
            when(mockEformReportToolManager.findAll(any(LoggedInInfo.class), eq(0), anyInt()))
                .thenReturn(Collections.emptyList());

            RestTestResponse response = request().path("/reporting/eformReportTool/list").get();

            assertThat(response.getStatus()).isEqualTo(200);
            var wireJson = responseJson(response);
            assertThat(wireJson.at("/total").intValue()).isEqualTo(0);
            assertThat(wireJson.at("/content").isArray()).isTrue();
            assertThat(wireJson.at("/content")).hasSize(0);
        }
    }

    /** Tests for GET /reporting/preventionReport/getList endpoint. */
    @Nested
    @DisplayName("GET /reporting/preventionReport/getList")
    class GetPreventionReports {

        @Test
        @DisplayName("should return 200 with prevention report list")
        void shouldReturn200WithReports_whenReportsExist() {
            PreventionReport report = new PreventionReport();
            report.setReportName("Flu Vaccination Report");

            when(mockPreventionReportDao.getPreventionReports())
                .thenReturn(List.of(report));

            RestTestResponse response = request().path("/reporting/preventionReport/getList").get();

            assertThat(response.getStatus()).isEqualTo(200);
            var wireJson = responseJson(response);
            assertThat(wireJson.isArray()).isTrue();
            assertThat(wireJson).hasSize(1);
            assertThat(wireJson.at("/0/label").textValue()).isEqualTo("(null) Flu Vaccination Report");
        }

        @Test
        @DisplayName("should return 200 with empty list when no prevention reports")
        void shouldReturn200WithEmptyList_whenNoReportsExist() {
            when(mockPreventionReportDao.getPreventionReports())
                .thenReturn(Collections.emptyList());

            RestTestResponse response = request().path("/reporting/preventionReport/getList").get();

            assertThat(response.getStatus()).isEqualTo(200);
            var wireJson = responseJson(response);
            assertThat(wireJson.isArray()).isTrue();
            assertThat(wireJson).hasSize(0);
        }
    }
}
