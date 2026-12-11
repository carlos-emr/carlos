/**
 * Copyright (c) 2026. CARLOS EMR Project. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * Modifications made by CARLOS Contributors in 2026: enforce CDS maintenance and disclosure compatibility.
 */
package io.github.carlos_emr.carlos.webserv.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.List;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import jakarta.ws.rs.client.Entity;
import jakarta.ws.rs.core.Response;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsLegacyProjectionService;
import io.github.carlos_emr.carlos.managers.MeasurementManager;
import io.github.carlos_emr.carlos.managers.PatientConsentManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.CarlosRestTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * CXF local-transport endpoint tests for {@link MeasurementService} using CXF local transport.
 *
 * @since 2026-03-31
 * @see CarlosRestTestBase
 */
@Tag("unit")
@Tag("endpoint")
@Tag("rest")
@DisplayName("MeasurementService REST endpoint tests")
class MeasurementServiceEndpointTest extends CarlosRestTestBase {
    @Mock
    private CdsLegacyProjectionService projections;

    @Mock
    private PatientConsentManager patientConsentManager;

    @Mock
    private SecurityInfoManager mockSecurityInfoManager;

    @Mock
    private MeasurementManager mockMeasurementManager;

    @org.junit.jupiter.api.BeforeEach
    void allowPatientRead() {
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        when(patientConsentManager.permitsPatientRead(any(LoggedInInfo.class), any(Integer.class))).thenCallRealMethod();
    }

    @Test
    void shouldWithholdMeasurementAndProjectionData_whenPatientConsentIsRestricted() {
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_measurement"), eq("r"), eq("123"))).thenReturn(true);
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(), eq(123))).thenReturn(true);
        when(patientConsentManager.permitsPatientRead(any(), eq(123))).thenReturn(false);
        try (Response response = request().path("/measurements/123").post(Entity.json("{\"types\":[\"BP\"]}"))) {
            assertThat(response.getStatus()).isEqualTo(403);
        }
        verifyNoInteractions(mockMeasurementManager, projections);
    }

    @Test
    void shouldReturnConflictInsteadOfEmptySubset_whenStructuredCareCannotBeProjected() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class),eq("_measurement"),eq("r"),eq("123"))).thenReturn(true);
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class),eq(123))).thenReturn(true);
        org.mockito.Mockito.doThrow(new jakarta.ws.rs.WebApplicationException(Response.status(409)
                .type("text/plain").entity("Structured projection requires review").build()))
                .when(projections).requireRestSupported(123,java.util.Set.of("CareElements"));
        Response response=request().path("/measurements/123").post(Entity.json("{\"types\":[\"BP\"]}"));
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.readEntity(String.class)).contains("requires review");
    }

    @Override
    protected Object getServiceBean() {
        try (var beans = new AnnotationConfigApplicationContext()) {
            beans.registerBean(PatientConsentManager.class, () -> patientConsentManager);
            beans.registerBean(SecurityInfoManager.class, () -> mockSecurityInfoManager);
            beans.registerBean(MeasurementManager.class, () -> mockMeasurementManager);
            beans.registerBean(CdsLegacyProjectionService.class, () -> projections);
            beans.registerBean(MeasurementService.class);
            beans.refresh();
            return beans.getBean(MeasurementService.class);
        }
    }

    @Nested
    @DisplayName("POST /measurements/{demographicNo}")
    class GetMeasurements {

        @Test
        @DisplayName("should return 200 with measurements when types provided")
        void shouldReturn200_whenMeasurementsExist() {
            when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_measurement"), eq("r"), eq("123")))
                .thenReturn(true);
            when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(123))).thenReturn(true);

            Measurement m = new Measurement();
            m.setType("BP");
            m.setDataField("120/80");
            when(mockMeasurementManager.getMeasurementByType(any(LoggedInInfo.class), eq(123), any()))
                .thenReturn(List.of(m));

            ObjectMapper mapper = new ObjectMapper();
            ObjectNode json = mapper.createObjectNode();
            ArrayNode types = json.putArray("types");
            types.add("BP");

            Response response = request().path("/measurements/123")
                .post(Entity.json(json.toString()));

            assertThat(response.getStatus()).isEqualTo(200);
            var wireJson = responseJson(response);
            assertThat(wireJson.at("/measurements/BP").isArray()).isTrue();
            assertThat(wireJson.at("/measurements/BP")).hasSize(1);
            assertThat(wireJson.at("/measurements/BP/0/dataField").textValue()).isEqualTo("120/80");
            assertThat(wireJson.at("/measurements/BP/0/type").textValue()).isEqualTo("BP");
            verify(patientConsentManager).getProviderSpecificConsent(mockLoggedInInfo);
            verify(mockSecurityInfoManager).hasPrivilege(any(LoggedInInfo.class), eq("_measurement"), eq("r"), eq("123"));
            verify(mockSecurityInfoManager).isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(123));
        }

        @Test
        @DisplayName("should write the measurement entity's midnight timestamps as epoch milliseconds")
        void shouldWriteEntityTimestampsAsEpochMillis_whenTheyFallOnMidnight() {
            // MeasurementResponse carries Measurement entities, not MeasurementTo1, so the entity's
            // own DATETIME fields need the epoch shape too (issue #3877).
            when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_measurement"), eq("r"), eq("123")))
                .thenReturn(true);
            when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(123))).thenReturn(true);
            Calendar calendar = Calendar.getInstance();
            calendar.clear();
            calendar.set(2026, Calendar.MARCH, 11);
            Date midnight = calendar.getTime();
            Measurement m = new Measurement();
            m.setType("WT");
            m.setDataField("70");
            m.setDateObserved(midnight);
            m.setCreateDate(midnight);
            when(mockMeasurementManager.getMeasurementByType(any(LoggedInInfo.class), eq(123), any()))
                .thenReturn(List.of(m));

            Response response = request().path("/measurements/123")
                .post(Entity.json("{\"types\":[\"WT\"]}"));

            assertThat(response.getStatus()).isEqualTo(200);
            var wireJson = responseJson(response);
            for (String field : List.of("dateObserved", "createDate")) {
                var value = wireJson.at("/measurements/WT/0/" + field);
                assertThat(value.isIntegralNumber()).as("%s on the wire: %s", field, value).isTrue();
                assertThat(value.longValue()).as(field).isEqualTo(midnight.getTime());
            }
        }

        @Test
        @DisplayName("should return 200 with empty response when no types match")
        void shouldReturn200WithEmptyResponse_whenNoTypesMatch() {
            when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_measurement"), eq("r"), eq("456")))
                .thenReturn(true);
            when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(456))).thenReturn(true);
            when(mockMeasurementManager.getMeasurementByType(any(LoggedInInfo.class), eq(456), any()))
                .thenReturn(Collections.emptyList());

            ObjectMapper mapper = new ObjectMapper();
            ObjectNode json = mapper.createObjectNode();
            ArrayNode types = json.putArray("types");
            types.add("HT");

            Response response = request().path("/measurements/456")
                .post(Entity.json(json.toString()));

            assertThat(response.getStatus()).isEqualTo(200);
            var wireJson = responseJson(response);
            assertThat(wireJson.at("/measurements").isObject()).isTrue();
            assertThat(wireJson.at("/measurements")).isEmpty();
        }

        @Test
        @DisplayName("should return 200 with empty response when types array is empty")
        void shouldReturn200WithEmptyResponse_whenTypesArrayIsEmpty() {
            when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_measurement"), eq("r"), eq("789")))
                .thenReturn(true);
            when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(789))).thenReturn(true);

            ObjectMapper mapper = new ObjectMapper();
            ObjectNode json = mapper.createObjectNode();
            json.putArray("types");

            Response response = request().path("/measurements/789")
                .post(Entity.json(json.toString()));

            assertThat(response.getStatus()).isEqualTo(200);
            var wireJson = responseJson(response);
            assertThat(wireJson.at("/measurements").isObject()).isTrue();
            assertThat(wireJson.at("/measurements")).isEmpty();
        }

        @Test
        @DisplayName("should deny patient-specific measurement access before querying data")
        void shouldReturn403_whenPatientMeasurementAccessDenied() {
            Response response = request().path("/measurements/123")
                .post(Entity.json("{\"types\":[\"BP\"]}"));

            assertThat(response.getStatus()).isEqualTo(403);
            verify(mockSecurityInfoManager).hasPrivilege(any(LoggedInInfo.class), eq("_measurement"), eq("r"), eq("123"));
            verifyNoInteractions(mockMeasurementManager);
        }

        @Test
        @DisplayName("should deny a blocked chart even when measurement privileges allow reading")
        void shouldReturn403_whenPatientRecordAccessDenied() {
            when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_measurement"), eq("r"), eq("123")))
                .thenReturn(true);

            Response response = request().path("/measurements/123")
                .post(Entity.json("{\"types\":[\"BP\"]}"));

            assertThat(response.getStatus()).isEqualTo(403);
            verify(mockSecurityInfoManager).isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(123));
            verifyNoInteractions(mockMeasurementManager);
        }

        @Test
        @DisplayName("should reject nonpositive patient identifiers before querying data")
        void shouldReturn400_whenPatientIdentifierInvalid() {
            Response response = request().path("/measurements/0")
                .post(Entity.json("{\"types\":[\"BP\"]}"));

            assertThat(response.getStatus()).isEqualTo(400);
            verifyNoInteractions(mockSecurityInfoManager, mockMeasurementManager);
        }
    }
}
