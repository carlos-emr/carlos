/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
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
 */

package io.github.carlos_emr.carlos.webserv;

import io.github.carlos_emr.CarlosProperties;
import org.apache.cxf.endpoint.Endpoint;
import org.apache.cxf.interceptor.Fault;
import org.apache.cxf.message.ExchangeImpl;
import org.apache.cxf.message.Message;
import org.apache.cxf.message.MessageImpl;
import org.apache.cxf.service.model.EndpointInfo;
import org.apache.cxf.transport.http.AbstractHTTPDestination;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** Disabled endpoint list matching, CXF EndpointInfo resolution, and trailing-segment resistance. */
@Tag("unit")
@Tag("security")
@DisplayName("SoapEndpointSwitchInInterceptor")
class SoapEndpointSwitchInInterceptorUnitTest {

    @ParameterizedTest
    @CsvSource(value = {
            "LabUploadService,BookingService | /ws/LabUploadService | true",
            "  labuploadservice  | /ws/LabUploadService/ | true",
            "LabUploadService | /ws/LabUploadService/// | true",
            // No service name can be read from the path: fail closed while any endpoint is disabled.
            "LabUploadService | /// | true",
            "LoginService | /ws/LoginService/extra | true",
            "LoginService | /ws/LoginService/a/b/c | true",
            "LoginService | /carlos/ws/LoginService/extra | true",
            "LoginService | /ws/LoginService;jsessionid=ABC/extra | true",
            "* | /ws/LoginService | true",
            "Booking\u017Fervice | /ws/BookingService | false",
            "BookingService | /ws/Booking\u017Fervice | false",
            "LabUpload | /ws/LabUploadService | false",
            "BookingService | /ws/DocumentService | false",
            "BookingService | /ws/DocumentService/BookingService | false",
            " | /ws/LabUploadService | false"
    }, delimiter = '|')
    void shouldMatchConfiguredNames_againstTheSoapEndpoint(String disabled, String path, boolean expected) {
        assertThat(SoapEndpointSwitchInInterceptor.isDisabled(disabled, path)).isEqualTo(expected);
    }

    @Test
    @DisplayName("should match canonical CXF EndpointInfo address even when request URI has trailing path segments")
    void shouldRejectDisabledEndpoint_whenRequestHasTrailingSegments() {
        Message message = messageWithEndpointAddress("/LoginService");
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/carlos/ws/LoginService/extra");
        request.setContextPath("/carlos");
        request.setServletPath("/ws");
        request.setPathInfo("/LoginService/extra");
        message.put(AbstractHTTPDestination.HTTP_REQUEST, request);

        assertThat(SoapEndpointSwitchInInterceptor.resolveServiceName(message)).isEqualTo("LoginService");
        assertThat(SoapEndpointSwitchInInterceptor.isDisabled("LoginService", message)).isTrue();
        assertThat(SoapEndpointSwitchInInterceptor.isDisabled("BookingService", message)).isFalse();
    }

    @Test
    @DisplayName("should resolve service name from absolute CXF EndpointInfo URL")
    void shouldResolveServiceName_fromAbsoluteEndpointUrl() {
        Message message = messageWithEndpointAddress("https://emr.clinic.example/carlos/ws/LoginService");
        assertThat(SoapEndpointSwitchInInterceptor.resolveServiceName(message)).isEqualTo("LoginService");
        assertThat(SoapEndpointSwitchInInterceptor.isDisabled("LoginService", message)).isTrue();
    }

    @Test
    @DisplayName("should fall back to ContainerRequestPath first service segment when EndpointInfo is absent")
    void shouldFallbackToContainerRequestPath_whenEndpointInfoMissing() {
        Message message = new MessageImpl();
        message.setExchange(new ExchangeImpl());
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/carlos/ws/LoginService/extra/path");
        request.setContextPath("/carlos");
        request.setServletPath("/ws");
        request.setPathInfo("/LoginService/extra/path");
        message.put(AbstractHTTPDestination.HTTP_REQUEST, request);

        assertThat(SoapEndpointSwitchInInterceptor.resolveServiceName(message)).isEqualTo("LoginService");
        assertThat(SoapEndpointSwitchInInterceptor.isDisabled("LoginService", message)).isTrue();
        assertThat(SoapEndpointSwitchInInterceptor.isDisabled("DocumentService", message)).isFalse();
    }

    @Test
    @DisplayName("should fail closed when disabled endpoints are configured and endpoint cannot be resolved")
    void shouldFailClosed_whenDisabledConfiguredAndServiceUnresolvable() {
        Message emptyMessage = new MessageImpl();
        emptyMessage.setExchange(new ExchangeImpl());

        assertThat(SoapEndpointSwitchInInterceptor.isDisabled("LoginService", emptyMessage)).isTrue();
        assertThat(SoapEndpointSwitchInInterceptor.isDisabled("", emptyMessage)).isFalse();
        assertThat(SoapEndpointSwitchInInterceptor.isDisabled(" , ", emptyMessage)).isFalse();
    }

    @Test
    @DisplayName("should throw 404 Fault in handleMessage for disabled endpoint and allow enabled endpoints")
    void shouldThrow404Fault_whenHandleMessageReceivesDisabledEndpoint() {
        CarlosProperties mockProps = mock(CarlosProperties.class);
        when(mockProps.getProperty(SoapEndpointSwitchInInterceptor.DISABLED_ENDPOINTS))
                .thenReturn("LoginService");

        SoapEndpointSwitchInInterceptor interceptor = new SoapEndpointSwitchInInterceptor();
        Message disabledMessage = messageWithEndpointAddress("/LoginService");
        Message enabledMessage = messageWithEndpointAddress("/BookingService");

        try (MockedStatic<CarlosProperties> propsStatic = mockStatic(CarlosProperties.class)) {
            propsStatic.when(CarlosProperties::getInstance).thenReturn(mockProps);

            assertThatThrownBy(() -> interceptor.handleMessage(disabledMessage))
                    .isInstanceOf(Fault.class)
                    .satisfies(fault -> assertThat(((Fault) fault).getStatusCode()).isEqualTo(404));

            assertThatCode(() -> interceptor.handleMessage(enabledMessage)).doesNotThrowAnyException();
        }
    }

    private static Message messageWithEndpointAddress(String address) {
        EndpointInfo info = new EndpointInfo();
        info.setAddress(address);
        Endpoint endpoint = mock(Endpoint.class);
        when(endpoint.getEndpointInfo()).thenReturn(info);
        ExchangeImpl exchange = new ExchangeImpl();
        exchange.put(Endpoint.class, endpoint);
        MessageImpl message = new MessageImpl();
        message.setExchange(exchange);
        return message;
    }
}
