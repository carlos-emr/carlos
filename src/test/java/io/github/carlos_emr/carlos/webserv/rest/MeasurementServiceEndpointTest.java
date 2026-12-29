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
 * Modifications made by CARLOS Contributors in 2026: enforce CDS maintenance and disclosure compatibility.
 */
package io.github.carlos_emr.carlos.webserv.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.stream.Stream;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import io.github.carlos_emr.carlos.test.base.RestTestEntity;
import io.github.carlos_emr.carlos.test.base.RestTestResponse;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;

import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao;
import io.github.carlos_emr.carlos.commn.dao.ValidationsDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.Validations;
import io.github.carlos_emr.carlos.managers.MeasurementManager;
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
    private io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsLegacyProjectionService projections;

    @Mock
    private SecurityInfoManager mockSecurityInfoManager;

    @Mock
    private MeasurementManager mockMeasurementManager;

    @Mock
    private MeasurementTypeDao mockMeasurementTypeDao;

    @Mock
    private ValidationsDao mockValidationsDao;

    @Mock
    private DemographicDao mockDemographicDao;

    @Test
    void shouldReturnConflictInsteadOfEmptySubset_whenStructuredCareCannotBeProjected() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class),eq("_measurement"),eq("r"),eq("123"))).thenReturn(true);
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class),eq(123))).thenReturn(true);
        doThrow(io.github.carlos_emr.carlos.webserv.rest.util.RestHttpException.text(409, "Structured projection requires review"))
                .when(projections).requireRestSupported(123,java.util.Set.of("CareElements"));
        RestTestResponse response=request().path("/measurements/123").post(RestTestEntity.json("{\"types\":[\"BP\"]}"));
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.readEntity(String.class)).contains("requires review");
    }

    private MeasurementService measurementService;

    @Override
    protected List<Object> additionalServerProviders() {
        return List.of(new io.github.carlos_emr.carlos.webserv.rest.exceptionMapping.GeneralExceptionMapper());
    }

    @Override
    protected Object getServiceBean() {
        MeasurementService service = new MeasurementService();
        service.setSecurityInfoManager(mockSecurityInfoManager);
        service.setMeasurementManager(mockMeasurementManager);
        service.setTransactionManager(mock(org.springframework.transaction.PlatformTransactionManager.class));
        service.setDemographicDao(mockDemographicDao);
        service.setMeasurementTypeDao(mockMeasurementTypeDao);
        service.setValidationsDao(mockValidationsDao);
        service.setCdsLegacyProjectionService(projections);
        this.measurementService = service;
        return service;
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

            RestTestResponse response = request().path("/measurements/123")
                .post(RestTestEntity.json(json.toString()));

            assertThat(response.getStatus()).isEqualTo(200);
            var wireJson = responseJson(response);
            assertThat(wireJson.at("/measurements/BP").isArray()).isTrue();
            assertThat(wireJson.at("/measurements/BP")).hasSize(1);
            assertThat(wireJson.at("/measurements/BP/0/dataField").textValue()).isEqualTo("120/80");
            assertThat(wireJson.at("/measurements/BP/0/type").textValue()).isEqualTo("BP");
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

            RestTestResponse response = request().path("/measurements/123")
                .post(RestTestEntity.json("{\"types\":[\"WT\"]}"));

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

            RestTestResponse response = request().path("/measurements/456")
                .post(RestTestEntity.json(json.toString()));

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

            RestTestResponse response = request().path("/measurements/789")
                .post(RestTestEntity.json(json.toString()));

            assertThat(response.getStatus()).isEqualTo(200);
            var wireJson = responseJson(response);
            assertThat(wireJson.at("/measurements").isObject()).isTrue();
            assertThat(wireJson.at("/measurements")).isEmpty();
        }

        @Test
        @DisplayName("should deny patient-specific measurement access before querying data")
        void shouldReturn403_whenPatientMeasurementAccessDenied() {
            RestTestResponse response = request().path("/measurements/123")
                .post(RestTestEntity.json("{\"types\":[\"BP\"]}"));

            assertThat(response.getStatus()).isEqualTo(403);
            verify(mockSecurityInfoManager).hasPrivilege(any(LoggedInInfo.class), eq("_measurement"), eq("r"), eq("123"));
            verifyNoInteractions(mockMeasurementManager);
        }

        @Test
        @DisplayName("should deny a blocked chart even when measurement privileges allow reading")
        void shouldReturn403_whenPatientRecordAccessDenied() {
            when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_measurement"), eq("r"), eq("123")))
                .thenReturn(true);

            RestTestResponse response = request().path("/measurements/123")
                .post(RestTestEntity.json("{\"types\":[\"BP\"]}"));

            assertThat(response.getStatus()).isEqualTo(403);
            verify(mockSecurityInfoManager).isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(123));
            verifyNoInteractions(mockMeasurementManager);
        }

        @Test
        @DisplayName("should reject nonpositive patient identifiers before querying data")
        void shouldReturn400_whenPatientIdentifierInvalid() {
            RestTestResponse response = request().path("/measurements/0")
                .post(RestTestEntity.json("{\"types\":[\"BP\"]}"));

            assertThat(response.getStatus()).isEqualTo(400);
            verifyNoInteractions(mockSecurityInfoManager, mockMeasurementManager);
        }
    }

    @Nested
    @DisplayName("POST /measurements/{demographicNo}/new")
    class AddMeasurement {

        private void allowMeasurementWrite() {
            when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_measurement"), eq("w"), eq("123")))
                .thenReturn(true);
            when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(123)))
                .thenReturn(true);
            when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("123456");
        }

        private void allowCorrection() {
            allowMeasurementWrite();
            when(mockSecurityInfoManager.hasPrivilege(any(), eq("_measurement"), eq("d"), any())).thenReturn(true);
            when(mockDemographicDao.getDemographicById(123)).thenReturn(new Demographic());
            allowConfiguredBloodPressure();
        }

        private void withOriginalReading() {
            withOriginalReading("BP", "sitting position");
        }

        private void withOriginalReading(String type, String instruction) {
            when(mockMeasurementManager.correctMeasurement(any(), eq(123), eq(61), any())).thenAnswer(invocation -> {
                Measurement original = new Measurement(61);
                original.setType(type);
                original.setMeasuringInstruction(instruction);
                original.setDemographicId(123);
                original.setProviderNo("654321");
                java.util.function.UnaryOperator<Measurement> prepare = invocation.getArgument(3);
                return prepare.apply(original);
            });
        }

        @Test
        void shouldApplyUnicodeLimitForTheSelectedInstruction_whenCorrectingAReport() throws Exception {
            allowWriteToExistingPatient();
            when(mockSecurityInfoManager.hasPrivilege(any(), eq("_measurement"), eq("d"), any())).thenReturn(true);
            withOriginalReading("ECGT", "resting");
            configureType("ECGT", "exercise", "11");
            var rule = new Validations();
            rule.setMaxLength(4);
            when(mockValidationsDao.find(11)).thenReturn(rule);
            String report = "ECG" + new String(Character.toChars(0x1F493));
            String body = new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(
                java.util.Map.of("id", 61, "dataField", report, "measuringInstruction", "exercise"));

            try (RestTestResponse response = request().path("/measurements/123").put(RestTestEntity.json(body))) {
                assertThat(response.getStatus()).isEqualTo(200);
                var replacement = responseJson(response).path("measurement");
                assertThat(replacement.path("dataField").textValue()).isEqualTo(report);
                assertThat(replacement.path("measuringInstruction").textValue()).isEqualTo("exercise");
            }
        }

        @Test
        void shouldReturnTheOriginalId_whenCorrectionUsesTheIdInThePath() {
            allowCorrection();
            withOriginalReading();
            try (RestTestResponse response = request().path("/measurements/123/61/correct")
                    .post(RestTestEntity.json("{\"type\":\"BP\",\"dataField\":\"123/81\"}"))) {
                assertThat(response.getStatus()).isEqualTo(200);
                var json = responseJson(response);
                assertThat(json.at("/archivedMeasurementId").intValue()).isEqualTo(61);
                assertThat(json.at("/measurement/dataField").textValue()).isEqualTo("123/81");
            }
        }

        @Test
        void shouldReturnArchivedIdAndReplacement_whenCorrected() {
            allowCorrection();
            withOriginalReading();
            try (RestTestResponse response = request().path("/measurements/123")
                    .put(RestTestEntity.json("{\"id\":61,\"type\":\"BP\",\"dataField\":\"123/81\","
                            + "\"comments\":\"FAKE replacement\",\"dateObserved\":1770000000123}"))) {
                assertThat(response.getStatus()).isEqualTo(200);
                var body = responseJson(response);
                assertThat(body.at("/archivedId").intValue()).isEqualTo(61);
                assertThat(body.at("/measurement/type").textValue()).isEqualTo("BP");
                assertThat(body.at("/measurement/dataField").textValue()).isEqualTo("123/81");
                assertThat(body.at("/measurement/comments").textValue()).isEqualTo("FAKE replacement");
                assertThat(body.at("/measurement/providerNo").textValue()).isEqualTo("123456");
                assertThat(body.at("/measurement/dateObserved").longValue()).isEqualTo(1770000000000L);
                verify(projections).requireRestSupported(123, java.util.Set.of("CareElements"));
            }
        }

        @ParameterizedTest
        @ValueSource(strings = {"null", "0", "-1", "1.5", "\"61\"", "2147483648"})
        void shouldRejectInvalidId_whenCorrecting(String id) {
            try (RestTestResponse response = request().path("/measurements/123")
                    .put(RestTestEntity.json("{\"id\":" + id + ",\"dataField\":\"123/81\"}"))) {
                assertThat(response.getStatus()).isEqualTo(400);
                assertThat(responseJson(response).at("/code").textValue()).isEqualTo("INVALID_ID");
                verifyNoInteractions(mockMeasurementManager, mockDemographicDao);
            }
        }

        @ParameterizedTest
        @ValueSource(strings = {"global-delete", "patient-delete", "write", "record"})
        void shouldDenyCorrectionBeforeLookup_whenPrivilegeMissing(String denied) {
            allowMeasurementWrite();
            when(mockSecurityInfoManager.hasPrivilege(any(), eq("_measurement"), eq("d"),
                    org.mockito.ArgumentMatchers.isNull())).thenReturn(!denied.equals("global-delete"));
            when(mockSecurityInfoManager.hasPrivilege(any(), eq("_measurement"), eq("d"), eq("123")))
                    .thenReturn(!denied.equals("patient-delete"));
            when(mockSecurityInfoManager.hasPrivilege(any(), eq("_measurement"), eq("w"), eq("123")))
                    .thenReturn(!denied.equals("write"));
            when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(), eq(123)))
                    .thenReturn(!denied.equals("record"));
            try (RestTestResponse response = request().path("/measurements/123")
                    .put(RestTestEntity.json("{\"id\":61,\"dataField\":\"123/81\"}"))) {
                assertThat(response.getStatus()).isEqualTo(403);
                verifyNoInteractions(mockMeasurementManager, mockDemographicDao);
            }
        }

        @Test
        void shouldRejectChangingType_whenCorrecting() {
            allowCorrection();
            withOriginalReading();
            try (RestTestResponse response = request().path("/measurements/123")
                    .put(RestTestEntity.json("{\"id\":61,\"type\":\"WT\",\"dataField\":\"71\"}"))) {
                assertThat(response.getStatus()).isEqualTo(400);
                assertThat(responseJson(response).at("/code").textValue()).isEqualTo("TYPE_MISMATCH");
            }
        }

        @Test
        void shouldReturnNotFound_whenReadingUnknown() {
            allowCorrection();
            try (RestTestResponse response = request().path("/measurements/123")
                    .put(RestTestEntity.json("{\"id\":61,\"dataField\":\"123/81\"}"))) {
                assertThat(response.getStatus()).isEqualTo(404);
            }
        }

        /** BP as the ON and BC seeds configure it: sitting position, validation rule 6. */
        private void allowConfiguredBloodPressure() {
            configureSeededBloodPressureRule();
        }

        @Test
        @DisplayName("should record a new measurement for an authorized patient")
        void shouldRecordMeasurement_whenAuthorizedForPatient() {
            allowMeasurementWrite();
            when(mockDemographicDao.getDemographicById(123)).thenReturn(new Demographic());
            allowConfiguredBloodPressure();
            when(mockMeasurementManager.addMeasurementUnlessStored(any(LoggedInInfo.class), any(Measurement.class)))
                .thenAnswer(invocation -> invocation.getArgument(1));

            RestTestResponse response = request().path("/measurements/123/new")
                .post(RestTestEntity.json("{\"type\":\"BP\",\"dataField\":\"122/80\",\"comments\":\"New reading\","
                    + "\"measuringInstruction\":\"sitting position\",\"dateObserved\":1770000000000}"));

            assertThat(response.getStatus()).isEqualTo(200);
            var wireJson = responseJson(response);
            assertThat(wireJson.at("/type").textValue()).isEqualTo("BP");
            assertThat(wireJson.at("/demographicId").intValue()).isEqualTo(123);
            assertThat(wireJson.at("/providerNo").textValue()).isEqualTo("123456");
            assertThat(wireJson.at("/dataField").textValue()).isEqualTo("122/80");
            assertThat(wireJson.at("/comments").textValue()).isEqualTo("New reading");
            assertThat(wireJson.at("/measuringInstruction").textValue()).isEqualTo("sitting position");
            assertThat(wireJson.at("/dateObserved").longValue()).isEqualTo(1770000000000L);
            verify(mockMeasurementManager).addMeasurementUnlessStored(any(LoggedInInfo.class), argThat(measurement ->
                measurement.getDemographicId().equals(123)
                    && measurement.getType().equals("BP")
                    && measurement.getDataField().equals("122/80")
                    && measurement.getProviderNo().equals("123456")
                    && measurement.getComments().equals("New reading")
                    && measurement.getMeasuringInstruction().equals("sitting position")));
            verify(projections).requireRestSupported(123, java.util.Set.of("CareElements"));
            verify(mockValidationsDao).find(6);
        }

        @Test
        @DisplayName("should reject a new measurement without a type")
        void shouldReturn400_whenTypeIsMissing() {
            RestTestResponse response = request().path("/measurements/123/new")
                .post(RestTestEntity.json("{\"dataField\":\"122/80\"}"));

            assertThat(response.getStatus()).isEqualTo(400);
            verifyNoInteractions(mockSecurityInfoManager, mockMeasurementManager);
        }

        @Test
        @DisplayName("should reject a new measurement without a value")
        void shouldReturn400_whenDataFieldIsMissing() {
            RestTestResponse response = request().path("/measurements/123/new")
                .post(RestTestEntity.json("{\"type\":\"BP\"}"));

            assertThat(response.getStatus()).isEqualTo(400);
            verifyNoInteractions(mockSecurityInfoManager, mockMeasurementManager);
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {
            "-30610224000001",       // one millisecond below the DATETIME minimum
            "253402300799001",       // one millisecond above the DATETIME maximum
            "9223372036854775808",   // Long.MAX_VALUE + 1
            "18446745843709551616",  // wraps to 1770000000000, a valid past date: only canConvertToLong refuses it
            "1770000000000.5",
            "\"1770000000000\""})
        @DisplayName("should refuse a dateObserved that is not a storable epoch before any access check or lookup")
        void shouldReturn400_whenDateObservedIsNotAStorableEpoch(String raw) {
            RestTestResponse response = postNew("{\"type\":\"BP\",\"dataField\":\"122/80\",\"dateObserved\":" + raw + "}");

            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(responseJson(response).at("/code").textValue()).isEqualTo("INVALID_DATE_OBSERVED");
            verifyNoInteractions(mockSecurityInfoManager, mockDemographicDao, mockMeasurementTypeDao,
                mockValidationsDao, mockMeasurementManager);
        }

        @Test
        @DisplayName("should refuse writes without patient-scoped measurement privilege")
        void shouldReturn403_whenWritePrivilegeIsMissing() {
            RestTestResponse response = request().path("/measurements/123/new")
                .post(RestTestEntity.json("{\"type\":\"BP\",\"dataField\":\"122/80\"}"));

            assertThat(response.getStatus()).isEqualTo(403);
            verify(mockSecurityInfoManager)
                .hasPrivilege(any(LoggedInInfo.class), eq("_measurement"), eq("w"), eq("123"));
            verifyNoInteractions(mockMeasurementManager);
        }

        @Test
        @DisplayName("should refuse new measurements when patient record access is blocked")
        void shouldReturn403_whenPatientRecordAccessIsDenied() {
            when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_measurement"), eq("w"), eq("123")))
                .thenReturn(true);

            RestTestResponse response = request().path("/measurements/123/new")
                .post(RestTestEntity.json("{\"type\":\"BP\",\"dataField\":\"122/80\"}"));

            assertThat(response.getStatus()).isEqualTo(403);
            verify(mockSecurityInfoManager).isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(123));
            verifyNoInteractions(mockMeasurementManager);
        }

        @Test
        @DisplayName("should not accept caller-controlled measurement identity fields")
        void shouldReturn400_whenRequestAttemptsToChangeOwnership() {
            allowMeasurementWrite();

            RestTestResponse response = request().path("/measurements/123/new")
                .post(RestTestEntity.json("{\"type\":\"BP\",\"dataField\":\"122/80\",\"demographicId\":789}"));

            assertThat(response.getStatus()).isEqualTo(400);
            verifyNoInteractions(mockMeasurementManager);
        }

        @Test
        @DisplayName("should reject a measurement when the patient does not exist")
        void shouldReturn404_whenPatientDoesNotExist() {
            allowMeasurementWrite();

            RestTestResponse response = request().path("/measurements/123/new")
                .post(RestTestEntity.json("{\"type\":\"BP\",\"dataField\":\"122/80\"}"));

            assertThat(response.getStatus()).isEqualTo(404);
            verify(mockDemographicDao).getDemographicById(123);
            verifyNoInteractions(mockMeasurementManager);
        }

        @Test
        @DisplayName("should reject a measurement type that is not configured")
        void shouldReturn400_whenMeasurementTypeIsUnknown() {
            allowMeasurementWrite();
            when(mockDemographicDao.getDemographicById(123)).thenReturn(new Demographic());

            RestTestResponse response = request().path("/measurements/123/new")
                .post(RestTestEntity.json("{\"type\":\"UNKNOWN\",\"dataField\":\"123\"}"));

            assertThat(response.getStatus()).isEqualTo(400);
            verify(mockMeasurementTypeDao).findByType("UNKNOWN");
            assertThat(responseJson(response).at("/code").textValue()).isEqualTo("UNKNOWN_TYPE");
            verifyNoInteractions(mockMeasurementManager);
        }

        @Test
        @DisplayName("should reject a nonnumeric value when the configured type requires numeric input")
        void shouldReturn400_whenNumericValidationFails() {
            allowMeasurementWrite();
            when(mockDemographicDao.getDemographicById(123)).thenReturn(new Demographic());

            configureSeededWeight();

            RestTestResponse response = request().path("/measurements/123/new")
                .post(RestTestEntity.json("{\"type\":\"WT\",\"dataField\":\"not-a-number\"}"));

            assertThat(response.getStatus()).isEqualTo(400);
            verify(mockValidationsDao).find(5);
            verifyNoInteractions(mockMeasurementManager);
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"NaN", "Infinity", "-Infinity", "0x1p3", "5d", "1e3", "1e999"})
        @DisplayName("should reject a value that is not a plain finite decimal when the type requires numeric input")
        void shouldReturn400_whenNumericValueIsNotFinite(String value) {
            allowWriteToExistingPatient();
            configureSeededAlkalinePhosphatase();

            RestTestResponse response = postNew("{\"type\":\"ALP\",\"dataField\":\"" + value + "\"}");

            assertThat(response.getStatus()).isEqualTo(400);
            verifyNoInteractions(mockMeasurementManager);
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"2026/01/31", "2026-02-30", "2026-01-31x", "31-01-2026", "yesterday"})
        @DisplayName("should reject a value that is not a yyyy-MM-dd date when the rule is date-only")
        void shouldReturn400_whenDateRuleValueIsNotADate(String value) {
            allowWriteToExistingPatient();
            configureSeededExpectedDeliveryDate();

            RestTestResponse response = postNew("{\"type\":\"EDC\",\"dataField\":\"" + value + "\"}");

            assertThat(response.getStatus()).isEqualTo(400);
            verifyNoInteractions(mockMeasurementManager);
        }

        @Test
        @DisplayName("should accept a yyyy-MM-dd value when the rule is date-only")
        void shouldRecordMeasurement_whenDateRuleValueIsADate() {
            allowWriteToExistingPatient();
            configureSeededExpectedDeliveryDate();
            when(mockMeasurementManager.addMeasurement(any(), any())).thenAnswer(call -> call.getArgument(1));

            RestTestResponse response = postNew("{\"type\":\"EDC\",\"dataField\":\"2026-01-31\"}");

            assertThat(response.getStatus()).isEqualTo(200);
            verify(mockMeasurementManager).addMeasurement(any(), any());
        }

        private MeasurementType configureType(String typeCode, String instruction, String validationId) {
            MeasurementType type = new MeasurementType();
            type.setType(typeCode);
            type.setMeasuringInstruction(instruction);
            type.setValidation(validationId);
            when(mockMeasurementTypeDao.findByTypeAndMeasuringInstruction(typeCode, instruction))
                .thenReturn(List.of(type));
            when(mockMeasurementTypeDao.findByType(typeCode)).thenReturn(List.of(type));
            return type;
        }

        /** The seeded "Blood Pressure" rule (validations row 6 in the ON and BC data). */
        private void configureSeededBloodPressureRule() {
            configureType("BP", "sitting position", "6");
            Validations rule = new Validations();
            rule.setRegularExp("[0-9]{2,3}/{1}[0-9]{2,3}");
            when(mockValidationsDao.find(6)).thenReturn(rule);
        }

        private void allowWriteToExistingPatient() {
            allowMeasurementWrite();
            when(mockDemographicDao.getDemographicById(123)).thenReturn(new Demographic());
        }

        private RestTestResponse postNew(String body) {
            return request().path("/measurements/123/new").post(RestTestEntity.json(body));
        }

        @ParameterizedTest
        @ValueSource(strings = {"[]", "\"BP\"", "true", "123"})
        void shouldReturnStructuredError_whenMeasurementBodyIsNotAnObject(String payload) {
            try (RestTestResponse response = postNew(payload)) {
                assertThat(response.getStatus()).isEqualTo(400);
                assertThat(response.readEntity(String.class)).contains("INVALID_REQUEST");
            }
            verifyNoInteractions(mockMeasurementManager);
        }

        @Test
        void shouldAcceptSlash_whenMeasurementIsNotBloodPressure() {
            allowWriteToExistingPatient();
            configureType("ARM", "", "77");
            Validations rule = new Validations();
            rule.setRegularExp("(Left|Right)/Arm");
            when(mockValidationsDao.find(77)).thenReturn(rule);
            when(mockMeasurementManager.addMeasurement(any(), any())).thenAnswer(call -> call.getArgument(1));
            try (RestTestResponse response = postNew("{\"type\":\"ARM\",\"dataField\":\"Left/Arm\"}")) {
                assertThat(response.getStatus()).isEqualTo(200);
            }
        }

        /** A clinic text type for OCR'd ECG reports; validation "11" is the seeded "No Validations" rule. */
        private Validations configureEcgTextType(Integer maxLength) {
            configureType("ECGT", "", "11");
            Validations rule = new Validations();
            rule.setName("No Validations");
            rule.setMaxLength(maxLength);
            when(mockValidationsDao.find(11)).thenReturn(rule);
            return rule;
        }

        private static String ecgReport(int length) {
            String text = "FAKE sinus rhythm, rate 72 bpm.\nNo acute ST changes. ";
            return text.repeat(length / text.length() + 1).substring(0, length);
        }

        @ParameterizedTest(name = "{0} characters")
        @ValueSource(ints = {256, 511, MeasurementService.API_DATA_FIELD_MAX_LENGTH})
        @DisplayName("should record a free-text report longer than 255 characters up to the API ceiling")
        void shouldRecordFreeTextReport_upToApiCeiling(int length) throws Exception {
            allowWriteToExistingPatient();
            configureEcgTextType(null);
            when(mockMeasurementManager.addMeasurement(any(LoggedInInfo.class), any(Measurement.class)))
                .thenAnswer(invocation -> invocation.getArgument(1));
            String report = ecgReport(length);

            RestTestResponse response = postNew(new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(
                java.util.Map.of("type", "ECGT", "dataField", report)));

            assertThat(response.getStatus()).isEqualTo(200);
            verify(mockMeasurementManager).addMeasurement(any(LoggedInInfo.class),
                argThat(measurement -> report.equals(measurement.getDataField())));
        }

        @Test
        @DisplayName("should count a supplementary character as one toward the report and comments limits")
        void shouldCountCodePoints_whenTextHasSupplementaryCharacters() throws Exception {
            allowWriteToExistingPatient();
            configureEcgTextType(null);
            when(mockMeasurementManager.addMeasurement(any(LoggedInInfo.class), any(Measurement.class)))
                .thenAnswer(invocation -> invocation.getArgument(1));
            // U+1F493 is two UTF-16 units but one character in the utf8mb4 column.
            String heart = new String(Character.toChars(0x1F493));
            String report = heart.repeat(MeasurementService.API_DATA_FIELD_MAX_LENGTH);
            String comments = heart.repeat(255);

            RestTestResponse response = postNew(new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(
                java.util.Map.of("type", "ECGT", "dataField", report, "comments", comments)));

            assertThat(response.getStatus()).isEqualTo(200);
            verify(mockMeasurementManager).addMeasurement(any(LoggedInInfo.class),
                argThat(measurement -> report.equals(measurement.getDataField())
                    && comments.equals(measurement.getComments())));
        }

        @Test
        @DisplayName("should refuse a report one supplementary character over the API ceiling")
        void shouldRefuseReport_whenCodePointsExceedApiCeiling() throws Exception {
            String heart = new String(Character.toChars(0x1F493));

            RestTestResponse response = postNew(new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(
                java.util.Map.of("type", "ECGT",
                    "dataField", heart.repeat(MeasurementService.API_DATA_FIELD_MAX_LENGTH + 1))));

            assertThat(response.getStatus()).isEqualTo(400);
            verifyNoInteractions(mockMeasurementManager);
        }

        @Test
        @DisplayName("should not apply the blood pressure check to a free-text rule whose value contains a slash")
        void shouldRecordFreeText_whenValueHasSlashUnderNonBloodPressureRule() throws Exception {
            allowWriteToExistingPatient();
            configureType("ECGT", "", "11");
            Validations rule = new Validations();
            rule.setName("Free text report");
            rule.setRegularExp("[\\s\\S]*");
            when(mockValidationsDao.find(11)).thenReturn(rule);
            when(mockMeasurementManager.addMeasurement(any(LoggedInInfo.class), any(Measurement.class)))
                .thenAnswer(invocation -> invocation.getArgument(1));

            RestTestResponse response = postNew("{\"type\":\"ECGT\",\"dataField\":\"FAKE 1/2 mm ST depression\"}");

            assertThat(response.getStatus()).isEqualTo(200);
            verify(mockMeasurementManager).addMeasurement(any(LoggedInInfo.class), any(Measurement.class));
        }

        @Test
        @DisplayName("should still refuse a blood pressure whose diastolic exceeds its systolic")
        void shouldRefuseBloodPressure_whenDiastolicExceedsSystolic() {
            allowWriteToExistingPatient();
            configureSeededBloodPressureRule();

            RestTestResponse response = postNew("{\"type\":\"BP\",\"dataField\":\"80/122\"}");

            assertThat(response.getStatus()).isEqualTo(400);
            verifyNoInteractions(mockMeasurementManager);
        }

        @Test
        void shouldApplyConfiguredLengthLimitsInUnicodeCodePoints() throws Exception {
            allowWriteToExistingPatient();
            int limit = MeasurementService.API_DATA_FIELD_MAX_LENGTH;
            configureEcgTextType(limit).setMinLength(limit);
            String heart = new String(Character.toChars(0x1F493));
            var mapper = new com.fasterxml.jackson.databind.ObjectMapper();

            String shortReport = ecgReport(limit - 2) + heart;
            assertThat(postNew(mapper.writeValueAsString(
                java.util.Map.of("type", "ECGT", "dataField", shortReport))).getStatus()).isEqualTo(400);
            verifyNoInteractions(mockMeasurementManager);

            when(mockMeasurementManager.addMeasurement(any(LoggedInInfo.class), any(Measurement.class)))
                .thenAnswer(invocation -> invocation.getArgument(1));
            String report = ecgReport(limit - 1) + heart;
            assertThat(postNew(mapper.writeValueAsString(
                java.util.Map.of("type", "ECGT", "dataField", report))).getStatus()).isEqualTo(200);
            verify(mockMeasurementManager).addMeasurement(any(LoggedInInfo.class),
                argThat(measurement -> report.equals(measurement.getDataField())));
        }

        @Test
        @DisplayName("should refuse a report longer than its type's own maxLength rule")
        void shouldRefuseReport_whenLongerThanTypeMaxLength() throws Exception {
            allowWriteToExistingPatient();
            configureEcgTextType(300);

            RestTestResponse response = postNew(new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(
                java.util.Map.of("type", "ECGT", "dataField", ecgReport(301))));

            assertThat(response.getStatus()).isEqualTo(400);
            verifyNoInteractions(mockMeasurementManager);
        }

        static Stream<Arguments> malformedMeasurementBodies() {
            String tooLong = "x".repeat(MeasurementService.API_DATA_FIELD_MAX_LENGTH + 1);
            return Stream.of(
                Arguments.of("empty object", "{}"),
                Arguments.of("blank type", "{\"type\":\"  \",\"dataField\":\"1\"}"),
                Arguments.of("type longer than 50 characters",
                    "{\"type\":\"" + "T".repeat(51) + "\",\"dataField\":\"1\"}"),
                Arguments.of("non-text type", "{\"type\":5,\"dataField\":\"1\"}"),
                Arguments.of("control-only dataField", "{\"type\":\"BP\",\"dataField\":\"\\u0000\"}"),
                Arguments.of("blank dataField", "{\"type\":\"BP\",\"dataField\":\" \"}"),
                Arguments.of("dataField longer than the API limit",
                    "{\"type\":\"BP\",\"dataField\":\"" + tooLong + "\"}"),
                Arguments.of("non-text dataField", "{\"type\":\"BP\",\"dataField\":120}"),
                Arguments.of("null type", "{\"type\":null,\"dataField\":\"1\"}"),
                Arguments.of("null dataField", "{\"type\":\"BP\",\"dataField\":null}"),
                Arguments.of("comments longer than 255 characters",
                    "{\"type\":\"BP\",\"dataField\":\"1\",\"comments\":\"" + "c".repeat(256) + "\"}"),
                Arguments.of("non-text comments", "{\"type\":\"BP\",\"dataField\":\"1\",\"comments\":5}"),
                Arguments.of("measuringInstruction longer than 255 characters",
                    "{\"type\":\"BP\",\"dataField\":\"1\",\"measuringInstruction\":\"" + "i".repeat(256) + "\"}"),
                Arguments.of("non-text measuringInstruction",
                    "{\"type\":\"BP\",\"dataField\":\"1\",\"measuringInstruction\":true}"),
                Arguments.of("text dateObserved",
                    "{\"type\":\"BP\",\"dataField\":\"1\",\"dateObserved\":\"2026-01-01\"}"),
                Arguments.of("fractional dateObserved",
                    "{\"type\":\"BP\",\"dataField\":\"1\",\"dateObserved\":1770000000000.5}"),
                Arguments.of("dateObserved before the DATETIME minimum",
                    "{\"type\":\"BP\",\"dataField\":\"1\",\"dateObserved\":-30610224000001}"),
                Arguments.of("unsupported server-set field", "{\"type\":\"BP\",\"dataField\":\"1\",\"id\":5}"));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("malformedMeasurementBodies")
        @DisplayName("should reject a malformed body before any access check or save")
        void shouldReturn400BeforeAccessCheck_whenBodyIsMalformed(String description, String body) {
            RestTestResponse response = postNew(body);

            assertThat(response.getStatus()).as(description).isEqualTo(400);
            verifyNoInteractions(mockSecurityInfoManager, mockMeasurementTypeDao, mockMeasurementManager);
        }

        @ParameterizedTest(name = "demographicNo {0}")
        @ValueSource(ints = {0, -1})
        @DisplayName("should reject nonpositive patient identifiers before any access check")
        void shouldReturn400_whenPatientIdentifierIsNotPositive(int demographicNo) {
            RestTestResponse response = request().path("/measurements/" + demographicNo + "/new")
                .post(RestTestEntity.json("{\"type\":\"BP\",\"dataField\":\"122/80\"}"));

            assertThat(response.getStatus()).isEqualTo(400);
            verifyNoInteractions(mockSecurityInfoManager, mockMeasurementManager);
        }

        @Test
        @DisplayName("should accept dateObserved at the lower end of the database DATETIME range")
        void shouldRecordMeasurement_whenDateObservedIsAtLowerRangeBoundary() {
            long dateObserved = io.github.carlos_emr.carlos.managers.MeasurementManagerImpl
                .minDatabaseDateTimeMillis(java.util.TimeZone.getDefault());
            allowWriteToExistingPatient();
            allowConfiguredBloodPressure();
            when(mockMeasurementManager.addMeasurementUnlessStored(any(LoggedInInfo.class), any(Measurement.class)))
                .thenAnswer(invocation -> invocation.getArgument(1));

            RestTestResponse response = postNew("{\"type\":\"BP\",\"dataField\":\"122/80\","
                + "\"measuringInstruction\":\"sitting position\",\"dateObserved\":" + dateObserved + "}");

            assertThat(response.getStatus()).isEqualTo(200);
            verify(mockMeasurementManager).addMeasurementUnlessStored(any(LoggedInInfo.class), argThat(measurement ->
                measurement.getDateObserved().getTime() == dateObserved));

            RestTestResponse belowBoundary = postNew("{\"type\":\"BP\",\"dataField\":\"122/80\","
                + "\"measuringInstruction\":\"sitting position\",\"dateObserved\":" + (dateObserved - 1_000L) + "}");
            assertThat(belowBoundary.getStatus()).isEqualTo(400);
            assertThat(responseJson(belowBoundary).at("/code").textValue()).isEqualTo("INVALID_DATE_OBSERVED");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"upper DATETIME bound", "one day ahead", "just past the skew allowance"})
        @DisplayName("should refuse a dateObserved in the future, which would rank as the current reading")
        void shouldReturn400_whenDateObservedIsInFuture(String description) {
            long now = System.currentTimeMillis();
            long dateObserved = switch (description) {
                case "upper DATETIME bound" -> 253402300799000L;
                case "one day ahead" -> now + 24L * 60L * 60L * 1000L;
                default -> now + MeasurementService.MAX_FUTURE_SKEW_MILLIS + 60_000L;
            };

            RestTestResponse response = postNew("{\"type\":\"BP\",\"dataField\":\"122/80\","
                + "\"measuringInstruction\":\"sitting position\",\"dateObserved\":" + dateObserved + "}");

            assertThat(response.getStatus()).as(description).isEqualTo(400);
            assertThat(responseJson(response).at("/code").textValue()).isEqualTo("DATE_OBSERVED_IN_FUTURE");
            verifyNoInteractions(mockSecurityInfoManager, mockMeasurementTypeDao, mockMeasurementManager);
        }

        @Test
        @DisplayName("should accept a dateObserved slightly ahead of the server clock, within the skew allowance")
        void shouldRecordMeasurement_whenDateObservedIsWithinClockSkew() {
            long dateObserved = System.currentTimeMillis() + 60_000L;
            allowWriteToExistingPatient();
            allowConfiguredBloodPressure();
            when(mockMeasurementManager.addMeasurementUnlessStored(any(LoggedInInfo.class), any(Measurement.class)))
                .thenAnswer(invocation -> invocation.getArgument(1));

            RestTestResponse response = postNew("{\"type\":\"BP\",\"dataField\":\"122/80\","
                + "\"measuringInstruction\":\"sitting position\",\"dateObserved\":" + dateObserved + "}");

            assertThat(response.getStatus()).isEqualTo(200);
            verify(mockMeasurementManager).addMeasurementUnlessStored(any(LoggedInInfo.class), any(Measurement.class));
        }

        @ParameterizedTest(name = "\"{0}\"")
        @ValueSource(strings = {"ab", "abcdefg"})
        @DisplayName("should reject a value shorter or longer than the configured length rule")
        void shouldReturn400_whenValueViolatesConfiguredLength(String value) {
            allowWriteToExistingPatient();
            configureType("NT", "", "3");
            Validations rule = new Validations();
            rule.setMinLength(3);
            rule.setMaxLength(6);
            when(mockValidationsDao.find(3)).thenReturn(rule);

            RestTestResponse response = postNew("{\"type\":\"NT\",\"dataField\":\"" + value + "\"}");

            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(responseJson(response).at("/code").textValue()).isEqualTo("VALUE_REJECTED");
            verifyNoInteractions(mockMeasurementManager);
        }

        @ParameterizedTest(name = "\"{0}\"")
        @ValueSource(strings = {"abc", "abcdef"})
        @DisplayName("should accept a value at either end of the configured length rule")
        void shouldRecordMeasurement_whenValueIsAtConfiguredLengthBoundary(String value) {
            allowWriteToExistingPatient();
            configureType("NT", "", "3");
            Validations rule = new Validations();
            rule.setMinLength(3);
            rule.setMaxLength(6);
            when(mockValidationsDao.find(3)).thenReturn(rule);
            when(mockMeasurementManager.addMeasurement(any(LoggedInInfo.class), any(Measurement.class)))
                .thenAnswer(invocation -> invocation.getArgument(1));

            RestTestResponse response = postNew("{\"type\":\"NT\",\"dataField\":\"" + value + "\"}");

            assertThat(response.getStatus()).isEqualTo(200);
            verify(mockMeasurementManager).addMeasurement(any(LoggedInInfo.class), any(Measurement.class));
        }

        @Test
        @DisplayName("should treat optional fields sent as JSON null as left out")
        void shouldTreatNullOptionalFieldsAsOmitted_whenSentExplicitly() {
            allowWriteToExistingPatient();
            configureType("HT", "", null);
            when(mockMeasurementManager.addMeasurement(any(LoggedInInfo.class), any(Measurement.class)))
                .thenAnswer(invocation -> invocation.getArgument(1));
            long before = System.currentTimeMillis() - 1000;

            RestTestResponse response = postNew("{\"type\":\"HT\",\"dataField\":\"170\","
                + "\"comments\":null,\"measuringInstruction\":null,\"dateObserved\":null}");

            long after = System.currentTimeMillis();
            assertThat(response.getStatus()).isEqualTo(200);
            verify(mockMeasurementManager).addMeasurement(any(LoggedInInfo.class), argThat(measurement ->
                measurement.getComments().isEmpty()
                    && measurement.getMeasuringInstruction().isEmpty()
                    && measurement.getDateObserved().getTime() >= before
                    && measurement.getDateObserved().getTime() <= after));
            // A null dateObserved is a new reading at "now", not a retry of a stored one.
            verify(mockMeasurementManager, never()).addMeasurementUnlessStored(any(), any());
        }

        @Test
        @DisplayName("should store empty optional text and observe the reading now when only required fields are sent")
        void shouldStoreEmptyOptionalFields_whenOnlyRequiredFieldsSent() {
            allowWriteToExistingPatient();
            configureType("HT", "", null);
            when(mockMeasurementManager.addMeasurement(any(LoggedInInfo.class), any(Measurement.class)))
                .thenAnswer(invocation -> invocation.getArgument(1));
            long before = System.currentTimeMillis() - 1000;

            RestTestResponse response = postNew("{\"type\":\"HT\",\"dataField\":\"170\"}");

            long after = System.currentTimeMillis();
            assertThat(response.getStatus()).isEqualTo(200);
            // Without a date the reading would sort below every dated one and never become current.
            verify(mockMeasurementManager).addMeasurement(any(LoggedInInfo.class), argThat(measurement ->
                measurement.getComments().isEmpty()
                    && measurement.getMeasuringInstruction().isEmpty()
                    && measurement.getDateObserved() != null
                    && measurement.getDateObserved().getTime() >= before
                    && measurement.getDateObserved().getTime() <= after
                    && measurement.getDateObserved().getTime() % 1000 == 0));
            verify(mockMeasurementManager, never()).addMeasurementUnlessStored(any(), any());
        }

        @Test
        @DisplayName("should record a blood pressure that satisfies the seeded blood pressure rule")
        void shouldRecordMeasurement_whenValueSatisfiesSeededBloodPressureRule() {
            allowWriteToExistingPatient();
            configureSeededBloodPressureRule();
            when(mockMeasurementManager.addMeasurement(any(LoggedInInfo.class), any(Measurement.class)))
                .thenAnswer(invocation -> invocation.getArgument(1));

            RestTestResponse response = postNew(
                "{\"type\":\"BP\",\"dataField\":\"122/80\",\"measuringInstruction\":\"sitting position\"}");

            assertThat(response.getStatus()).isEqualTo(200);
            verify(mockValidationsDao).find(6);
            verify(mockMeasurementManager).addMeasurement(any(LoggedInInfo.class), any(Measurement.class));
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"80/122", "350/80", "high", "122-80", "1220/80"})
        @DisplayName("should reject a blood pressure the seeded blood pressure rule refuses")
        void shouldReturn400_whenValueViolatesSeededBloodPressureRule(String value) {
            allowWriteToExistingPatient();
            configureSeededBloodPressureRule();

            RestTestResponse response = postNew("{\"type\":\"BP\",\"dataField\":\"" + value
                + "\",\"measuringInstruction\":\"sitting position\"}");

            assertThat(response.getStatus()).isEqualTo(400);
            verifyNoInteractions(mockMeasurementManager);
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"301", "-1"})
        @DisplayName("should reject a value outside the configured numeric range")
        void shouldReturn400_whenValueIsOutsideConfiguredRange(String value) {
            allowWriteToExistingPatient();
            configureSeededWeight();

            RestTestResponse response = postNew("{\"type\":\"WT\",\"dataField\":\"" + value + "\"}");

            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(responseJson(response).at("/code").textValue()).isEqualTo("VALUE_REJECTED");
            verifyNoInteractions(mockMeasurementManager);
        }

        static Stream<Arguments> decimalsOutsideBounds() {
            return Stream.of(
                Arguments.of(0.0, 100.0, "-0." + "0".repeat(324) + "1"),
                Arguments.of(0.0, 100.0, "100.000000000000001"),
                Arguments.of(1.5, 10.0, "1.49999999999999999"),
                Arguments.of(-1.5, 0.0, "-1.50000000000000001"));
        }

        @ParameterizedTest
        @MethodSource("decimalsOutsideBounds")
        void shouldReturn400_whenRoundingToDoubleWouldHideARangeViolation(double min, double max, String value) {
            allowWriteToExistingPatient();
            configureType("BMI", "BMI", "4");
            var rule = new Validations();
            rule.setNumeric(true);
            rule.setMinValue(min);
            rule.setMaxValue(max);
            when(mockValidationsDao.find(4)).thenReturn(rule);

            RestTestResponse response = postNew("{\"type\":\"BMI\",\"dataField\":\"" + value + "\"}");

            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(responseJson(response).at("/code").textValue()).isEqualTo("VALUE_REJECTED");
            verifyNoInteractions(mockMeasurementManager);
        }

        @Test
        void shouldEnforceConfiguredBounds_whenNumericFlagIsAbsent() {
            allowWriteToExistingPatient();
            configureType("SC", "", "80");
            var rule = new Validations();
            rule.setMinValue(1.0);
            rule.setMaxValue(5.0);
            when(mockValidationsDao.find(80)).thenReturn(rule);

            RestTestResponse response = postNew("{\"type\":\"SC\",\"dataField\":\"5.0000000000000001\"}");

            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(responseJson(response).at("/code").textValue()).isEqualTo("VALUE_REJECTED");
            verifyNoInteractions(mockMeasurementManager);
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"0", "300", "82.5", "299.99999999999999999", "300.00000000000000000"})
        @DisplayName("should accept a value at either end of the seeded 0 to 300 rule")
        void shouldRecordMeasurement_whenValueIsWithinConfiguredRange(String value) {
            allowWriteToExistingPatient();
            configureSeededWeight();
            when(mockMeasurementManager.addMeasurement(any(LoggedInInfo.class), any(Measurement.class)))
                .thenAnswer(invocation -> invocation.getArgument(1));

            RestTestResponse response = postNew("{\"type\":\"WT\",\"dataField\":\"" + value + "\"}");

            assertThat(response.getStatus()).isEqualTo(200);
            verify(mockMeasurementManager).addMeasurement(any(LoggedInInfo.class),
                argThat(measurement -> value.equals(measurement.getDataField())
                    && "in kg".equals(measurement.getMeasuringInstruction())));
        }

        @ParameterizedTest
        @ValueSource(strings = {"0", "1250", "0.5"})
        @DisplayName("should accept zero and positive numbers for the seeded nonnegative rule")
        void shouldRecordMeasurement_whenValueSatisfiesNonnegativeRule(String value) {
            allowWriteToExistingPatient();
            configureSeededAlkalinePhosphatase();
            when(mockMeasurementManager.addMeasurement(any(LoggedInInfo.class), any(Measurement.class)))
                .thenAnswer(invocation -> invocation.getArgument(1));

            RestTestResponse response = postNew("{\"type\":\"ALP\",\"dataField\":\"" + value + "\"}");

            assertThat(response.getStatus()).isEqualTo(200);
        }

        @ParameterizedTest
        @ValueSource(strings = {"abc", "-1", "-0.01"})
        @DisplayName("should reject text and negative values for the seeded nonnegative rule")
        void shouldReturn400_whenValueViolatesNonnegativeRule(String value) {
            allowWriteToExistingPatient();
            configureSeededAlkalinePhosphatase();

            RestTestResponse response = postNew("{\"type\":\"ALP\",\"dataField\":\"" + value + "\"}");

            assertThat(response.getStatus()).isEqualTo(400);
            verifyNoInteractions(mockMeasurementManager);
        }

        /** Seeded rule 5, "Numeric Value: 0 to 300", which WT (in kg) and HT (in cm) use. */
        private static Validations seededWeightRule() {
            Validations rule = new Validations();
            rule.setMaxValue(300.0);
            rule.setMinValue(0.0);
            rule.setNumeric(true);
            return rule;
        }

        private void configureSeededWeight() {
            configureType("WT", "in kg", "5");
            when(mockValidationsDao.find(5)).thenReturn(seededWeightRule());
        }

        /** Seeded rule 14, "Numeric Value greater than or equal to 0": the name supplies the lower bound. */
        private void configureSeededAlkalinePhosphatase() {
            configureType("ALP", "U/L Range 50-300", "14");
            Validations rule = new Validations();
            rule.setName("Numeric Value greater than or equal to 0");
            rule.setMaxValue(0.0);
            rule.setMinValue(0.0);
            rule.setMaxLength(0);
            rule.setMinLength(0);
            rule.setNumeric(true);
            rule.setDate(false);
            when(mockValidationsDao.find(14)).thenReturn(rule);
        }

        /** Seeded rule 13, "Date", which EDC, LMP and DOLE use. */
        private static Validations seededDateRule() {
            Validations rule = new Validations();
            rule.setDate(true);
            return rule;
        }

        private void configureSeededExpectedDeliveryDate() {
            configureType("EDC", "yyyy-mm-dd", "13");
            when(mockValidationsDao.find(13)).thenReturn(seededDateRule());
        }

        private static MeasurementType typeRow(String code, String instruction, String validation) {
            MeasurementType type = new MeasurementType();
            type.setType(code);
            type.setMeasuringInstruction(instruction);
            type.setValidation(validation);
            return type;
        }

        @Test
        void shouldRejectPaddedInstruction_whenDatabaseIgnoresTrailingSpaces() {
            allowWriteToExistingPatient();
            when(mockMeasurementTypeDao.findByTypeAndMeasuringInstruction("BP", "sitting position "))
                    .thenReturn(List.of(typeRow("BP", "sitting position", "6")));

            try (RestTestResponse response = postNew("{\"type\":\"BP\",\"dataField\":\"122/80\","
                    + "\"measuringInstruction\":\"sitting position \"}")) {
                assertThat(response.getStatus()).isEqualTo(400);
                assertThat(responseJson(response).path("code").textValue()).isEqualTo("UNKNOWN_TYPE");
            }
            verifyNoInteractions(mockMeasurementManager, mockValidationsDao);
        }

        @Test
        @DisplayName("should reject a type and instruction that match configured types with different rules")
        void shouldReturn400_whenMeasurementTypeIsAmbiguous() {
            allowWriteToExistingPatient();
            when(mockMeasurementTypeDao.findByTypeAndMeasuringInstruction("BP", "sitting position"))
                .thenReturn(List.of(typeRow("BP", "sitting position", "6"), typeRow("BP", "sitting position", "11")));

            RestTestResponse response = postNew(
                "{\"type\":\"BP\",\"dataField\":\"122/80\",\"measuringInstruction\":\"sitting position\"}");

            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(responseJson(response).at("/code").textValue()).isEqualTo("AMBIGUOUS_TYPE");
            verifyNoInteractions(mockValidationsDao, mockMeasurementManager);
        }

        @Test
        @DisplayName("should ask for the instruction when the type is configured with several and none is sent")
        void shouldReturn400_whenInstructionOmittedForMultiInstructionType() {
            allowWriteToExistingPatient();
            // FEET is seeded with five instructions (pulses, reflexes, ...) sharing rule 7.
            when(mockMeasurementTypeDao.findByType("FEET")).thenReturn(List.of(
                typeRow("FEET", "pulses (Yes/No)", "7"), typeRow("FEET", "reflexes (Yes/No)", "7")));

            RestTestResponse response = postNew("{\"type\":\"FEET\",\"dataField\":\"Yes\"}");

            assertThat(response.getStatus()).isEqualTo(400);
            var body = responseJson(response);
            assertThat(body.at("/code").textValue()).isEqualTo("INSTRUCTION_REQUIRED");
            assertThat(body.at("/message").textValue()).isEqualTo("measuringInstruction is required for this type");
            verifyNoInteractions(mockMeasurementManager);
        }

        @Test
        @DisplayName("should use the type's only configured instruction when none is sent")
        void shouldUseConfiguredInstruction_whenTypeHasOnlyOne() {
            allowWriteToExistingPatient();
            when(mockMeasurementTypeDao.findByType("WT")).thenReturn(List.of(typeRow("WT", "in kg", "5")));
            when(mockValidationsDao.find(5)).thenReturn(seededWeightRule());
            when(mockMeasurementManager.addMeasurement(any(LoggedInInfo.class), any(Measurement.class)))
                .thenAnswer(invocation -> invocation.getArgument(1));

            RestTestResponse response = postNew("{\"type\":\"WT\",\"dataField\":\"82\"}");

            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(responseJson(response).at("/measuringInstruction").textValue()).isEqualTo("in kg");
            verify(mockMeasurementManager).addMeasurement(any(LoggedInInfo.class),
                argThat(measurement -> "in kg".equals(measurement.getMeasuringInstruction())));
        }

        @Test
        @DisplayName("should treat a type configured twice with the same instruction and rule as one type")
        void shouldRecordMeasurement_whenTypeIsSeededTwiceIdentically() {
            allowWriteToExistingPatient();
            // LMP is seeded twice (ids 218 and 342) with the same instruction and rule.
            when(mockMeasurementTypeDao.findByType("LMP")).thenReturn(List.of(
                typeRow("LMP", "date", "13"), typeRow("LMP", "date", "13")));
            when(mockValidationsDao.find(13)).thenReturn(seededDateRule());
            when(mockMeasurementManager.addMeasurement(any(LoggedInInfo.class), any(Measurement.class)))
                .thenAnswer(invocation -> invocation.getArgument(1));

            RestTestResponse response = postNew("{\"type\":\"LMP\",\"dataField\":\"2026-10-01\"}");

            assertThat(response.getStatus()).isEqualTo(200);
            verify(mockMeasurementManager).addMeasurement(any(LoggedInInfo.class), any(Measurement.class));
        }

        @Test
        @DisplayName("should store the configured spelling of the type and instruction, not the caller's")
        void shouldStoreConfiguredSpelling_whenCallerUsesDifferentCase() {
            allowWriteToExistingPatient();
            // The lookup collation is case-insensitive, so "bp" finds the BP row.
            when(mockMeasurementTypeDao.findByTypeAndMeasuringInstruction("bp", "SITTING POSITION"))
                .thenReturn(List.of(typeRow("BP", "sitting position", "6")));
            Validations bloodPressure = new Validations();
            bloodPressure.setRegularExp("[0-9]{2,3}/{1}[0-9]{2,3}");
            when(mockValidationsDao.find(6)).thenReturn(bloodPressure);
            when(mockMeasurementManager.addMeasurement(any(LoggedInInfo.class), any(Measurement.class)))
                .thenAnswer(invocation -> invocation.getArgument(1));

            RestTestResponse response = postNew(
                "{\"type\":\"bp\",\"dataField\":\"122/80\",\"measuringInstruction\":\"SITTING POSITION\"}");

            assertThat(response.getStatus()).isEqualTo(200);
            verify(mockMeasurementManager).addMeasurement(any(LoggedInInfo.class), argThat(measurement ->
                "BP".equals(measurement.getType())
                    && "sitting position".equals(measurement.getMeasuringInstruction())));
        }

        @Test
        void shouldReturnConflict_whenDatedRetryMatchesOnlyAnArchivedReading() {
            allowWriteToExistingPatient();
            allowConfiguredBloodPressure();
            when(mockMeasurementManager.addMeasurementUnlessStored(any(), any()))
                    .thenThrow(new MeasurementManager.ArchivedReadingConflict());
            try (RestTestResponse response = postNew("{\"type\":\"BP\",\"dataField\":\"122/80\","
                    + "\"measuringInstruction\":\"sitting position\",\"dateObserved\":1770000000000}")) {
                assertThat(response.getStatus()).isEqualTo(409);
                assertThat(responseJson(response).at("/code").textValue()).isEqualTo("MEASUREMENT_ARCHIVED");
                verify(mockMeasurementManager, never()).addMeasurement(any(), any());
            }
        }

        @Test
        @DisplayName("should return the stored reading without saving again when a dated request is repeated")
        void shouldReturnStoredReading_whenRequestIsRetried() {
            allowWriteToExistingPatient();
            allowConfiguredBloodPressure();
            Measurement stored = new Measurement();
            stored.setType("BP");
            stored.setDemographicId(123);
            stored.setDataField("122/80");
            stored.setMeasuringInstruction("sitting position");
            stored.setComments("");
            stored.setDateObserved(new java.util.Date(1770000000000L));
            when(mockMeasurementManager.addMeasurementUnlessStored(any(LoggedInInfo.class), any(Measurement.class)))
                .thenReturn(stored);

            RestTestResponse response = postNew("{\"type\":\"BP\",\"dataField\":\"122/80\","
                + "\"measuringInstruction\":\"sitting position\",\"dateObserved\":1770000000456}");

            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(responseJson(response).at("/dataField").textValue()).isEqualTo("122/80");
            // A dated request goes to the manager's locked check-and-insert, with the identity it
            // matches on; the date is cut to the second, as the DATETIME column keeps it.
            verify(mockMeasurementManager).addMeasurementUnlessStored(any(LoggedInInfo.class), argThat(candidate ->
                Integer.valueOf(123).equals(candidate.getDemographicId())
                    && "BP".equals(candidate.getType())
                    && "122/80".equals(candidate.getDataField())
                    && "sitting position".equals(candidate.getMeasuringInstruction())
                    && "".equals(candidate.getComments())
                    && candidate.getDateObserved().getTime() == 1770000000000L));
            verify(mockMeasurementManager, never()).addMeasurement(any(), any());
        }

        @Test
        @DisplayName("should fail without saving when the type names a non-numeric validation id")
        void shouldReturn500WithoutSaving_whenValidationIdIsNotNumeric() {
            allowWriteToExistingPatient();
            configureType("BP", "sitting position", "six");

            RestTestResponse response = postNew("{\"type\":\"BP\",\"dataField\":\"122/80\"}");

            assertThat(response.getStatus()).isEqualTo(500);
            verifyNoInteractions(mockValidationsDao, mockMeasurementManager);
        }

        @Test
        @DisplayName("should fail without saving when the type's validation rule does not exist")
        void shouldReturn500WithoutSaving_whenValidationRuleIsMissing() {
            allowWriteToExistingPatient();
            configureType("BP", "sitting position", "99");

            RestTestResponse response = postNew("{\"type\":\"BP\",\"dataField\":\"122/80\"}");

            assertThat(response.getStatus()).isEqualTo(500);
            verify(mockValidationsDao).find(99);
            verifyNoInteractions(mockMeasurementManager);
        }

        @Test
        @DisplayName("should fail without saving when the validation rule's pattern is not a valid regex")
        void shouldReturn500WithoutSaving_whenValidationPatternIsInvalid() {
            allowWriteToExistingPatient();
            configureType("BP", "sitting position", "6");
            Validations rule = new Validations();
            rule.setRegularExp("[0-9");
            when(mockValidationsDao.find(6)).thenReturn(rule);

            RestTestResponse response = postNew("{\"type\":\"BP\",\"dataField\":\"122/80\"}");

            assertThat(response.getStatus()).isEqualTo(500);
            verifyNoInteractions(mockMeasurementManager);
        }

        @ParameterizedTest(name = "\"{0}\"")
        @NullAndEmptySource
        @ValueSource(strings = {"   "})
        @DisplayName("should refuse a write when the session carries no provider identity")
        void shouldReturn403_whenProviderIdentityIsMissing(String providerNo) {
            allowWriteToExistingPatient();
            when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn(providerNo);

            RestTestResponse response = postNew("{\"type\":\"BP\",\"dataField\":\"122/80\"}");

            assertThat(response.getStatus()).isEqualTo(403);
            verifyNoInteractions(mockMeasurementTypeDao, mockMeasurementManager);
        }

        @Test
        @DisplayName("should answer 409 without saving when structured care cannot be projected")
        void shouldReturn409WithoutSaving_whenStructuredCareCannotBeProjected() {
            allowWriteToExistingPatient();
            doThrow(io.github.carlos_emr.carlos.webserv.rest.util.RestHttpException.text(409, "Structured projection requires review"))
                .when(projections).requireRestSupported(123, java.util.Set.of("CareElements"));

            RestTestResponse response = postNew("{\"type\":\"BP\",\"dataField\":\"122/80\"}");

            assertThat(response.getStatus()).isEqualTo(409);
            verifyNoInteractions(mockMeasurementTypeDao, mockMeasurementManager);
        }

        private static MeasurementType typeRow(Integer id, String code, String instruction, String validation) {
            MeasurementType type = typeRow(code, instruction, validation);
            if (id != null) {
                org.springframework.test.util.ReflectionTestUtils.setField(type, "id", id);
            }
            return type;
        }

        @ParameterizedTest
        @ValueSource(strings = {
            "null",
            "{}",
            "{\"types\":null}",
            "{\"types\":\"BP\"}",
            "{\"types\":123}",
            "{\"types\":{}}",
            "{\"types\":[true]}",
            "{\"types\":[null]}",
            "{\"types\":[123]}",
            "{\"types\":[{}]}"
        })
        @DisplayName("should return 400 instead of 500 or coercing types when getMeasurements JSON shape is invalid")
        void shouldReturn400_whenGetMeasurementsPayloadShapeInvalid(String body) {
            RestTestResponse response = request().path("/measurements/123")
                .post(RestTestEntity.json(body));

            assertThat(response.getStatus()).isEqualTo(400);
            verifyNoInteractions(mockSecurityInfoManager, mockMeasurementManager);
        }

        private void configureUnboundedNumericRule() {
            configureType("NUM", "plain decimal", "15");
            Validations rule = new Validations();
            rule.setMaxValue(0.0);
            rule.setMinValue(0.0);
            rule.setMaxLength(0);
            rule.setMinLength(0);
            rule.setNumeric(true);
            rule.setDate(false);
            when(mockValidationsDao.find(15)).thenReturn(rule);
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"1250", "-5.5", "-.25"})
        @DisplayName("should accept signed and fractional plain decimals on an unbounded numeric rule")
        void shouldRecordMeasurement_whenValueSatisfiesUnboundedNumericRule(String value) {
            allowWriteToExistingPatient();
            configureUnboundedNumericRule();
            when(mockMeasurementManager.addMeasurement(any(LoggedInInfo.class), any(Measurement.class)))
                .thenAnswer(invocation -> invocation.getArgument(1));

            RestTestResponse response = postNew("{\"type\":\"NUM\",\"dataField\":\"" + value + "\"}");

            assertThat(response.getStatus()).isEqualTo(200);
        }

        @Test
        @DisplayName("should reject text on the seeded numeric rule that has no range")
        void shouldReturn400_whenValueIsNotNumericForUnboundedNumericRule() {
            allowWriteToExistingPatient();
            configureUnboundedNumericRule();

            RestTestResponse response = postNew("{\"type\":\"NUM\",\"dataField\":\"abc\"}");

            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(responseJson(response).at("/code").textValue()).isEqualTo("VALUE_REJECTED");
            verifyNoInteractions(mockMeasurementManager);
        }

        @Test
        @DisplayName("should choose the lowest-id configured spelling and return the existing reading when DAO order reverses on retry")
        void shouldReturnExistingReading_whenEquivalentTypeRowsReverseOrderOnDatedRetry() {
            allowWriteToExistingPatient();
            MeasurementType lowerIdRow = typeRow(218, "LMP", "DATE", " 13 ");
            MeasurementType higherIdRow = typeRow(342, "LMP", "date", "13");
            when(mockMeasurementTypeDao.findByTypeAndMeasuringInstruction("LMP", "date")).thenReturn(
                List.of(higherIdRow, lowerIdRow),
                List.of(lowerIdRow, higherIdRow));
            when(mockValidationsDao.find(13)).thenReturn(seededDateRule());

            java.util.concurrent.atomic.AtomicReference<Measurement> stored =
                new java.util.concurrent.atomic.AtomicReference<>();
            java.util.concurrent.atomic.AtomicInteger persistedCount =
                new java.util.concurrent.atomic.AtomicInteger();
            when(mockMeasurementManager.addMeasurementUnlessStored(any(LoggedInInfo.class), any(Measurement.class)))
                .thenAnswer(invocation -> {
                    Measurement candidate = invocation.getArgument(1);
                    Measurement existing = stored.get();
                    if (existing != null
                            && java.util.Objects.equals(existing.getDemographicId(), candidate.getDemographicId())
                            && java.util.Objects.equals(existing.getProviderNo(), candidate.getProviderNo())
                            && java.util.Objects.equals(existing.getType(), candidate.getType())
                            && java.util.Objects.equals(existing.getDataField(), candidate.getDataField())
                            && java.util.Objects.equals(existing.getMeasuringInstruction(), candidate.getMeasuringInstruction())
                            && java.util.Objects.equals(existing.getComments(), candidate.getComments())
                            && java.util.Objects.equals(existing.getDateObserved(), candidate.getDateObserved())) {
                        return existing;
                    }
                    org.springframework.test.util.ReflectionTestUtils.setField(
                        candidate, "id", 77 + persistedCount.getAndIncrement());
                    stored.set(candidate);
                    return candidate;
                });

            String datedBody = "{\"type\":\"LMP\",\"dataField\":\"2026-10-01\","
                + "\"measuringInstruction\":\"date\",\"dateObserved\":1770000000000}";
            RestTestResponse first = postNew(datedBody);
            RestTestResponse retry = postNew(datedBody);

            assertThat(first.getStatus()).isEqualTo(200);
            assertThat(retry.getStatus()).isEqualTo(200);
            var firstJson = responseJson(first);
            var retryJson = responseJson(retry);
            assertThat(firstJson.at("/id").intValue()).isEqualTo(77);
            assertThat(firstJson.at("/measuringInstruction").textValue()).isEqualTo("DATE");
            assertThat(retryJson.at("/id").intValue()).isEqualTo(77);
            assertThat(retryJson.at("/measuringInstruction").textValue()).isEqualTo("DATE");
            assertThat(persistedCount.get()).isEqualTo(1);
        }

        @Test
        @DisplayName("should floor pre-1970 sub-second dateObserved toward minus infinity")
        void shouldFloorNegativeSubSecondDateObserved_whenBeforeUnixEpoch() {
            allowWriteToExistingPatient();
            allowConfiguredBloodPressure();
            when(mockMeasurementManager.addMeasurementUnlessStored(any(LoggedInInfo.class), any(Measurement.class)))
                .thenAnswer(invocation -> invocation.getArgument(1));

            RestTestResponse response = postNew("{\"type\":\"BP\",\"dataField\":\"122/80\","
                + "\"measuringInstruction\":\"sitting position\",\"dateObserved\":-1500}");

            assertThat(response.getStatus()).isEqualTo(200);
            verify(mockMeasurementManager).addMeasurementUnlessStored(any(LoggedInInfo.class),
                argThat(candidate -> candidate.getDateObserved().getTime() == -2000L));
        }

        @Test
        @DisplayName("should accept exact maximum field widths and valid supplementary Unicode characters")
        void shouldAcceptMaxColumnWidthsAndSupplementaryUnicode_whenUnconstrainedTypeUsed() {
            String maxType = "T".repeat(50);
            String maxValue = "v".repeat(MeasurementService.API_DATA_FIELD_MAX_LENGTH - 1) + "\uD83E\uDE7A";
            String maxInstruction = "i".repeat(255);
            String maxComments = "line1\n" + "c".repeat(249);

            allowWriteToExistingPatient();
            when(mockMeasurementTypeDao.findByTypeAndMeasuringInstruction(maxType, maxInstruction))
                .thenReturn(List.of(typeRow(maxType, maxInstruction, "   ")));
            when(mockMeasurementManager.addMeasurement(any(LoggedInInfo.class), any(Measurement.class)))
                .thenAnswer(invocation -> invocation.getArgument(1));

            RestTestResponse response = postNew("{\"type\":\"" + maxType
                + "\",\"dataField\":\"" + maxValue
                + "\",\"measuringInstruction\":\"" + maxInstruction
                + "\",\"comments\":\"" + maxComments.replace("\n", "\\n") + "\"}");

            assertThat(response.getStatus()).isEqualTo(200);
            verify(mockMeasurementManager).addMeasurement(any(LoggedInInfo.class), argThat(saved ->
                maxType.equals(saved.getType())
                    && maxValue.equals(saved.getDataField())
                    && maxInstruction.equals(saved.getMeasuringInstruction())
                    && maxComments.equals(saved.getComments())));
        }

        @Test
        @DisplayName("should treat empty-string measuringInstruction as explicit and reject when type expects non-empty instruction")
        void shouldRejectUnknownExplicitInstruction_whenEmptyOrUnmatchedInstructionSent() {
            allowWriteToExistingPatient();
            when(mockMeasurementTypeDao.findByTypeAndMeasuringInstruction("WT", "")).thenReturn(null);

            RestTestResponse response = postNew("{\"type\":\"WT\",\"dataField\":\"82\",\"measuringInstruction\":\"\",\"comments\":\"\"}");

            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(responseJson(response).at("/code").textValue()).isEqualTo("UNKNOWN_TYPE");
            verify(mockMeasurementTypeDao).findByTypeAndMeasuringInstruction("WT", "");
            verify(mockMeasurementTypeDao, never()).findByType(anyString());
            verifyNoInteractions(mockMeasurementManager);
        }

        @Test
        @DisplayName("should enforce plain decimal validation when only minValue is nonzero and allow BP type with empty regex")
        void shouldEnforcePlainDecimalAndAllowEmptyRegexBp_whenMinOnlyOrEmptyRegexConfigured() {
            allowWriteToExistingPatient();
            configureType("MINONLY", null, "31");
            Validations minOnly = new Validations();
            minOnly.setMinValue(-10.0);
            minOnly.setMaxValue(0.0);
            minOnly.setNumeric(null);
            when(mockValidationsDao.find(31)).thenReturn(minOnly);

            RestTestResponse badDecimal = postNew("{\"type\":\"MINONLY\",\"dataField\":\"1e0\"}");
            assertThat(badDecimal.getStatus()).isEqualTo(400);
            assertThat(responseJson(badDecimal).at("/code").textValue()).isEqualTo("VALUE_REJECTED");

            MeasurementType nullFieldsBp = new MeasurementType();
            org.springframework.test.util.ReflectionTestUtils.setField(nullFieldsBp, "type", "BP");
            org.springframework.test.util.ReflectionTestUtils.setField(nullFieldsBp, "measuringInstruction", null);
            org.springframework.test.util.ReflectionTestUtils.setField(nullFieldsBp, "validation", "32");
            when(mockMeasurementTypeDao.findByType("BP")).thenReturn(List.of(nullFieldsBp));
            Validations emptyRegexRule = new Validations();
            emptyRegexRule.setName("  blood pressure  ");
            emptyRegexRule.setRegularExp("");
            when(mockValidationsDao.find(32)).thenReturn(emptyRegexRule);
            when(mockMeasurementManager.addMeasurement(any(LoggedInInfo.class), any(Measurement.class)))
                .thenAnswer(invocation -> invocation.getArgument(1));

            RestTestResponse incomplete = postNew("{\"type\":\"BP\",\"dataField\":\"120/\"}");
            assertThat(incomplete.getStatus()).isEqualTo(400);
            assertThat(responseJson(incomplete).at("/code").textValue()).isEqualTo("VALUE_REJECTED");

            RestTestResponse allowed = postNew("{\"type\":\"BP\",\"dataField\":\"120/80\",\"comments\":\"\"}");
            assertThat(allowed.getStatus()).isEqualTo(200);
            assertThat(responseJson(allowed).at("/measuringInstruction").textValue()).isEmpty();
        }

        @Test
        void shouldAcceptFreeText_whenConfiguredPatternContainsOnlySpaces() {
            allowWriteToExistingPatient();
            configureType("TXT", null, "33");
            Validations textRule = new Validations();
            textRule.setRegularExp("   ");
            when(mockValidationsDao.find(33)).thenReturn(textRule);
            when(mockMeasurementManager.addMeasurement(any(LoggedInInfo.class), any(Measurement.class)))
                    .thenAnswer(invocation -> invocation.getArgument(1));

            RestTestResponse response = postNew("{\"type\":\"TXT\",\"dataField\":\"report\"}");
            assertThat(response.getStatus()).isEqualTo(200);
        }

        @Test
        @DisplayName("should evaluate one-sided minValue or maxValue rules without coercing null bounds to zero")
        void shouldEnforceOneSidedBounds_whenMinOrMaxValidationBoundIsNull() {
            allowWriteToExistingPatient();
            when(mockMeasurementManager.addMeasurement(any(LoggedInInfo.class), any(Measurement.class)))
                .thenAnswer(invocation -> invocation.getArgument(1));

            // 1) minValue = 10.0, maxValue = null: accepts 25, rejects 5.
            configureType("MINBOUND", "", "41");
            Validations minRule = new Validations();
            minRule.setMinValue(10.0);
            minRule.setMaxValue(null);
            minRule.setNumeric(true);
            when(mockValidationsDao.find(41)).thenReturn(minRule);

            assertThat(postNew("{\"type\":\"MINBOUND\",\"dataField\":\"25\"}").getStatus()).isEqualTo(200);
            RestTestResponse belowMin = postNew("{\"type\":\"MINBOUND\",\"dataField\":\"5\"}");
            assertThat(belowMin.getStatus()).isEqualTo(400);
            assertThat(responseJson(belowMin).at("/code").textValue()).isEqualTo("VALUE_REJECTED");
            assertThat(postNew("{\"type\":\"MINBOUND\",\"dataField\":\"9.9999999999999999\"}").getStatus())
                .isEqualTo(400);

            // 2) minValue = null, maxValue = 50.0: accepts -2, rejects 51.
            configureType("MAXBOUND", "", "42");
            Validations maxRule = new Validations();
            maxRule.setMinValue(null);
            maxRule.setMaxValue(50.0);
            maxRule.setNumeric(true);
            when(mockValidationsDao.find(42)).thenReturn(maxRule);

            assertThat(postNew("{\"type\":\"MAXBOUND\",\"dataField\":\"-2\"}").getStatus()).isEqualTo(200);
            RestTestResponse aboveMax = postNew("{\"type\":\"MAXBOUND\",\"dataField\":\"51\"}");
            assertThat(aboveMax.getStatus()).isEqualTo(400);
            assertThat(responseJson(aboveMax).at("/code").textValue()).isEqualTo("VALUE_REJECTED");

            // 3) minValue = 0.0, maxValue = null: accepts 0, rejects -0.5.
            configureType("NONNEG", "", "43");
            Validations nonNegRule = new Validations();
            nonNegRule.setMinValue(0.0);
            nonNegRule.setMaxValue(null);
            nonNegRule.setNumeric(true);
            when(mockValidationsDao.find(43)).thenReturn(nonNegRule);

            assertThat(postNew("{\"type\":\"NONNEG\",\"dataField\":\"0\"}").getStatus()).isEqualTo(200);
            RestTestResponse negative = postNew("{\"type\":\"NONNEG\",\"dataField\":\"-0.5\"}");
            assertThat(negative.getStatus()).isEqualTo(400);
            assertThat(responseJson(negative).at("/code").textValue()).isEqualTo("VALUE_REJECTED");
        }

        @Test
        @DisplayName("should filter out accent-folded and pad-space DAO cross-matches in Java during resolveType")
        void shouldFilterCollationCrossMatchesInJava_whenDaoReturnsAccentOrPaddedTypes() {
            allowWriteToExistingPatient();
            when(mockMeasurementManager.addMeasurement(any(LoggedInInfo.class), any(Measurement.class)))
                .thenAnswer(invocation -> invocation.getArgument(1));

            MeasurementType accentedOnly = new MeasurementType();
            accentedOnly.setType("NÁ");
            accentedOnly.setMeasuringInstruction("mmol/L");
            accentedOnly.setValidation("");
            MeasurementType paddedOnly = new MeasurementType();
            org.springframework.test.util.ReflectionTestUtils.setField(paddedOnly, "type", "NA  ");
            paddedOnly.setMeasuringInstruction("mmol/L");
            paddedOnly.setValidation("");
            when(mockMeasurementTypeDao.findByType("NA")).thenReturn(List.of(accentedOnly, paddedOnly));

            RestTestResponse noExactMatch = postNew("{\"type\":\"NA\",\"dataField\":\"140\"}");
            assertThat(noExactMatch.getStatus()).isEqualTo(400);
            assertThat(responseJson(noExactMatch).at("/code").textValue()).isEqualTo("UNKNOWN_TYPE");

            MeasurementType exactNa = new MeasurementType();
            exactNa.setType("NA");
            exactNa.setMeasuringInstruction("mmol/L");
            exactNa.setValidation("");
            when(mockMeasurementTypeDao.findByType("NA")).thenReturn(List.of(accentedOnly, exactNa, paddedOnly));

            RestTestResponse exactMatched = postNew("{\"type\":\"NA\",\"dataField\":\"140\"}");
            assertThat(exactMatched.getStatus()).isEqualTo(200);
            assertThat(responseJson(exactMatched).at("/type").textValue()).isEqualTo("NA");
        }

        @Test
        @DisplayName("should check patient and body even when the Java caller supplies the parsed request")
        void shouldRejectMissingArguments_whenTheParsedEndpointIsCalledDirectly() {
            for (Integer id : new Integer[] {null, 0, -1, 123}) {
                assertThatThrownBy(() -> measurementService.addMeasurement((com.fasterxml.jackson.databind.JsonNode) null, id))
                    .isInstanceOfSatisfying(io.github.carlos_emr.carlos.webserv.rest.util.RestBadRequestException.class, ex ->
                        assertThat(ex.getResponse().getBody())
                            .asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.MAP)
                            .containsEntry("code", Integer.valueOf(123).equals(id) ? "INVALID_REQUEST" : "INVALID_PATIENT"));
            }
            verifyNoInteractions(mockSecurityInfoManager, mockMeasurementManager, mockDemographicDao);
        }

        @Test
        @DisplayName("should refuse missing or interrupted request streams before looking up the patient")
        void shouldReturnBadRequest_whenRequestStreamIsMissingOrFails() {
            java.io.InputStream interrupted = new java.io.InputStream() {
                @Override
                public int read() throws java.io.IOException {
                    throw new java.io.IOException("interrupted stream");
                }
            };
            for (java.io.InputStream input : new java.io.InputStream[] {null, interrupted}) {
                assertThatThrownBy(() -> measurementService.addMeasurement(input, 123))
                    .isInstanceOfSatisfying(io.github.carlos_emr.carlos.webserv.rest.util.RestBadRequestException.class, ex ->
                        assertThat(ex.getResponse().getBody())
                            .asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.MAP)
                            .containsEntry("code", "INVALID_REQUEST"));
            }
            verifyNoInteractions(mockSecurityInfoManager, mockMeasurementManager, mockDemographicDao);
        }

        @Test
        @DisplayName("should reject malformed JSON, empty bodies, duplicate keys, and trailing tokens across add and correction endpoints")
        void shouldRejectMalformedDuplicateKeyAndTrailingTokenJson_withHttp400InvalidRequest() {
            for (String malformedBody : List.of(
                    "",
                    "{bad-json",
                    "{\"type\":\"BP\",\"dataField\":\"120/80\",\"dataField\":\"999/999\"}",
                    "{\"type\":\"BP\",\"dataField\":\"120/80\"} trailing",
                    "{\"type\":\"BP\",\"dataField\":\"120/80\"}" + " ".repeat(524_288))) {
                RestTestResponse refused = postNew(malformedBody);
                assertThat(refused.getStatus()).as("add len=%d", malformedBody.length()).isEqualTo(400);
                assertThat(responseJson(refused).at("/code").textValue())
                    .as("add len=%d", malformedBody.length())
                    .isEqualTo("INVALID_REQUEST");

                RestTestResponse putRefused = request().path("/measurements/123").put(RestTestEntity.json(malformedBody));
                assertThat(putRefused.getStatus()).as("put len=%d", malformedBody.length()).isEqualTo(400);
                assertThat(responseJson(putRefused).at("/code").textValue()).isEqualTo("INVALID_REQUEST");

                RestTestResponse postCorrectRefused = request().path("/measurements/123/61/correct").post(RestTestEntity.json(malformedBody));
                assertThat(postCorrectRefused.getStatus()).as("correct len=%d", malformedBody.length()).isEqualTo(400);
                assertThat(responseJson(postCorrectRefused).at("/code").textValue()).isEqualTo("INVALID_REQUEST");
            }
            verifyNoInteractions(mockSecurityInfoManager, mockMeasurementManager, mockDemographicDao);

            // Exactly 524,288 bytes (MAX_REQUEST_BYTES) must still be accepted by readBoundedPayload.
            allowWriteToExistingPatient();
            allowConfiguredBloodPressure();
            when(mockMeasurementManager.addMeasurement(any(LoggedInInfo.class), any(Measurement.class)))
                .thenAnswer(invocation -> invocation.getArgument(1));
            String prefix = "{\"type\":\"BP\",\"dataField\":\"122/80\",\"measuringInstruction\":\"sitting position\"}";
            String exactCapBody = prefix + " ".repeat(524_288 - prefix.length());
            assertThat(exactCapBody).hasSize(524_288);
            assertThat(postNew(exactCapBody).getStatus()).isEqualTo(200);
            RestTestResponse oneOver = postNew(exactCapBody + " ");
            assertThat(oneOver.getStatus()).isEqualTo(400);
            assertThat(responseJson(oneOver).at("/code").textValue()).isEqualTo("INVALID_REQUEST");
            verify(mockMeasurementManager).addMeasurement(any(), any());
        }

        @Test
        @DisplayName("should refuse missing or invalid provider identity before checking whether the patient exists")
        void shouldReturn403BeforePatientLookup_whenProviderIdentityInvalid() {
            when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_measurement"), eq("w"), eq("123")))
                .thenReturn(true);
            when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(123)))
                .thenReturn(true);
            when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("1234567");

            RestTestResponse response = postNew("{\"type\":\"BP\",\"dataField\":\"122/80\"}");

            assertThat(response.getStatus()).isEqualTo(403);
            verifyNoInteractions(mockDemographicDao, mockMeasurementTypeDao, mockMeasurementManager);
        }

        @Test
        @DisplayName("should canonicalize dateObserved and createDate in MeasurementManager database TimeZone")
        void shouldCanonicalizeObservedAndCreatedDates_inConfiguredDatabaseTimeZone() {
            allowWriteToExistingPatient();
            configureType("HT", "", null);
            java.util.TimeZone vancouver = java.util.TimeZone.getTimeZone("America/Vancouver");
            when(mockMeasurementManager.getDatabaseTimeZone()).thenReturn(vancouver);
            when(mockMeasurementManager.addMeasurementUnlessStored(any(LoggedInInfo.class), any(Measurement.class)))
                .thenAnswer(invocation -> invocation.getArgument(1));

            // 1000-01-01 00:00:00 UTC is 0999-12-31 in America/Vancouver and must be rejected as INVALID_DATE_OBSERVED!
            long utcYear1000Start = io.github.carlos_emr.carlos.managers.MeasurementManagerImpl
                .minDatabaseDateTimeMillis(java.util.TimeZone.getTimeZone("UTC"));
            long vancouverYear1000Start = io.github.carlos_emr.carlos.managers.MeasurementManagerImpl
                .minDatabaseDateTimeMillis(vancouver);

            java.util.TimeZone savedDefault = java.util.TimeZone.getDefault();
            try {
                java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("UTC"));

                RestTestResponse rejectedInDbZone = postNew(
                    "{\"type\":\"HT\",\"dataField\":\"170\",\"dateObserved\":" + utcYear1000Start + "}");
                assertThat(rejectedInDbZone.getStatus()).isEqualTo(400);
                assertThat(responseJson(rejectedInDbZone).at("/code").textValue()).isEqualTo("INVALID_DATE_OBSERVED");

                RestTestResponse acceptedInDbZone = postNew(
                    "{\"type\":\"HT\",\"dataField\":\"170\",\"dateObserved\":" + vancouverYear1000Start + "}");
                assertThat(acceptedInDbZone.getStatus()).isEqualTo(200);
                assertThat(responseJson(acceptedInDbZone).at("/dateObserved").longValue())
                    .isEqualTo(vancouverYear1000Start);
            } finally {
                java.util.TimeZone.setDefault(savedDefault);
            }
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"0x1p1", "3d", "1e0", "NaN", "Infinity"})
        @DisplayName("should reject non-plain decimals when a range rule has no isNumeric flag")
        void shouldReturn400_whenRangedRuleReceivesNonPlainDecimal(String value) {
            allowWriteToExistingPatient();
            configureType("SC", "scale 1-5", "8");
            Validations rule = new Validations();
            rule.setMinValue(1.0);
            rule.setMaxValue(5.0);
            rule.setNumeric(null);
            when(mockValidationsDao.find(8)).thenReturn(rule);

            RestTestResponse response = postNew("{\"type\":\"SC\",\"dataField\":\"" + value + "\"}");

            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(responseJson(response).at("/code").textValue()).isEqualTo("VALUE_REJECTED");
            verifyNoInteractions(mockMeasurementManager);
        }

        @Test
        @DisplayName("should report unexpected dated write failures as server errors without retrying the insert")
        void shouldReturn500_whenDatedWriteFailsForAnotherReason() {
            allowWriteToExistingPatient();
            allowConfiguredBloodPressure();
            IllegalArgumentException failure = new IllegalArgumentException("unexpected persistence failure");
            when(mockMeasurementManager.addMeasurementUnlessStored(any(LoggedInInfo.class), any(Measurement.class)))
                .thenThrow(failure);
            RestTestResponse response = postNew("{\"type\":\"BP\",\"dataField\":\"122/80\","
                + "\"measuringInstruction\":\"sitting position\",\"dateObserved\":1770000000000}");
            assertThat(response.getStatus()).isEqualTo(500);
            assertThat(responseJson(response).at("/code").textValue()).isEqualTo("INTERNAL_ERROR");
            verify(mockMeasurementManager).addMeasurementUnlessStored(any(), any());
            verify(mockMeasurementManager, never()).addMeasurement(any(), any());
        }

        @Test
        @DisplayName("should answer 404 when the patient disappears before the locked retry insert")
        void shouldReturn404_whenPatientDisappearsBeforeLockedInsert() {
            allowWriteToExistingPatient();
            allowConfiguredBloodPressure();
            when(mockMeasurementManager.addMeasurementUnlessStored(any(LoggedInInfo.class), any(Measurement.class)))
                .thenThrow(new IllegalArgumentException("The measurement's patient does not exist"));

            RestTestResponse response = postNew("{\"type\":\"BP\",\"dataField\":\"122/80\","
                + "\"measuringInstruction\":\"sitting position\",\"dateObserved\":1770000000000}");

            assertThat(response.getStatus()).isEqualTo(404);
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"6/12", "20/40", "6/6"})
        @DisplayName("should accept non-BP slash-formatted readings such as visual acuity when the pattern matches")
        void shouldRecordMeasurement_whenNonBloodPressureTypeMatchesSlashRegex(String value) {
            allowWriteToExistingPatient();
            configureType("VA", "Snellen", "21");
            Validations visualAcuity = new Validations();
            visualAcuity.setName("Visual Acuity");
            visualAcuity.setRegularExp("[0-9]+/[0-9]+");
            when(mockValidationsDao.find(21)).thenReturn(visualAcuity);
            when(mockMeasurementManager.addMeasurement(any(LoggedInInfo.class), any(Measurement.class)))
                .thenAnswer(invocation -> invocation.getArgument(1));

            RestTestResponse response = postNew("{\"type\":\"VA\",\"dataField\":\"" + value + "\"}");

            assertThat(response.getStatus()).isEqualTo(200);
            verify(mockMeasurementManager).addMeasurement(any(LoggedInInfo.class),
                argThat(measurement -> "VA".equals(measurement.getType()) && value.equals(measurement.getDataField())));
        }

        @Test
        @DisplayName("should still apply blood pressure checks to custom types using the Blood Pressure rule")
        void shouldReturn400_whenCustomTypeWithBloodPressureRuleIsInverted() {
            allowWriteToExistingPatient();
            configureType("ABPM", "24h average", "6");
            Validations bloodPressure = new Validations();
            bloodPressure.setName("Blood Pressure");
            bloodPressure.setRegularExp("[0-9]{2,3}/{1}[0-9]{2,3}");
            when(mockValidationsDao.find(6)).thenReturn(bloodPressure);

            RestTestResponse response = postNew("{\"type\":\"ABPM\",\"dataField\":\"80/122\"}");

            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(responseJson(response).at("/code").textValue()).isEqualTo("VALUE_REJECTED");
            verifyNoInteractions(mockMeasurementManager);
        }

        @Test
        @DisplayName("should never log blood pressure PHI values and should reject negative, signed, CRLF, Unicode-digit, or overflowing BP values")
        void shouldNeverLogBloodPressurePhiAndRejectMalformedBp_whenPermissiveRuleConfigured() {
            allowWriteToExistingPatient();
            configureType("BP", "sitting position", "6");
            Validations permissiveBp = new Validations();
            permissiveBp.setName("Blood Pressure");
            permissiveBp.setRegularExp("(?s).+");
            when(mockValidationsDao.find(6)).thenReturn(permissiveBp);
            when(mockMeasurementManager.addMeasurement(any(LoggedInInfo.class), any(Measurement.class)))
                .thenAnswer(invocation -> invocation.getArgument(1));

            try (io.github.carlos_emr.carlos.test.logging.LogCapture ectCapture =
                    io.github.carlos_emr.carlos.test.logging.LogCapture.forLogger(
                        io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctValidation.class);
                 io.github.carlos_emr.carlos.test.logging.LogCapture serviceCapture =
                    io.github.carlos_emr.carlos.test.logging.LogCapture.forLogger(
                        MeasurementService.class)) {
                RestTestResponse ok = postNew("{\"type\":\"BP\",\"dataField\":\"148/94\",\"measuringInstruction\":\"sitting position\"}");
                assertThat(ok.getStatus()).isEqualTo(200);
                assertThat(ectCapture.messages()).noneMatch(msg -> msg.contains("148") || msg.contains("94"));
                assertThat(serviceCapture.messages()).noneMatch(msg -> msg.contains("148") || msg.contains("94"));

                for (String rejectedBp : List.of(
                        "120/",
                        "/80",
                        "-50/-100",
                        "120/-80",
                        "+120/+80",
                        "120\\r\\nFORGED/80",
                        "\\u0661\\u0662\\u0660/\\u0668\\u0660",
                        "99999999999/80",
                        "120/80/60")) {
                    RestTestResponse bad = postNew("{\"type\":\"BP\",\"dataField\":\"" + rejectedBp
                        + "\",\"measuringInstruction\":\"sitting position\"}");
                    assertThat(bad.getStatus()).as("bp=%s", rejectedBp).isEqualTo(400);
                    assertThat(responseJson(bad).at("/code").textValue()).isEqualTo("VALUE_REJECTED");
                }
                assertThat(ectCapture.messages()).isEmpty();
                assertThat(serviceCapture.messages()).isEmpty();
            }
        }

        @Test
        @DisplayName("should enforce 5-minute future bound on canonical dateObserved and preserve undated instant during DST overlap")
        void shouldEnforceFiveMinuteFutureBoundAndPreserveUndatedInstant_duringDstOverlapAndNormalHours() {
            allowWriteToExistingPatient();
            allowConfiguredBloodPressure();
            java.util.TimeZone toronto = java.util.TimeZone.getTimeZone("America/Toronto");
            when(mockMeasurementManager.getDatabaseTimeZone()).thenReturn(toronto);
            when(mockMeasurementManager.addMeasurement(any(LoggedInInfo.class), any(Measurement.class)))
                .thenAnswer(invocation -> invocation.getArgument(1));
            when(mockMeasurementManager.addMeasurementUnlessStored(any(LoggedInInfo.class), any(Measurement.class)))
                .thenAnswer(invocation -> invocation.getArgument(1));

            // First occurrence of repeated hour in America/Toronto: 2026-11-01T01:30:00.456-04:00 (EDT).
            long firstOccurrenceWholeSec = java.time.ZonedDateTime.of(
                    2026, 11, 1, 1, 30, 0, 0, java.time.ZoneId.of("America/Toronto"))
                .withEarlierOffsetAtOverlap().toInstant().toEpochMilli();
            long secondOccurrenceWholeSec = java.time.ZonedDateTime.of(
                    2026, 11, 1, 1, 30, 0, 0, java.time.ZoneId.of("America/Toronto"))
                .withLaterOffsetAtOverlap().toInstant().toEpochMilli();
            assertThat(secondOccurrenceWholeSec - firstOccurrenceWholeSec).isEqualTo(3_600_000L);

            measurementService.currentTimeMillis = () -> firstOccurrenceWholeSec + 456L;

            // Undated request during the first occurrence must keep the exact whole-second server instant (no +1h shift).
            RestTestResponse undatedOverlap = postNew(
                "{\"type\":\"BP\",\"dataField\":\"120/80\",\"measuringInstruction\":\"sitting position\"}");
            assertThat(undatedOverlap.getStatus()).isEqualTo(200);
            var undatedOverlapJson = responseJson(undatedOverlap);
            assertThat(undatedOverlapJson.at("/dateObserved").longValue()).isEqualTo(firstOccurrenceWholeSec);
            assertThat(undatedOverlapJson.at("/createDate").longValue()).isEqualTo(firstOccurrenceWholeSec);

            // The earlier instant is representable. The later occurrence is still an hour in the future.
            RestTestResponse datedOverlap = postNew("{\"type\":\"BP\",\"dataField\":\"120/80\","
                + "\"measuringInstruction\":\"sitting position\",\"dateObserved\":" + firstOccurrenceWholeSec + "}");
            assertThat(datedOverlap.getStatus()).isEqualTo(200);
            assertThat(responseJson(datedOverlap).at("/dateObserved").longValue()).isEqualTo(firstOccurrenceWholeSec);
            RestTestResponse foldedFuture = postNew("{\"type\":\"BP\",\"dataField\":\"120/80\","
                + "\"measuringInstruction\":\"sitting position\",\"dateObserved\":" + secondOccurrenceWholeSec + "}");
            assertThat(foldedFuture.getStatus()).isEqualTo(400);
            assertThat(responseJson(foldedFuture).at("/code").textValue()).isEqualTo("DATE_OBSERVED_IN_FUTURE");

            // Control: ordinary non-overlapping hour (2026-06-15T14:30:00.250-04:00) accepts both undated and dated.
            long controlWholeSec = java.time.ZonedDateTime.of(
                    2026, 6, 15, 14, 30, 0, 0, java.time.ZoneId.of("America/Toronto"))
                .toInstant().toEpochMilli();
            measurementService.currentTimeMillis = () -> controlWholeSec + 250L;

            RestTestResponse undatedControl = postNew(
                "{\"type\":\"BP\",\"dataField\":\"118/76\",\"measuringInstruction\":\"sitting position\"}");
            assertThat(undatedControl.getStatus()).isEqualTo(200);
            assertThat(responseJson(undatedControl).at("/dateObserved").longValue()).isEqualTo(controlWholeSec);

            RestTestResponse datedControl = postNew("{\"type\":\"BP\",\"dataField\":\"118/76\","
                + "\"measuringInstruction\":\"sitting position\",\"dateObserved\":" + (controlWholeSec + 240_000L) + "}");
            assertThat(datedControl.getStatus()).isEqualTo(200);
            assertThat(responseJson(datedControl).at("/dateObserved").longValue()).isEqualTo(controlWholeSec + 240_000L);
        }

        @Test
        @DisplayName("should reject unsupported id on create, control characters, non-digit BP diastolic, overflowing decimals, and invalid PUT patient id")
        void shouldRejectEdgeValidationCases_whenRequestContainsDisallowedInputs() {
            allowWriteToExistingPatient();
            allowConfiguredBloodPressure();

            // id is only allowed on PUT correction, not POST /new
            RestTestResponse idOnCreate = postNew("{\"id\":1,\"type\":\"BP\",\"dataField\":\"120/80\"}");
            assertThat(idOnCreate.getStatus()).isEqualTo(400);
            assertThat(responseJson(idOnCreate).at("/code").textValue()).isEqualTo("UNSUPPORTED_FIELD");

            // Invalid patient id on PUT hits parseStrictJsonBody demoId guard
            RestTestResponse badPutPatient = request().path("/measurements/0")
                .put(RestTestEntity.json("{\"id\":1,\"dataField\":\"120/80\"}"));
            assertThat(badPutPatient.getStatus()).isEqualTo(400);
            assertThat(responseJson(badPutPatient).at("/code").textValue()).isEqualTo("INVALID_PATIENT");

            // Disallowed control characters in dataField and comments
            RestTestResponse badDataCtrl = postNew("{\"type\":\"BP\",\"dataField\":\"120/80\\u0000\"}");
            assertThat(badDataCtrl.getStatus()).isEqualTo(400);
            assertThat(responseJson(badDataCtrl).at("/code").textValue()).isEqualTo("INVALID_VALUE");

            RestTestResponse badCommentCtrl = postNew("{\"type\":\"BP\",\"dataField\":\"120/80\",\"comments\":\"bad\\u0007note\"}");
            assertThat(badCommentCtrl.getStatus()).isEqualTo(400);
            assertThat(responseJson(badCommentCtrl).at("/code").textValue()).isEqualTo("INVALID_COMMENTS");

            // Non-digit BP diastolic (after valid numeric systolic)
            RestTestResponse badBpDiastolic = postNew("{\"type\":\"BP\",\"dataField\":\"120/8a\",\"measuringInstruction\":\"sitting position\"}");
            assertThat(badBpDiastolic.getStatus()).isEqualTo(400);
            assertThat(responseJson(badBpDiastolic).at("/code").textValue()).isEqualTo("VALUE_REJECTED");

            // Overflowing decimal string matching PLAIN_DECIMAL but failing Double.isFinite
            configureUnboundedNumericRule();
            String overflow = "9".repeat(400);
            RestTestResponse overflowResp = postNew("{\"type\":\"NUM\",\"dataField\":\"" + overflow + "\"}");
            assertThat(overflowResp.getStatus()).isEqualTo(400);
            assertThat(responseJson(overflowResp).at("/code").textValue()).isEqualTo("VALUE_REJECTED");

            // Null / null-type rows from MeasurementTypeDao are safely ignored
            MeasurementType nullTypeRow = new MeasurementType();
            org.springframework.test.util.ReflectionTestUtils.setField(nullTypeRow, "type", null);
            when(mockMeasurementTypeDao.findByType("ZZ")).thenReturn(java.util.Arrays.asList(null, nullTypeRow));
            RestTestResponse ignoredRows = postNew("{\"type\":\"ZZ\",\"dataField\":\"1\"}");
            assertThat(ignoredRows.getStatus()).isEqualTo(400);
            assertThat(responseJson(ignoredRows).at("/code").textValue()).isEqualTo("UNKNOWN_TYPE");

            // Duplicate MeasurementType rows with equal (null) id and null/empty measuringInstruction & validation exercise REPRESENTATIVE_TYPE_ORDER tiebreakers
            MeasurementType dupNullA = new MeasurementType();
            org.springframework.test.util.ReflectionTestUtils.setField(dupNullA, "id", null);
            org.springframework.test.util.ReflectionTestUtils.setField(dupNullA, "type", "NOTE");
            org.springframework.test.util.ReflectionTestUtils.setField(dupNullA, "measuringInstruction", null);
            org.springframework.test.util.ReflectionTestUtils.setField(dupNullA, "validation", null);
            MeasurementType dupNullB = new MeasurementType();
            org.springframework.test.util.ReflectionTestUtils.setField(dupNullB, "id", null);
            org.springframework.test.util.ReflectionTestUtils.setField(dupNullB, "type", "NOTE");
            org.springframework.test.util.ReflectionTestUtils.setField(dupNullB, "measuringInstruction", "");
            org.springframework.test.util.ReflectionTestUtils.setField(dupNullB, "validation", "");
            when(mockMeasurementTypeDao.findByType("NOTE")).thenReturn(List.of(dupNullA, dupNullB));
            when(mockMeasurementManager.addMeasurement(any(LoggedInInfo.class), any(Measurement.class)))
                .thenAnswer(invocation -> invocation.getArgument(1));
            RestTestResponse dupNullResp = postNew("{\"type\":\"NOTE\",\"dataField\":\"ok\"}");
            assertThat(dupNullResp.getStatus()).isEqualTo(200);

            // Provider identity containing control characters is refused before patient lookup
            when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("12\u000734");
            RestTestResponse badProvider = postNew("{\"type\":\"BP\",\"dataField\":\"120/80\"}");
            assertThat(badProvider.getStatus()).isEqualTo(403);
        }
    }
}
