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
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import io.github.carlos_emr.carlos.test.base.RestTestResponse;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.springframework.aop.framework.ProxyFactory;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.ConsultationServiceDao;
import io.github.carlos_emr.carlos.commn.dao.FaxConfigDao;
import io.github.carlos_emr.carlos.commn.model.FaxConfig;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.model.ConsultationRequest;
import io.github.carlos_emr.carlos.commn.model.ConsultationResponse;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.OscarLog;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.consultations.ConsultationRequestSearchFilter;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.ConsultationManager;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.DocumentManager;
import io.github.carlos_emr.carlos.test.base.CarlosRestTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.rest.to.model.ConsultationRequestSearchResult;
import io.github.carlos_emr.carlos.webserv.rest.util.WebServiceLoggingAdvice;

/**
 * Spring MVC servlet endpoint tests for {@link ConsultationWebService}.
 *
 * <p>These tests verify path routing, JSON serialization, and HTTP status codes
 * for the consultation (referral) REST API. All dependencies are mocked.</p>
 *
 * @since 2026-03-31
 * @see CarlosRestTestBase
 */
@Tag("unit")
@Tag("endpoint")
@Tag("rest")
@DisplayName("ConsultationWebService REST endpoint tests")
class ConsultationWebServiceEndpointTest extends CarlosRestTestBase {

    @Mock
    private ConsultationManager mockConsultationManager;
    @Mock
    private CaseManagementManager mockCaseManagementManager;
    @Mock
    private DemographicManager mockDemographicManager;
    @Mock
    private DocumentManager mockDocumentManager;
    @Mock
    private ProviderDao mockProviderDao;
    @Mock
    private FaxConfigDao mockFaxConfigDao;
    @Mock
    private ClinicDAO mockClinicDAO;
    @Mock
    private UserPropertyDAO mockUserPropertyDAO;
    @Mock
    private ConsultationServiceDao mockConsultationServiceDao;

    @Override
    protected String getServiceAddress() {
        // Keep the request URL within log.content so log.data contains just the identifiers.
        return "http://localhost/ws/services";
    }

    @Override
    protected Object getServiceBean() {
        registerMock(io.github.carlos_emr.carlos.commn.dao.DocumentDao.class,
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.DocumentDao.class));
        registerMock(io.github.carlos_emr.carlos.managers.ProgramManager2.class,
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.managers.ProgramManager2.class));
        registerMock(io.github.carlos_emr.carlos.commn.dao.EFormDataDao.class,
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.EFormDataDao.class));
        registerMock(io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao.class,
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao.class));
        registerMock(io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao.class,
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao.class));
        registerMock(io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao.class,
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao.class));
        registerMock(io.github.carlos_emr.carlos.managers.SecurityInfoManager.class,
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.managers.SecurityInfoManager.class));
        registerMock(io.github.carlos_emr.carlos.commn.dao.ConsultDocsDao.class,
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.ConsultDocsDao.class));
        registerMock(io.github.carlos_emr.carlos.commn.dao.ConsultResponseDocDao.class,
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.ConsultResponseDocDao.class));
        registerMock(io.github.carlos_emr.carlos.commn.dao.LabPatientPhysicianInfoDao.class,
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.LabPatientPhysicianInfoDao.class));
        registerMock(io.github.carlos_emr.carlos.commn.dao.EFormDocsDao.class,
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.EFormDocsDao.class));
        registerMock(io.github.carlos_emr.carlos.commn.dao.LabTestResultsDao.class,
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.LabTestResultsDao.class));
        registerMock(io.github.carlos_emr.carlos.commn.dao.MdsMSHDao.class,
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.MdsMSHDao.class));
        ConsultationWebService service = new ConsultationWebService();
        injectDependency(service, "consultationManager", mockConsultationManager);
        injectDependency(service, "caseManagementManager", mockCaseManagementManager);
        injectDependency(service, "demographicManager", mockDemographicManager);
        injectDependency(service, "documentManager", mockDocumentManager);
        injectDependency(service, "providerDao", mockProviderDao);
        injectDependency(service, "faxConfigDao", mockFaxConfigDao);
        injectDependency(service, "clinicDAO", mockClinicDAO);
        injectDependency(service, "userPropertyDAO", mockUserPropertyDAO);
        injectDependency(service, "consultationServiceDao", mockConsultationServiceDao);
        // Patient-scoped consultation read and chart access are granted in these endpoint tests.
        io.github.carlos_emr.carlos.managers.SecurityInfoManager securityInfoManager =
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.managers.SecurityInfoManager.class);
        org.mockito.Mockito.when(securityInfoManager.hasPrivilege(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyInt())).thenReturn(true);
        org.mockito.Mockito.when(securityInfoManager.isAllowedAccessToPatientRecord(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any())).thenReturn(true);
        org.mockito.Mockito.when(securityInfoManager.hasPrivilege(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.eq("_con"), org.mockito.ArgumentMatchers.eq("r"),
                org.mockito.ArgumentMatchers.isNull())).thenReturn(true);
        injectDependency(service, "securityInfoManager", securityInfoManager);
        // Attachment listing filters attached rows by the consultation patient (issue #3867); a real
        // ownership service over mocked lookups keeps the endpoint wiring realistic.
        injectDependency(service, "attachmentOwnershipService", new io.github.carlos_emr.carlos.documentManager.AttachmentOwnershipService(
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao.class),
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao.class),
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.EFormDataDao.class),
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao.class),
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao.class)));
        // Behind the access audit, as the application context publishes it.
        ProxyFactory published = new ProxyFactory(service);
        published.setProxyTargetClass(true);
        published.addAdvisor(new WebServiceLoggingAdvice());
        return published.getProxy();
    }

    /** Tests for POST /consults/searchRequests endpoint. */
    @Nested
    @DisplayName("POST /consults/searchRequests")
    class SearchRequests {

        @Test
        @DisplayName("should return 200 with results when consultations found")
        void shouldReturn200WithResults_whenConsultationsFound() {
            List<ConsultationRequestSearchResult> results = new ArrayList<>();
            ConsultationRequestSearchResult result = new ConsultationRequestSearchResult();
            result.setServiceName("Cardiology");
            results.add(result);

            when(mockConsultationManager.searchPage(any(LoggedInInfo.class), any(ConsultationRequestSearchFilter.class)))
                .thenReturn(new ConsultationManager.VisiblePage<>(results, 1));

            ObjectMapper mapper = new ObjectMapper();
            ObjectNode json = mapper.createObjectNode();
            json.put("status", "1");
            json.put("team", "");
            json.put("demographicNo", "");
            json.put("numToReturn", 10);
            json.put("startIndex", 0);

            RestTestResponse response = request().path("/consults/searchRequests").post(json);

            assertThat(response.getStatus()).isEqualTo(200);
            var wireJson = responseJson(response);
            assertThat(wireJson.at("/total").intValue()).isEqualTo(1);
            assertThat(wireJson.at("/content").isArray()).isTrue();
            assertThat(wireJson.at("/content")).hasSize(1);
            assertThat(wireJson.at("/content/0/serviceName").textValue()).isEqualTo("Cardiology");
        }

        @Test
        @DisplayName("should return 200 with empty results when no consultations match")
        void shouldReturn200WithEmptyResults_whenNoConsultationsMatch() {
            when(mockConsultationManager.searchPage(any(LoggedInInfo.class), any(ConsultationRequestSearchFilter.class)))
                .thenReturn(new ConsultationManager.VisiblePage<>(List.of(), 0));

            ObjectMapper mapper = new ObjectMapper();
            ObjectNode json = mapper.createObjectNode();
            json.put("status", "1");
            json.put("numToReturn", 10);
            json.put("startIndex", 0);

            RestTestResponse response = request().path("/consults/searchRequests").post(json);

            assertThat(response.getStatus()).isEqualTo(200);
            var wireJson = responseJson(response);
            assertThat(wireJson.at("/total").intValue()).isEqualTo(0);
            assertThat(wireJson.at("/content").isArray()).isTrue();
            assertThat(wireJson.at("/content")).hasSize(0);
        }
    }

    /** Tests for GET /consults/getRequest endpoint. */
    @Nested
    @DisplayName("GET /consults/getRequest")
    class GetRequest {

        @Test

        @DisplayName("should return 200 with consultation request data when valid ID provided")
        void shouldReturn200WithRequest_whenValidIdProvided() {
            ConsultationRequest consultRequest = new ConsultationRequest();
            consultRequest.setDemographicId(1);
            consultRequest.setProviderNo("999002");

            when(mockConsultationManager.getRequest(any(LoggedInInfo.class), any()))
                .thenReturn(consultRequest);
            when(mockConsultationManager.getConsultationServices())
                .thenReturn(Collections.emptyList());
            when(mockProviderDao.getActiveTeams())
                .thenReturn(Collections.emptyList());
            when(mockLoggedInInfo.getLoggedInProviderNo())
                .thenReturn("999001");

            FaxConfig retired = new FaxConfig();
            retired.setActive(true);
            retired.setFaxNumber("6045550111");
            retired.setProviderType(FaxConfig.ProviderType.MIDDLEWARE);
            FaxConfig shared = new FaxConfig();
            shared.setActive(true);
            shared.setFaxNumber(retired.getFaxNumber());
            shared.setProviderType(FaxConfig.ProviderType.SRFAX);
            FaxConfig sender = new FaxConfig();
            sender.setActive(true);
            sender.setFaxNumber("6045550112");
            sender.setProviderType(FaxConfig.ProviderType.SRFAX);
            when(mockFaxConfigDao.findAll(null, null)).thenReturn(List.of(retired, shared, sender));

            var clinic = new io.github.carlos_emr.carlos.commn.model.Clinic();
            clinic.setClinicName("Synthetic Clinic");
            when(mockClinicDAO.getClinic()).thenReturn(clinic);
            // No lab integrations are configured in this endpoint fixture. Keep
            // singleton properties scoped to the request, on the CXF caller thread.
            try (var properties = org.mockito.Mockito.mockStatic(io.github.carlos_emr.CarlosProperties.class)) {
                properties.when(io.github.carlos_emr.CarlosProperties::getInstance)
                        .thenReturn(org.mockito.Mockito.mock(io.github.carlos_emr.CarlosProperties.class));
                RestTestResponse response = request().path("/consults/getRequest")
                    .query("requestId", 10)
                    .query("demographicId", 1)
                    .get();

                assertThat(response.getStatus()).isEqualTo(200);
                var wireJson = responseJson(response);
                assertThat(wireJson.at("/demographicId").intValue()).isEqualTo(1);
                assertThat(wireJson.at("/faxList")).hasSize(1);
                assertThat(wireJson.at("/faxList/0/faxNumber").textValue()).isEqualTo(sender.getFaxNumber());
                assertThat(wireJson.at("/providerNo").textValue())
                        .as("the provider who referred, not the caller").isEqualTo("999002");
            }

        }

        @Test
        @DisplayName("should offer the caller as the referring provider of a new request")
        void shouldOfferTheCaller_forANewRequest() {
            when(mockConsultationManager.getConsultationServices()).thenReturn(Collections.emptyList());
            when(mockProviderDao.getActiveTeams()).thenReturn(Collections.emptyList());
            when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("999001");
            when(mockClinicDAO.getClinic()).thenReturn(new io.github.carlos_emr.carlos.commn.model.Clinic());

            try (var properties = org.mockito.Mockito.mockStatic(io.github.carlos_emr.CarlosProperties.class);
                    var rx = org.mockito.Mockito.mockConstruction(
                            io.github.carlos_emr.carlos.demographic.data.RxInformation.class)) {
                properties.when(io.github.carlos_emr.CarlosProperties::getInstance)
                        .thenReturn(org.mockito.Mockito.mock(io.github.carlos_emr.CarlosProperties.class));
                RestTestResponse response = request().path("/consults/getRequest")
                    .query("requestId", 0)
                    .query("demographicId", 1)
                    .get();

                assertThat(response.getStatus()).isEqualTo(200);
                assertThat(responseJson(response).at("/providerNo").textValue()).isEqualTo("999001");
            }
        }
    }

    /** The audit row of a call that reads a stored consultation. */
    @Nested
    @DisplayName("access audit of a stored consultation")
    class StoredConsultationAudit {

        private static final int STORED_PATIENT = 880401;

        @BeforeEach
        void storeConsultation() {
            ConsultationRequest stored = new ConsultationRequest();
            stored.setDemographicId(STORED_PATIENT);
            when(mockConsultationManager.getRequest(any(LoggedInInfo.class), eq(77))).thenReturn(stored);
            ConsultationResponse answer = new ConsultationResponse();
            answer.setDemographicNo(STORED_PATIENT);
            when(mockConsultationManager.getResponse(any(LoggedInInfo.class), eq(77))).thenReturn(answer);
            when(mockConsultationManager.getProfessionalSpecialist(any())).thenReturn(new ProfessionalSpecialist());
            when(mockDemographicManager.getDemographicWithExt(any(LoggedInInfo.class), eq(STORED_PATIENT)))
                    .thenReturn(new Demographic());
            when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("999001");
            when(mockClinicDAO.getClinic()).thenReturn(new Clinic());
        }

        /** Calls the service and returns the one audit row of the call. */
        private OscarLog auditRow(String path, Map<String, Integer> parameters) {
            var call = request().path(path);
            parameters.forEach(call::query);
            try (var properties = mockStatic(CarlosProperties.class)) {
                properties.when(CarlosProperties::getInstance).thenReturn(mock(CarlosProperties.class));
                try (RestTestResponse response = call.get()) {
                    assertThat(response.getStatus()).isEqualTo(200);
                }
            }
            ArgumentCaptor<OscarLog> row = ArgumentCaptor.forClass(OscarLog.class);
            logActionMock.verify(() -> LogAction.addLogSynchronousInNewTransaction(row.capture()));
            return row.getValue();
        }

        @ParameterizedTest
        @CsvSource({"/consults/getRequest, requestId, demographicId",
                "/consults/getRequestAttachments, requestId, demographicId",
                "/consults/getResponse, responseId, demographicNo",
                "/consults/getResponseAttachments, responseId, demographicNo"})
        @DisplayName("names the patient of the record, not the patient the caller typed")
        void shouldNameTheStoredPatient_whenTheParameterNamesAnother(String path, String record, String patient) {
            OscarLog row = auditRow(path, new TreeMap<>(Map.of(record, 77, patient, 1)));

            assertThat(row.getDemographicId()).isEqualTo(STORED_PATIENT);
            assertThat(row.getData()).isEqualTo(patient + "=1 " + record + "=77");
        }

        @Test
        @DisplayName("names the patient of the record when the caller names none")
        void shouldNameTheStoredPatient_whenNoPatientIsGiven() {
            OscarLog row = auditRow("/consults/getRequestAttachments", Map.of("requestId", 77));

            assertThat(row.getDemographicId()).isEqualTo(STORED_PATIENT);
            assertThat(row.getData()).isEqualTo("requestId=77");
        }

        @Test
        @DisplayName("names the given patient while the consultation is not stored yet")
        void shouldNameTheGivenPatient_whenTheConsultationIsNew() {
            OscarLog row = auditRow("/consults/getRequestAttachments",
                    new TreeMap<>(Map.of("requestId", 0, "demographicId", STORED_PATIENT)));

            assertThat(row.getDemographicId()).isEqualTo(STORED_PATIENT);
        }
    }
}
