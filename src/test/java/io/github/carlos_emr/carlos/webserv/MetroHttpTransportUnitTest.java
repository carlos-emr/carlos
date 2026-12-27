/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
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
package io.github.carlos_emr.carlos.webserv;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.TimeUnit;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import jakarta.jws.WebMethod;
import jakarta.jws.WebService;
import jakarta.xml.ws.BindingProvider;
import jakarta.xml.ws.Service;
import javax.xml.namespace.QName;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import static org.assertj.core.api.Assertions.assertThat;

/** Real HTTP client calls against a loopback fixture independent of both providers. */
@Tag("unit")
@Tag("webservice")
@Timeout(30)
class MetroHttpTransportUnitTest {

    private static final String SOAP_RESPONSE = """
            <soap:Envelope xmlns:soap="http://schemas.xmlsoap.org/soap/envelope/">
              <soap:Body>
                <ns:isAliveResponse xmlns:ns="http://ws.oscarehr.org/">
                  <return>soap-ok</return>
                </ns:isAliveResponse>
              </soap:Body>
            </soap:Envelope>
            """;

    private final ConcurrentLinkedQueue<ReceivedRequest> requests = new ConcurrentLinkedQueue<>();
    private HttpServer server;
    private String address;

    /** Minimal SOAP contract; payloads are synthetic transport fixtures. */
    @WebService(targetNamespace = "http://ws.oscarehr.org/", name = "SystemInfoWs")
    public interface EchoService {
        /** Returns the transport fixture's response. */
        @WebMethod
        String isAlive();
    }

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", this::respond);
        server.start();
        address = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void shouldPostRestBody_withStandardHttpTransport() throws Exception {
        try (var client = HttpClient.newHttpClient()) {
            HttpRequest request = HttpRequest.newBuilder(URI.create(address + "/rest"))
                    .header("Content-Type", "text/plain; charset=UTF-8")
                    .POST(HttpRequest.BodyPublishers.ofString("transport-écho", StandardCharsets.UTF_8))
                    .build();
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            assertThat(response.statusCode()).isEqualTo(200);
            assertThat(response.body()).isEqualTo("rest-ok");
            assertThat(requests).containsExactly(new ReceivedRequest("POST", "/rest", "transport-écho"));
        }
    }

    @Test
    void shouldCompleteAsyncRestCall_withoutApacheHttp4() throws Exception {
        try (var client = HttpClient.newHttpClient()) {
            HttpRequest request = HttpRequest.newBuilder(URI.create(address + "/rest")).GET().build();
            HttpResponse<String> response = client.sendAsync(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
                    .get(10, TimeUnit.SECONDS);
            assertThat(response.statusCode()).isEqualTo(200);
            assertThat(response.body()).isEqualTo("rest-ok");
            assertThat(requests).containsExactly(new ReceivedRequest("GET", "/rest", ""));
        }
    }

    @Test
    void shouldInvokeSoapProxy_withStandardHttpTransport() throws Exception {
        String ns = "http://ws.oscarehr.org/";
        Service service = Service.create(getClass().getResource("/wsdl/published/SystemInfoService.wsdl"),
                new QName(ns, "SystemInfoWsService"));
        EchoService proxy = service.getPort(new QName(ns, "SystemInfoWsPort"), EchoService.class);
        try (var connection = (java.io.Closeable) proxy) {
            var context = ((BindingProvider) proxy).getRequestContext();
            context.put(BindingProvider.ENDPOINT_ADDRESS_PROPERTY, address + "/soap");
            context.put(com.sun.xml.ws.developer.JAXWSProperties.CONNECT_TIMEOUT, 5000);
            context.put(com.sun.xml.ws.developer.JAXWSProperties.REQUEST_TIMEOUT, 5000);
            assertThat(proxy.isAlive()).isEqualTo("soap-ok");
            assertThat(requests).hasSize(1);
            ReceivedRequest request = requests.element();
            assertThat(request.method()).isEqualTo("POST");
            assertThat(request.path()).isEqualTo("/soap");
            assertThat(request.body()).contains("isAlive", ns);
        }
    }

    private void respond(HttpExchange exchange) throws IOException {
        try (exchange) {
            String path = exchange.getRequestURI().getPath();
            requests.add(new ReceivedRequest(exchange.getRequestMethod(), path,
                    new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)));
            boolean soap = "/soap".equals(path);
            byte[] body = (soap ? SOAP_RESPONSE : "rest-ok").getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type",
                    soap ? "text/xml; charset=UTF-8" : "text/plain; charset=UTF-8");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
        }
    }

    private record ReceivedRequest(String method, String path, String body) { }
}
