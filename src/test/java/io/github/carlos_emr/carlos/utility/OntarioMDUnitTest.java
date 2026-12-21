/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.utility;

import java.io.StringReader;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
class OntarioMDUnitTest {
    @Test
    void shouldRoundTripSoapValuesAndRefuseLogin_whenConfigurationIsIncomplete() throws Exception {
        String text = " Côté <One> & 'two' ";
        var xml = XmlUtils.createSecureXmlTreeParser().parse(new StringReader(OntarioMD.envelope("user" + text, "secret" + text, "clinic" + text)));
        var session = xml.getRootElement().getChildren().getFirst().getChildren().getFirst();
        assertThat(session.getChildText("username")).isEqualTo("user" + text);
        assertThat(session.getChildText("password")).isEqualTo("secret" + text);
        assertThat(session.getChildText("incomingRequestor")).isEqualTo("clinic" + text);
        assertThat(new OntarioMD().loginToOntarioMD("user", "", "clinic")).isNull();
        assertThat(new OntarioMD().loginToOntarioMD("user", "example", null)).isNull();
    }

    @Test
    void shouldStopWithoutSendingCredentialsAgain_whenRequestTimesOut() throws Exception {
        var client = mock(HttpClient.class);
        when(client.send(any(), any())).thenThrow(new HttpTimeoutException("timeout"));
        assertThat(OntarioMD.authenticate(client, "user", "example", "clinic")).isNull();
        var request = ArgumentCaptor.forClass(HttpRequest.class);
        verify(client).send(request.capture(), any());
        assertThat(request.getValue().timeout()).contains(java.time.Duration.ofSeconds(15));
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldAcceptCompleteSessionsAndRecognizeRefusals_whenResponsesArrive() throws Exception {
        var client = mock(HttpClient.class);
        HttpResponse<byte[]> response = mock(HttpResponse.class);
        when(client.send(any(), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<byte[]>>any())).thenReturn(response);
        when(response.statusCode()).thenReturn(200);
        when(response.body()).thenReturn(new byte[0]);
        assertThat(OntarioMD.authenticate(client, "user", "example", "clinic")).isNull();
        when(response.body()).thenReturn("<r><returnCode>0</returnCode></r>".getBytes(StandardCharsets.UTF_8));
        assertThat(OntarioMD.authenticate(client, "user", "example", "clinic")).isNull();
        when(response.body()).thenReturn("<r><returnCode>-1</returnCode></r>".getBytes(StandardCharsets.UTF_8));
        assertThat(OntarioMD.authenticate(client, "user", "example", "clinic")).containsEntry("returnCode", "-1");
        when(response.body()).thenReturn(("<r><returnCode>0</returnCode><jsessionID>one</jsessionID>"
                + "<ptLoginToken>two</ptLoginToken></r>").getBytes(StandardCharsets.UTF_8));
        assertThat(OntarioMD.authenticate(client, "user", "example", "clinic"))
                .containsEntry("returnCode", "0").containsEntry("jsessionID", "one").containsEntry("ptLoginToken", "two");
    }

    @Test
    void shouldWriteSoapEnvelope_withEscapedCredentials() {
        assertThat(OntarioMD.envelope("u&<", "p", "r")).isEqualTo(
                "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\r\n<soap:Envelope xmlns:soap=\"http://schemas.xmlsoap.org/soap/envelope/\"><soap:Body>"
                + "<ns1:getSession xmlns:ns1=\"urn:OMDAutomatedAuthentication\"><username>u&amp;&lt;</username><password>p</password>"
                + "<incomingRequestor>r</incomingRequestor></ns1:getSession></soap:Body></soap:Envelope>\r\n");
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldReadTokens_whenResponseElementsAreNamespaced() throws Exception {
        var client = mock(HttpClient.class);
        HttpResponse<byte[]> response = mock(HttpResponse.class);
        when(client.send(any(), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<byte[]>>any())).thenReturn(response);
        when(response.statusCode()).thenReturn(200);
        when(response.body()).thenReturn(("<s:Envelope xmlns:s=\"urn:s\"><s:Body><n:r xmlns:n=\"urn:n\">"
                + "<n:returnCode>0</n:returnCode><n:ptLoginToken>FAKE<b>T</b></n:ptLoginToken>"
                + "<jsessionID>FAKEJ</jsessionID></n:r></s:Body></s:Envelope>").getBytes(StandardCharsets.UTF_8));

        var result = OntarioMD.authenticate(client, "user", "example", "clinic");

        assertThat(result).containsEntry("returnCode", "0").containsEntry("ptLoginToken", "FAKET")
                .containsEntry("jsessionID", "FAKEJ");
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldReturnNull_whenResponseCarriesADoctype() throws Exception {
        var client = mock(HttpClient.class);
        HttpResponse<byte[]> response = mock(HttpResponse.class);
        when(client.send(any(), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<byte[]>>any())).thenReturn(response);
        when(response.statusCode()).thenReturn(200);
        when(response.body()).thenReturn(("<!DOCTYPE r [<!ENTITY e \"FAKE\">]><r><returnCode>-1</returnCode></r>")
                .getBytes(StandardCharsets.UTF_8));

        assertThat(OntarioMD.authenticate(client, "user", "example", "clinic")).isNull();
    }

    @Test
    void shouldReturnNull_whenUsernameHoldsAControlCharacter() throws Exception {
        var client = mock(HttpClient.class);

        assertThat(OntarioMD.authenticate(client, "u\u0001", "example", "clinic")).isNull();
        verifyNoInteractions(client);
    }
}
