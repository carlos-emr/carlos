/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.webserv;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

@Tag("unit")
class SoapEndpointUnitTest {
    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"wsdl=other", "xsd=1", "something=wsdl"})
    void shouldPublishOnlyTheRequestedContract(String query) throws Exception {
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
    @ValueSource(strings = {"", "<ws:login/><ws:login2/>", "<ws:login/><ws:login/>"})
    void shouldRequireExactlyOneOperationBeforeInvokingTheService(String payload) throws Exception {
        var login = mock(LoginWs.class);
        var endpoint = new SoapEndpoint("LoginService", LoginWs.class, login, null);
        var request = new MockHttpServletRequest("POST", "/ws/LoginService");
        request.setContentType("text/xml");
        request.setContent("""
                <s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" xmlns:ws="http://ws.oscarehr.org/">
                    <s:Body>%s</s:Body>
                </s:Envelope>""".formatted(payload).getBytes(StandardCharsets.UTF_8));
        var response = new MockHttpServletResponse();
        SoapRequestContext.bind(new SoapRequestContext(request, response)).call(() -> {
            endpoint.handleRequest(request, response);
            return null;
        });
        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(response.getContentAsString()).contains("Expected one SOAP operation");
        verifyNoInteractions(login);
    }
}
