/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.webserv;

import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.model.Consent;
import io.github.carlos_emr.carlos.commn.model.ConsentType;
import io.github.carlos_emr.carlos.commn.model.PartialDate;
import io.github.carlos_emr.carlos.commn.model.Prevention;
import io.github.carlos_emr.carlos.commn.model.PreventionExt;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsLegacyProjectionService;
import io.github.carlos_emr.carlos.managers.AllergyManager;
import io.github.carlos_emr.carlos.managers.AppointmentUpdateException;
import io.github.carlos_emr.carlos.managers.AppointmentUpdatePage;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.MeasurementManager;
import io.github.carlos_emr.carlos.managers.MeasurementManagerImpl;
import io.github.carlos_emr.carlos.managers.PatientConsentManager;
import io.github.carlos_emr.carlos.managers.PrescriptionManager;
import io.github.carlos_emr.carlos.managers.PreventionManager;
import io.github.carlos_emr.carlos.managers.ScheduleManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prevention.PreventionDateService;
import io.github.carlos_emr.carlos.prevention.dto.PreventionDatePrecisionException;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.utility.xml.BoundedXmlInputFactory;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletOutputStream;
import jakarta.xml.soap.MessageFactory;
import jakarta.xml.soap.SOAPException;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.DelegatingServletOutputStream;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import javax.xml.stream.XMLStreamConstants;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
class SoapEndpointUnitTest {
    private final LoggedInInfo caller = new LoggedInInfo();

    @ParameterizedTest
    @ValueSource(ints = {XMLStreamConstants.DTD, XMLStreamConstants.END_DOCUMENT})
    void shouldRejectAndClosePreflight_whenTheParserExposesADtdOrNoRoot(int event) throws Exception {
        var request = new MockHttpServletRequest("POST", "/ws/LoginService");
        request.setServletPath("/ws/LoginService");
        request.setContentType("text/xml");
        request.setContent("<r/>".getBytes(StandardCharsets.UTF_8));
        var response = new MockHttpServletResponse();

        // The JDK rejects these inputs itself. Check the independent servlet guard
        // if the reader instead returns the event to its caller.
        var reader = mock(BoundedXmlInputFactory.ReaderHandle.class);
        when(reader.hasNext()).thenReturn(true, false);
        when(reader.next()).thenReturn(event);
        try (var factories = mockStatic(BoundedXmlInputFactory.class)) {
            factories.when(() -> BoundedXmlInputFactory.createReader(any(InputStream.class), nullable(String.class)))
                    .thenReturn(reader);
            new SoapServlet().doPost(request, response);
        }

        verify(reader).close();
        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(response.getContentAsString()).contains("Client", "Problems creating SAAJ object model");
    }

    @ParameterizedTest
    @CsvSource({"http, 443", "https, 80"})
    void shouldKeepNonDefaultPorts_whenPublishingTheWsdl(String scheme, int port) throws Exception {
        var service = mock(LoginWs.class);
        var endpoint = new SoapEndpoint("LoginService", LoginWs.class, service, null);
        var request = new MockHttpServletRequest("GET", "/ws/LoginService");
        request.setServletPath("/ws/LoginService");
        request.setServerName("clinic.example");
        request.setScheme(scheme);
        request.setServerPort(port);
        request.setQueryString("wsdl");
        var response = new MockHttpServletResponse();

        endpoint.handleRequest(request, response);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).contains(scheme + "://clinic.example:" + port + "/ws/LoginService");
        verifyNoInteractions(service);
    }

    @Test
    void shouldPropagateMetadataWriteFailure_whenResponseIsAlreadyCommitted() throws Exception {
        var endpoint = new SoapEndpoint("LoginService", LoginWs.class, mock(LoginWs.class), null);
        var request = new MockHttpServletRequest("GET", "/ws/LoginService");
        request.setServletPath("/ws/LoginService");
        request.setQueryString("wsdl");
        var response = new MockHttpServletResponse();
        response.getWriter().write("<partial/>");
        response.flushBuffer();
        response.setOutputStreamAccessAllowed(false);

        assertThatThrownBy(() -> endpoint.handleRequest(request, response))
                .isInstanceOf(ServletException.class).hasCauseInstanceOf(IllegalStateException.class);
        assertThat(response.getContentAsString()).isEqualTo("<partial/>");
    }

    @Test
    void shouldOmitOptionalHeaders_whenSchedulePageIsPendingOrEmpty() {
        var response = new MockHttpServletResponse();
        var context = new SoapRequestContext(new MockHttpServletRequest(), response);
        SoapRequestContext.bind(context).run(() -> {
            assertThat(DocumentListProfile.current()).isEqualTo(DocumentListProfile.PUBLISHED_DEFAULT);
            var selection = ScheduleSyncHeaders.select(null, "getAppointmentsUpdatedAfterDate", new java.util.Date(0), 1);
            SoapServlet.responseHeaders(context);
            assertThat(response.getHeader(DocumentListProfile.HEADER)).isNull();
            assertThat(response.getHeader(ScheduleSyncHeaders.PROFILE)).isEqualTo("legacy-timestamp");
            assertThat(response.getHeader(ScheduleSyncHeaders.MORE)).isNull();
            assertThat(response.getHeader(ScheduleSyncHeaders.NEXT)).isNull();

            var empty = new AppointmentUpdatePage<Integer>(List.of(), false, null, null, null);
            ScheduleSyncHeaders.complete(selection, empty, java.util.Date::new, id -> id);
            SoapServlet.responseHeaders(context);
            assertThat(response.getHeader(ScheduleSyncHeaders.MORE)).isEqualTo("false");
            assertThat(response.getHeader(ScheduleSyncHeaders.NEXT)).isNull();
        });
    }

    @Test
    void shouldPropagateSerializationFailure_whenTheSoapFaultCannotBeCreated() {
        var response = new MockHttpServletResponse();
        var failure = new SOAPException("Cannot create SOAP message");
        try (var messages = mockStatic(MessageFactory.class)) {
            messages.when(MessageFactory::newInstance).thenThrow(failure);
            assertThatThrownBy(() -> SoapServlet.fault(response, 500, SoapServlet.faultCode("Client"), "Invalid XML", null))
                    .isInstanceOf(ServletException.class).hasCause(failure);
        }
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @Test
    void shouldFailStartup_whenAPublishedOperationIsMissingOrAmbiguous() {
        class Overloaded {
            /**
             * Matches the operation declared in the SystemInfo WSDL.
             *
             * @return String the fixed liveness response
             */
            public String isAlive() { return "alive"; }

            /**
             * Makes the operation name ambiguous during endpoint registration.
             *
             * @param value String the input to echo
             * @return String the unchanged input
             */
            public String isAlive(String value) { return value; }
        }
        assertThatThrownBy(() -> new SoapEndpoint("SystemInfoService", LoginWs.class, mock(LoginWs.class), null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Missing SOAP implementation");
        var overloaded = new Overloaded();
        assertThatThrownBy(() -> new SoapEndpoint("SystemInfoService", Overloaded.class, overloaded, null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Ambiguous SOAP operation");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"wsdl=other", "xsd=1", "something=wsdl"})
    void shouldReturnNotFound_whenTheQueryDoesNotRequestTheWsdl(String query) throws Exception {
        var login = mock(LoginWs.class);
        var endpoint = new SoapEndpoint("LoginService", LoginWs.class, login, null);
        var request = new MockHttpServletRequest("GET", "/ws/LoginService");
        request.setQueryString(query);
        var response = new MockHttpServletResponse();
        endpoint.handleRequest(request, response);
        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(response.getContentAsByteArray()).isEmpty();
        verifyNoInteractions(login);
    }

    @ParameterizedTest
    @CsvSource({", 200", "text/xml, 200", "'', 415", "text/plain, 415", "application/soap+xml, 415"})
    void shouldDefaultToSoap11_onlyWhenContentTypeIsAbsent(String contentType, int status) throws Exception {
        var endpoint = new SoapEndpoint("SystemInfoService", SystemInfoWs.class, new SystemInfoWs(), null);
        var request = new MockHttpServletRequest("POST", "/ws/SystemInfoService") {
            /**
             * Preserves an empty Content-Type value that Spring's addHeader would discard.
             *
             * @param name String the case-insensitive header name
             * @return String the supplied Content-Type or the original value for other headers, null if absent
             */
            @Override public String getHeader(String name) {
                return "Content-Type".equalsIgnoreCase(name) ? contentType : super.getHeader(name);
            }
        };
        request.setContent("""
                <s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" xmlns:ws="http://ws.oscarehr.org/">
                    <s:Body><ws:isAlive/></s:Body>
                </s:Envelope>""".getBytes(StandardCharsets.UTF_8));
        var response = new MockHttpServletResponse();
        SoapRequestContext.bind(new SoapRequestContext(request, response)).call(() -> {
            endpoint.handleRequest(request, response);
            return null;
        });
        assertThat(response.getStatus()).isEqualTo(status);
        if (status == 200) assertThat(response.getContentAsString()).contains("<return>alive</return>");
        else assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @Test
    void shouldRecognizeHeadAsAMetadataRequest_whenQueryingTheWsdl() throws Exception {
        var login = mock(LoginWs.class);
        var endpoint = new SoapEndpoint("LoginService", LoginWs.class, login, null);
        var request = new MockHttpServletRequest("HEAD", "/ws/LoginService");
        request.setServletPath("/ws/LoginService");
        request.setQueryString("wsdl");
        var response = new MockHttpServletResponse();
        endpoint.handleRequest(request, response);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentType()).startsWith("text/xml");
        verifyNoInteractions(login);
    }

    @ParameterizedTest
    @ValueSource(strings = {"utf_8", "ISO-8859_1", "ISO-2022-CN"})
    void shouldRejectAnUnsupportedReplyCharset_beforeInvokingTheService(String charset) throws Exception {
        var service = mock(SystemInfoWs.class);
        var endpoint = new SoapEndpoint("SystemInfoService", SystemInfoWs.class, service, null);
        var request = new MockHttpServletRequest("POST", "/ws/SystemInfoService") {
            /**
             * Exposes the unsupported charset without asking the mock request to resolve it.
             *
             * @return String the charset name supplied by the test
             */
            @Override public String getCharacterEncoding() { return charset; }
        };
        request.addHeader("Content-Type", "text/xml; charset=" + charset);
        request.setContent("""
                <s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" xmlns:ws="http://ws.oscarehr.org/">
                    <s:Body><ws:isAlive/></s:Body>
                </s:Envelope>""".getBytes(StandardCharsets.US_ASCII));
        var response = new MockHttpServletResponse();
        SoapRequestContext.bind(new SoapRequestContext(request, response)).call(() -> {
            endpoint.handleRequest(request, response);
            return null;
        });
        verifyNoInteractions(service);
        assertThat(response.getStatus()).isEqualTo(415);
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @Test
    void shouldAcceptLongEnvelopeStartTags_withoutAnXmlDeclaration() throws Exception {
        var endpoint = new SoapEndpoint("SystemInfoService", SystemInfoWs.class, new SystemInfoWs(), null);
        var request = new MockHttpServletRequest("POST", "/ws/SystemInfoService");
        request.setContentType("text/xml");
        var xml = new StringBuilder("<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\"");
        for (int i = 0; i < 100; i++) {
            xml.append(" xmlns:ns").append(i).append("=\"urn:example:generated:soap:contract:").append(i).append("\"");
        }
        xml.append(" xmlns:ws=\"http://ws.oscarehr.org/\"><s:Body><ws:isAlive/></s:Body></s:Envelope>");
        assertThat(xml.indexOf(">")).isGreaterThan(4096);
        request.setContent(xml.toString().getBytes(StandardCharsets.UTF_8));
        var response = new MockHttpServletResponse();
        SoapRequestContext.bind(new SoapRequestContext(request, response)).call(() -> {
            endpoint.handleRequest(request, response);
            return null;
        });
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).contains("<return>alive</return>");
    }

    @Test
    void shouldReportAClientFault_whenTheReplayedXmlIsIncomplete() throws Exception {
        var login = mock(LoginWs.class);
        assertFault(LoginWs.class, login, "<ws:login>", "Client", "Problems creating SAAJ object model");
        verifyNoInteractions(login);
    }

    @Test
    void shouldPreserveTheHttpErrorStatus_whenWritingAClientFault() throws Exception {
        var login = mock(LoginWs.class);
        var response = new MockHttpServletResponse();
        response.setStatus(400);
        invoke(LoginWs.class, login, "<ws:login>", response);
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentAsString()).contains("Client", "Problems creating SAAJ object model");
        verifyNoInteractions(login);
    }

    @Test
    void shouldPropagateWriteFailure_withoutAppendingASecondEnvelope() throws Exception {
        var response = new MockHttpServletResponse() {
            private boolean failFlush = true;

            /**
             * Wraps the response stream to simulate a failure after writing a SOAP reply.
             *
             * @return ServletOutputStream the stream that fails on the response's first flush
             */
            @Override public ServletOutputStream getOutputStream() {
                return new DelegatingServletOutputStream(super.getOutputStream()) {
                    /**
                     * Fails once so that any subsequent fault envelope would still reach the response.
                     *
                     * @throws IOException on the first flush or if the underlying stream fails
                     */
                    @Override public void flush() throws IOException {
                        if (failFlush) {
                            failFlush = false;
                            throw new IOException("synthetic flush failure");
                        }
                        super.flush();
                    }
                };
            }
        };
        assertThatThrownBy(() -> invoke(SystemInfoWs.class, new SystemInfoWs(), "<ws:isAlive/>", response))
                .isInstanceOf(IOException.class).hasRootCauseMessage("synthetic flush failure");
        assertThat(response.getContentAsString()).contains("<return>alive</return>").doesNotContain("Fault");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "<s:Header/><s:Header/><s:Body><ws:login/></s:Body>",
            "<other/><s:Body><ws:login/></s:Body>",
            "<s:Body/><s:Body><ws:login/></s:Body>",
            "text<s:Body><ws:login/></s:Body>",
            "<![CDATA[unexpected]]><s:Body><ws:login/></s:Body>",
            "<s:Header>text</s:Header><s:Body><ws:login/></s:Body>",
            "<s:Body>text<ws:login/></s:Body>",
            "<s:Body><ws:login/><![CDATA[unexpected]]></s:Body>"
    })
    void shouldRejectInvalidEnvelopeContent_beforeDispatch(String content) throws Exception {
        var login = mock(LoginWs.class);
        var endpoint = new SoapEndpoint("LoginService", LoginWs.class, login, null);
        var request = new MockHttpServletRequest("POST", "/ws/LoginService");
        request.setContentType("text/xml");
        request.setContent("""
                <s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" xmlns:ws="http://ws.oscarehr.org/">
                    %s
                </s:Envelope>""".formatted(content).getBytes(StandardCharsets.UTF_8));
        var response = new MockHttpServletResponse();
        SoapRequestContext.bind(new SoapRequestContext(request, response)).call(() -> {
            endpoint.handleRequest(request, response);
            return null;
        });
        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(response.getContentAsString()).contains("Invalid SOAP envelope");
        verifyNoInteractions(login);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "<ws:login/><ws:login2/>", "<ws:login/><ws:login/>"})
    void shouldRequireExactlyOneOperation_beforeInvokingTheService(String payload) throws Exception {
        var login = mock(LoginWs.class);
        assertFault(LoginWs.class, login, payload, "Client", "Expected one SOAP operation");
        verifyNoInteractions(login);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "<ws:addAppointment/> | Appointment is required",
            "<ws:updateAppointment/> | Appointment ID is required"
    })
    void shouldReportMissingAppointmentInputs_forAddAndUpdate(String payload, String message) throws Exception {
        var service = new ScheduleWs();
        grant(service, "_appointment", "w");
        assertFault(ScheduleWs.class, service, payload, "Server", message);
    }

    @Test
    void shouldTellTheCallerToReload_whenTheAppointmentIsStale() throws Exception {
        var service = new ScheduleWs();
        grant(service, "_appointment", "w");
        var schedule = mock(ScheduleManager.class);
        ReflectionTestUtils.setField(service, "scheduleManager", schedule);
        when(schedule.updateAppointment(eq(caller), eq(42), eq("1234"),
                eq(ScheduleManager.AppointmentUpdateAction.UPDATE), any()))
                .thenThrow(new AppointmentUpdateException(AppointmentUpdateException.Reason.STALE_VERSION));
        assertFault(ScheduleWs.class, service, """
                <ws:updateAppointment><arg0>
                    <demographicNo>0</demographicNo><id>42</id><programId>0</programId>
                    <updateDateTime>1970-01-01T00:00:01.234Z</updateDateTime>
                </arg0></ws:updateAppointment>
                """, "Server", "Appointment has changed; reload before saving");
    }

    @Test
    void shouldBindNarrowerIntegerTypes_toScalarAndRepeatedArguments() throws Exception {
        var schedule = mock(ScheduleWs.class);
        var single = invoke(ScheduleWs.class, schedule, """
                <ws:getAppointment2><arg0 xsi:type="xs:short">42</arg0><arg1>true</arg1></ws:getAppointment2>
                """);
        assertThat(single.getStatus()).isEqualTo(200);
        verify(schedule).getAppointment2(42, true);

        var demographics = mock(DemographicWs.class);
        var repeated = invoke(DemographicWs.class, demographics, """
                <ws:getDemographics><arg0 xsi:type="xs:byte">42</arg0><arg0>43</arg0></ws:getDemographics>
                """);
        assertThat(repeated.getStatus()).isEqualTo(200);
        verify(demographics).getDemographics(new Integer[]{42, 43});
    }

    @Test
    void shouldAcceptTheMaximumPageAndExplainLargerRequests_onEachFilteredFeed() throws Exception {
        var projections = mock(CdsLegacyProjectionService.class);
        var allergies = new AllergyWs();
        allergies.setCdsLegacyProjectionService(projections);
        ReflectionTestUtils.setField(allergies, "allergyManager", mock(AllergyManager.class));
        var measurements = new MeasurementWs();
        measurements.setCdsLegacyProjectionService(projections);
        ReflectionTestUtils.setField(measurements, "measurementManager", mock(MeasurementManager.class));
        var preventions = new PreventionWs(mock(PreventionManager.class), mock(PreventionDateService.class), projections);

        assertFilteredFeedLimit(allergies, "_allergy", "getAllergiesByProgramProviderDemographicDate");
        assertFilteredFeedLimit(measurements, "_measurement", "getMeasurementsByProgramProviderDemographicDate");
        assertFilteredFeedLimit(preventions, "_prevention", "getPreventionsByProgramProviderDemographicDate");
        var prescriptions = new PrescriptionWs();
        var manager = mock(PrescriptionManager.class);
        ReflectionTestUtils.setField(prescriptions, "prescriptionManager", manager);
        try (var beans = mockStatic(SpringUtils.class)) {
            beans.when(() -> SpringUtils.getBean(PrescriptionManager.class)).thenReturn(manager);
            assertFilteredFeedLimit(prescriptions, "_rx", "getPrescriptionsByProgramProviderDemographicDate");
        }
    }

    private void assertFilteredFeedLimit(AbstractWs service, String object, String operation) throws Exception {
        var policy = grant(service, object, "r");
        when(policy.hasPrivilege(caller, object, "r", "123")).thenReturn(true);
        when(policy.isAllowedAccessToPatientRecord(caller, 123)).thenReturn(true);
        String payload = "<ws:%1$s>%2$s<arg3>2026-01-02T00:00:00Z</arg3><arg4>%3$d</arg4></ws:%1$s>";
        assertFault(service.getClass(), service, payload.formatted(operation, "", 5001),
                "Server", "Requested too large of a result list size : 5001");
        for (String patient : List.of("", "<arg2>123</arg2>")) {
            var reply = invoke(service.getClass(), service, payload.formatted(operation, patient, 5000));
            assertThat(reply.getStatus()).as(operation).isEqualTo(200);
            assertThat(reply.getContentAsString()).contains(operation + "Response");
        }
    }

    @Test
    void shouldExplainInvalidMeasurements_withoutExposingUnexpectedErrors() throws Exception {
        caller.setLoggedInProvider(new io.github.carlos_emr.carlos.commn.model.Provider("123"));
        var service = new MeasurementWs();
        var policy = grant(service, "_measurement", "w");
        when(policy.hasPrivilege(caller, "_measurement", "w", "123")).thenReturn(true);
        when(policy.isAllowedAccessToPatientRecord(caller, 123)).thenReturn(true);
        ReflectionTestUtils.setField(service, "measurementManager", new MeasurementManagerImpl());
        String payload = """
                <ws:addMeasurement><arg0><dateObserved>%s</dateObserved>
                    <demographicId>123</demographicId><providerNo>%s</providerNo>
                </arg0></ws:addMeasurement>
                """;
        assertFault(MeasurementWs.class, service, payload.formatted("2026-01-02T00:00:00Z", "1234567"),
                "Server", "Invalid measurement providerNo");
        assertFault(MeasurementWs.class, service, payload.formatted("2026-01-02T00:00:00Z", "456"),
                "Server", "Invalid measurement providerNo");
        assertFault(MeasurementWs.class, service, payload.formatted("0900-01-02T00:00:00Z", "123"),
                "Server", "Timestamp is outside the supported database DATETIME range");

        var manager = mock(MeasurementManager.class);
        ReflectionTestUtils.setField(service, "measurementManager", manager);
        when(manager.addMeasurement(eq(caller), any())).thenThrow(new IllegalArgumentException("private details"));
        assertFault(MeasurementWs.class, service, payload.formatted("2026-01-02T00:00:00Z", "123"),
                "Server", "SOAP service failed");
    }

    @Test
    void shouldExplainNegativePagination_forBothPatientHistoryOperations() throws Exception {
        var service = new ScheduleWs();
        var policy = grant(service, "_appointment", "r");
        when(policy.hasPrivilege(caller, "_appointment", "r", "123")).thenReturn(true);
        when(policy.isAllowedAccessToPatientRecord(caller, 123)).thenReturn(true);
        var schedule = mock(ScheduleManager.class);
        ReflectionTestUtils.setField(service, "scheduleManager", schedule);
        assertFault(ScheduleWs.class, service, """
                <ws:getAppointmentsForPatient>
                    <arg0>123</arg0><arg1>-1</arg1><arg2>10</arg2>
                </ws:getAppointmentsForPatient>
                """, "Server", "First result cannot be negative");
        assertFault(ScheduleWs.class, service, """
                <ws:getAppointmentsForPatient2>
                    <arg0>123</arg0><arg1>0</arg1><arg2>-1</arg2><arg3>true</arg3>
                </ws:getAppointmentsForPatient2>
                """, "Server", "Max results cannot be negative");
        verifyNoInteractions(schedule);
    }

    @Test
    void shouldExplainNegativePagination_forBothDemographicSearches() throws Exception {
        var service = new DemographicWs();
        grant(service, "_demographic", "r");
        var manager = mock(DemographicManager.class);
        ReflectionTestUtils.setField(service, "demographicManager", manager);
        assertFault(DemographicWs.class, service, """
                <ws:searchDemographicByName><arg1>-1</arg1><arg2>10</arg2></ws:searchDemographicByName>
                """, "Server", "Invalid demographic search pagination");
        assertFault(DemographicWs.class, service, """
                <ws:searchDemographicsByAttributes>
                    <arg10>0</arg10><arg11 xsi:type="xs:short">-1</arg11>
                </ws:searchDemographicsByAttributes>
                """, "Server", "Invalid demographic search pagination");
        verifyNoInteractions(manager);
    }

    @Test
    void shouldRequireSearchCriteria_onlyForNonemptyDemographicPages() throws Exception {
        var service = new DemographicWs();
        grant(service, "_demographic", "r");
        var manager = mock(DemographicManager.class);
        ReflectionTestUtils.setField(service, "demographicManager", manager);
        String search = "<ws:searchDemographicsByAttributes><arg10>0</arg10><arg11>%d</arg11>"
                + "</ws:searchDemographicsByAttributes>";
        assertFault(DemographicWs.class, service, search.formatted(10), "Server", "at least one parameter must be present");
        verifyNoInteractions(manager);
        assertThat(invoke(DemographicWs.class, service, search.formatted(0)).getStatus()).isEqualTo(200);
    }

    @Test
    void shouldKeepTheReasons_forRefusedDemographicQueries() throws Exception {
        var service = new DemographicWs();
        grant(service, "_demographic", "r");
        var consents = mock(PatientConsentManager.class);
        ReflectionTestUtils.setField(service, "patientConsentManager", consents);
        assertFault(DemographicWs.class, service, "<ws:getAdmittedDemographicIdsByProgramProvider/>",
                "Server", "Legacy CAISI admissions have been retired");
        assertFault(DemographicWs.class, service, "<ws:getConsentedDemographicIdsAfter/>",
                "Server", "lastUpdate is required");
        verifyNoInteractions(consents);

        var type = new ConsentType();
        when(consents.getProviderSpecificConsent(caller)).thenReturn(type);
        when(consents.getConsentsByTypeAndEditDate(eq(caller), eq(type), any())).thenReturn(List.of(new Consent()));
        assertFault(DemographicWs.class, service, """
                <ws:getConsentedDemographicIdsAfter>
                    <lastUpdate>2026-01-02T00:00:00Z</lastUpdate>
                </ws:getConsentedDemographicIdsAfter>
                """, "Server", "Consent discovery returned a row without a patient ID");
    }

    @Test
    void shouldReportAnUnsupportedStoredDateFormat_forSingleAndBulkPreventionReads() throws Exception {
        var dates = mock(PartialDateDao.class);
        when(dates.getFormat(PartialDate.PREVENTION, 41, PartialDate.PREVENTION_PREVENTIONDATE)).thenReturn("unknown");
        var preventions = mock(PreventionManager.class);
        var service = new PreventionWs(preventions, new PreventionDateService(dates), mock(CdsLegacyProjectionService.class));
        var policy = grant(service, "_prevention", "r");
        when(policy.hasPrivilegeOrThrow(caller, "_prevention", "r", "123")).thenReturn(true);
        when(policy.hasPrivilege(caller, "_prevention", "r", "123")).thenReturn(true);
        when(policy.isAllowedAccessToPatientRecord(caller, 123)).thenReturn(true);
        var prevention = new Prevention();
        ReflectionTestUtils.setField(prevention, "id", 41);
        prevention.setDemographicId(123);
        when(preventions.getPrevention(caller, 41)).thenReturn(prevention);
        when(preventions.getByDemographicIdUpdatedAfterDate(eq(caller), eq(123), any())).thenReturn(List.of(prevention));
        String reason = "Unsupported prevention partial-date format requires review";
        assertFault(PreventionWs.class, service, "<ws:getPrevention><arg0>41</arg0></ws:getPrevention>", "Server", reason);
        assertFault(PreventionWs.class, service, """
                <ws:getPreventionsByDemographicIdAfter>
                    <lastUpdate>2026-01-02T00:00:00Z</lastUpdate><demographicId>123</demographicId>
                </ws:getPreventionsByDemographicIdAfter>
                """, "Server", reason);
        when(preventions.getPrevention(caller, 42)).thenThrow(new PreventionDatePrecisionException("private diagnostic"));
        assertFault(PreventionWs.class, service, "<ws:getPrevention><arg0>42</arg0></ws:getPrevention>",
                "Server", "SOAP service failed");
    }

    @Test
    void shouldExplainTheFault_whenAnImportedPreventionHasAnImpreciseDate() throws Exception {
        var preventions = mock(PreventionManager.class);
        var service = new PreventionWs(preventions, new PreventionDateService(mock(PartialDateDao.class)),
                mock(CdsLegacyProjectionService.class));
        var policy = grant(service, "_prevention", "r");
        when(policy.hasPrivilegeOrThrow(caller, "_prevention", "r", "123")).thenReturn(true);
        when(policy.isAllowedAccessToPatientRecord(caller, 123)).thenReturn(true);
        var prevention = new Prevention();
        prevention.setDemographicId(123);
        var source = new PreventionExt();
        source.setKeyval("cdsDatePrecision");
        prevention.addPreventionExt(source);
        when(preventions.getPrevention(caller, 41)).thenReturn(prevention);
        assertFault(PreventionWs.class, service, "<ws:getPrevention><arg0>41</arg0></ws:getPrevention>",
                "Server", "Prevention history contains a partial or unknown date; use a precision-aware representation");
    }

    private SecurityInfoManager grant(AbstractWs service, String object, String permission) {
        var policy = mock(SecurityInfoManager.class);
        when(policy.hasPrivilege(caller, object, permission, null)).thenReturn(true);
        ReflectionTestUtils.setField(service, "securityInfoManager", policy);
        return policy;
    }

    private MockHttpServletResponse invoke(Class<?> type, Object bean, String payload) throws Exception {
        return invoke(type, bean, payload, new MockHttpServletResponse());
    }

    private MockHttpServletResponse invoke(Class<?> type, Object bean, String payload,
                                          MockHttpServletResponse response) throws Exception {
        String service = SoapEndpoints.serviceName(type);
        var endpoint = new SoapEndpoint(service, type, bean, null);
        var request = new MockHttpServletRequest("POST", "/ws/" + service);
        LoggedInInfo.setLoggedInInfoIntoRequest(request, caller);
        request.setContentType("text/xml");
        request.setContent("""
                <s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" xmlns:ws="http://ws.oscarehr.org/"
                            xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance" xmlns:xs="http://www.w3.org/2001/XMLSchema">
                    <s:Body>%s</s:Body>
                </s:Envelope>""".formatted(payload).getBytes(StandardCharsets.UTF_8));
        SoapRequestContext.bind(new SoapRequestContext(request, response)).call(() -> {
            endpoint.handleRequest(request, response);
            return null;
        });
        return response;
    }

    private void assertFault(Class<?> type, Object bean, String payload, String code, String message) throws Exception {
        var response = invoke(type, bean, payload);
        assertThat(response.getStatus()).isEqualTo(500);
        var reply = MessageFactory.newInstance().createMessage(null,
                new ByteArrayInputStream(response.getContentAsByteArray()));
        var fault = reply.getSOAPBody().getFault();
        assertThat(fault.getFaultCodeAsQName()).isEqualTo(SoapServlet.faultCode(code));
        assertThat(fault.getFaultString()).isEqualTo(message);
        assertThat(fault.hasDetail()).isFalse();
    }
}
