/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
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
 */
package io.github.carlos_emr.carlos.prescript.util;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import org.apache.logging.log4j.Level;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import org.xml.sax.SAXParseException;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.SocketException;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Date;
import java.util.Hashtable;
import java.util.List;
import java.util.Map;
import java.util.Vector;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests for {@link SimpleXmlRpcClient}.
 *
 * <p>Uses a JDK built-in {@link HttpServer} to serve controlled XML-RPC responses without
 * requiring a network connection or external dependencies. Tests cover the four critical
 * paths identified in the PR review: XXE protection, fault handling, type mapping, and
 * XML special-character escaping.</p>
 *
 * @since 2026-02-26
 */
@Tag("unit")
@DisplayName("SimpleXmlRpcClient")
class SimpleXmlRpcClientTest {

    private HttpServer mockServer;
    private SimpleXmlRpcClient client;

    @BeforeEach
    void setUp() throws IOException {
        mockServer = HttpServer.create(new InetSocketAddress(0), 0);
        mockServer.start();
        int port = mockServer.getAddress().getPort();
        client = new SimpleXmlRpcClient("http://localhost:" + port);
    }

    @AfterEach
    void tearDown() {
        mockServer.stop(0);
    }

    // -------------------------------------------------------------------------
    // Helper: register a single static response on the mock server
    // -------------------------------------------------------------------------

    private void serveXml(String responseBody) {
        mockServer.createContext("/", exchange -> {
            byte[] bytes = responseBody.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.getResponseBody().close();
        });
    }

    private void serveHttpStatus(int statusCode) {
        mockServer.createContext("/", exchange -> {
            exchange.sendResponseHeaders(statusCode, -1);
            exchange.getResponseBody().close();
        });
    }

    // -------------------------------------------------------------------------
    // XXE protection
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("should throw exception when response contains XXE DOCTYPE declaration")
    void shouldThrowException_whenResponseContainsXxeDoctype() {
        String xxePayload = "<?xml version=\"1.0\"?>"
                + "<!DOCTYPE foo [<!ENTITY xxe SYSTEM \"file:///etc/passwd\">]>"
                + "<methodResponse><params><param><value>&xxe;</value></param></params></methodResponse>";
        serveXml(xxePayload);

        assertThatThrownBy(() -> client.execute("test", new Vector()))
                .isInstanceOf(SAXParseException.class);
    }

    // -------------------------------------------------------------------------
    // Fault handling
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("should throw XmlRpcFaultException with correct code when server returns non-zero fault")
    void shouldThrowXmlRpcFaultException_whenServerReturnsFaultWithNonZeroCode() {
        String faultResponse = "<?xml version=\"1.0\"?>"
                + "<methodResponse><fault><value><struct>"
                + "<member><name>faultCode</name><value><int>42</int></value></member>"
                + "<member><name>faultString</name><value><string>Drug not found</string></value></member>"
                + "</struct></value></fault></methodResponse>";
        serveXml(faultResponse);

        assertThatThrownBy(() -> client.execute("get_drug_by_DIN", new Vector()))
                .isInstanceOf(XmlRpcFaultException.class)
                .satisfies(e -> assertThat(((XmlRpcFaultException) e).code).isEqualTo(42))
                .hasMessageContaining("Drug not found");
    }

    @Test
    @DisplayName("should throw XmlRpcFaultException with code 0 when server returns no-result fault")
    void shouldThrowXmlRpcFaultExceptionWithCodeZero_whenServerReturnsNoResultFault() {
        String faultResponse = "<?xml version=\"1.0\"?>"
                + "<methodResponse><fault><value><struct>"
                + "<member><name>faultCode</name><value><int>0</int></value></member>"
                + "<member><name>faultString</name><value><string>None found</string></value></member>"
                + "</struct></value></fault></methodResponse>";
        serveXml(faultResponse);

        assertThatThrownBy(() -> client.execute("get_drug_by_DIN", new Vector()))
                .isInstanceOf(XmlRpcFaultException.class)
                .satisfies(e -> assertThat(((XmlRpcFaultException) e).code).isZero());
    }

    @Test
    @DisplayName("autocomplete maps an explicit zero fault to one no-match row and preserves the legacy empty vector")
    void shouldDistinguishAnExplicitNoMatchFromAnUnavailableCatalogue() throws Exception {
        serveXml("""
                <methodResponse><fault><value><struct>
                  <member><name>faultCode</name><value><int>0</int></value></member>
                  <member><name>faultString</name><value><string>No result</string></value></member>
                </struct></value></fault></methodResponse>
                """);
        var catalogue = new RxDrugRef("http://localhost:" + mockServer.getAddress().getPort());
        assertThat(catalogue.searchDrugSuggestions("synthetic", true))
                .isEqualTo(List.of(Map.of("id", 0, "name", "None found")));
        assertThat(catalogue.list_drug_element3("synthetic", false)).isEmpty();
    }

    @Test
    void shouldReportGenericZeroFaultAsUnavailableForCatalogueAndAllergyLookups() throws Exception {
        serveXml("""
                <methodResponse><fault><value><struct>
                  <member><name>faultCode</name><value><int>0</int></value></member>
                  <member><name>faultString</name><value><string>Database unavailable</string></value></member>
                </struct></value></fault></methodResponse>
                """);
        var catalogue = new RxDrugRef("http://localhost:" + mockServer.getAddress().getPort());
        assertThat(catalogue.searchDrugSuggestions("synthetic", false)).isNull();
        assertThat(catalogue.list_search_element_select_categories("synthetic", new Vector<>(), true)).isNull();
        assertThat(catalogue.list_drug_class(new Vector<>())).isNull();
    }

    @Test
    @DisplayName("a missing response value remains distinct from an explicit no-match fault")
    void shouldKeepMissingCatalogueDataUnavailable() throws Exception {
        serveXml("<methodResponse/>");
        var catalogue = new RxDrugRef("http://localhost:" + mockServer.getAddress().getPort());
        assertThat(catalogue.searchDrugSuggestions("synthetic", false)).isNull();
        assertThat(catalogue.list_drug_element3("synthetic", true)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"int", "double", "dateTime.iso8601"})
    @DisplayName("locally malformed catalogue values are never interpreted as remote no-match faults")
    void shouldRejectMalformedValuesInCatalogueRows(String type) {
        serveXml("<methodResponse><params><param><value><array><data><value><" + type
                + ">invalid</" + type + "></value></data></array></value></param></params></methodResponse>");
        var catalogue = new RxDrugRef("http://localhost:" + mockServer.getAddress().getPort());
        assertThatThrownBy(() -> catalogue.searchDrugSuggestions("synthetic", true))
                .isInstanceOfSatisfying(XmlRpcFaultException.class, fault -> assertThat(fault.code).isEqualTo(-32700));
    }

    @Test
    @DisplayName("legacy and autocomplete lookups preserve successfully decoded catalogue rows")
    void shouldPreserveCompletedCatalogueRows() throws Exception {
        serveXml("""
                <methodResponse><params><param><value><array><data><value><struct>
                  <member><name>id</name><value><int>17</int></value></member>
                  <member><name>name</name><value><string>Synthetic product</string></value></member>
                </struct></value></data></array></value></param></params></methodResponse>
                """);
        var catalogue = new RxDrugRef("http://localhost:" + mockServer.getAddress().getPort());
        var expected = List.of(Map.of("id", 17, "name", "Synthetic product"));
        assertThat(catalogue.searchDrugSuggestions("synthetic", true)).isEqualTo(expected);
        assertThat(catalogue.list_drug_element3("synthetic", false)).isEqualTo(expected);
    }

    @Test
    @DisplayName("a malformed fault cannot be interpreted as an explicit code-zero no-match")
    void shouldRejectFaultsWithoutAnIntegerCode() {
        serveXml("""
                <methodResponse><fault><value><struct>
                  <member><name>faultCode</name><value><string>unknown</string></value></member>
                </struct></value></fault></methodResponse>
                """);
        assertThatThrownBy(() -> client.execute("list_search_element3", new Vector<>()))
                .isInstanceOf(IOException.class).hasMessageContaining("integer faultCode");
    }

    // -------------------------------------------------------------------------
    // Type mapping: deserialization
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("should return Vector when response contains an array")
    void shouldReturnVector_whenResponseContainsArray() throws Exception {
        String arrayResponse = "<?xml version=\"1.0\"?>"
                + "<methodResponse><params><param><value>"
                + "<array><data>"
                + "<value><string>aspirin</string></value>"
                + "<value><string>ibuprofen</string></value>"
                + "</data></array>"
                + "</value></param></params></methodResponse>";
        serveXml(arrayResponse);

        Object result = client.execute("atc", new Vector());

        assertThat(result).isInstanceOf(Vector.class);
        @SuppressWarnings("unchecked")
        Vector<Object> vec = (Vector<Object>) result;
        assertThat(vec).containsExactly("aspirin", "ibuprofen");
    }

    @Test
    @DisplayName("should return Hashtable when response contains a struct")
    void shouldReturnHashtable_whenResponseContainsStruct() throws Exception {
        String structResponse = "<?xml version=\"1.0\"?>"
                + "<methodResponse><params><param><value>"
                + "<struct>"
                + "<member><name>din</name><value><string>12345</string></value></member>"
                + "<member><name>count</name><value><int>1</int></value></member>"
                + "</struct>"
                + "</value></param></params></methodResponse>";
        serveXml(structResponse);

        Object result = client.execute("get_drug", new Vector());

        assertThat(result).isInstanceOf(Hashtable.class);
        Hashtable<?, ?> ht = (Hashtable<?, ?>) result;
        assertThat(ht.get("din")).isEqualTo("12345");
        assertThat(ht.get("count")).isEqualTo(1);
    }

    @Test
    @DisplayName("should return null when response contains empty params section")
    void shouldReturnNull_whenResponseContainsEmptyParams() throws Exception {
        String emptyResponse = "<?xml version=\"1.0\"?>"
                + "<methodResponse><params></params></methodResponse>";
        serveXml(emptyResponse);

        Object result = client.execute("atc", new Vector());

        assertThat(result).isNull();
    }

    @Test
    @DisplayName("should return bare text as string when value element has no type child")
    void shouldReturnBareText_whenValueElementHasNoTypeChild() throws Exception {
        // XML-RPC spec allows <value>text</value> with no type element — treat as string
        String bareTextResponse = "<?xml version=\"1.0\"?>"
                + "<methodResponse><params><param><value>aspirin</value></param></params></methodResponse>";
        serveXml(bareTextResponse);

        Object result = client.execute("atc", new Vector());

        assertThat(result).isEqualTo("aspirin");
    }

    // -------------------------------------------------------------------------
    // dateTime.iso8601 deserialization (regression guard for DrugrefUtil cast)
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("should return Date when response contains dateTime.iso8601 in XML-RPC spec format")
    void shouldReturnDate_whenResponseContainsDateTimeIso8601SpecFormat() throws Exception {
        // XML-RPC spec format: yyyyMMddTHH:mm:ss
        String dateResponse = "<?xml version=\"1.0\"?>"
                + "<methodResponse><params><param><value>"
                + "<dateTime.iso8601>20260226T14:30:00</dateTime.iso8601>"
                + "</value></param></params></methodResponse>";
        serveXml(dateResponse);

        Object result = client.execute("getLastUpdateTime", new Vector());

        assertThat(result).isInstanceOf(Date.class);
    }

    @Test
    @DisplayName("should return Date when response contains dateTime.iso8601 in ISO 8601 format")
    void shouldReturnDate_whenResponseContainsDateTimeIso8601IsoFormat() throws Exception {
        // ISO 8601 proper format: yyyy-MM-dd'T'HH:mm:ss
        String dateResponse = "<?xml version=\"1.0\"?>"
                + "<methodResponse><params><param><value>"
                + "<dateTime.iso8601>2026-02-26T14:30:00</dateTime.iso8601>"
                + "</value></param></params></methodResponse>";
        serveXml(dateResponse);

        Object result = client.execute("getLastUpdateTime", new Vector());

        assertThat(result).isInstanceOf(Date.class);
    }

    @Test
    @DisplayName("should throw XmlRpcFaultException when response contains malformed integer value")
    void shouldThrowXmlRpcFaultException_whenResponseContainsMalformedInteger() {
        String badIntResponse = "<?xml version=\"1.0\"?>"
                + "<methodResponse><params><param><value>"
                + "<int>N/A</int>"
                + "</value></param></params></methodResponse>";
        serveXml(badIntResponse);

        assertThatThrownBy(() -> client.execute("test", new Vector()))
                .isInstanceOf(XmlRpcFaultException.class)
                .hasMessageContaining("N/A");
    }

    // -------------------------------------------------------------------------
    // XML special-character escaping
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("should escape XML special characters in string parameters")
    void shouldEscapeXmlSpecialChars_whenParamsContainReservedCharacters() throws Exception {
        // Capture the raw request body sent by the client
        String[] capturedBody = {null};
        mockServer.createContext("/capture", exchange -> {
            capturedBody[0] = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            String ok = "<?xml version=\"1.0\"?>"
                    + "<methodResponse><params><param><value><string>ok</string></value></param></params></methodResponse>";
            byte[] bytes = ok.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.getResponseBody().close();
        });

        SimpleXmlRpcClient captureClient = new SimpleXmlRpcClient(
                "http://localhost:" + mockServer.getAddress().getPort() + "/capture");

        Vector params = new Vector();
        params.addElement("Tylenol & Codeine <30mg> \"extra\" 'strength'");
        captureClient.execute("atc", params);

        assertThat(capturedBody[0]).contains("&amp;");
        assertThat(capturedBody[0]).contains("&lt;");
        assertThat(capturedBody[0]).contains("&gt;");
        assertThat(capturedBody[0]).contains("&quot;");
        assertThat(capturedBody[0]).contains("&apos;");
    }

    // -------------------------------------------------------------------------
    // HTTP status handling
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("should throw IOException containing status code when server returns non-200 HTTP status")
    void shouldThrowIoException_whenServerReturnsNonOkHttpStatus() {
        serveHttpStatus(503);

        assertThatThrownBy(() -> client.execute("atc", new Vector()))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("503");
    }

    @Test
    @DisplayName("should omit configured endpoint credentials from an HTTP failure")
    void shouldOmitEndpointCredentials_whenHttpRequestFails() {
        serveHttpStatus(503);
        SimpleXmlRpcClient credentialClient = new SimpleXmlRpcClient("http://fixture-user:fixture-secret@localhost:"
                + mockServer.getAddress().getPort() + "/?token=fixture-token");
        assertThatThrownBy(() -> credentialClient.execute("atc", new Vector()))
                .isInstanceOf(IOException.class)
                .hasMessage("DrugRef XML-RPC server returned HTTP 503 for 'atc'")
                .hasMessageNotContaining("fixture-user")
                .hasMessageNotContaining("fixture-secret")
                .hasMessageNotContaining("fixture-token");
    }

    @Test
    @DisplayName("should fail promptly when a custom per-request timeout is exceeded")
    void shouldTimeoutPromptly_whenCustomTimeoutIsExceeded() {
        CountDownLatch releaseResponse = new CountDownLatch(1);
        mockServer.createContext("/", exchange -> {
            try (exchange) {
                // Withhold headers until the client times out. If it ignores the short timeout,
                // return a distinct HTTP error well before the 30-second default.
                if (!releaseResponse.await(5, TimeUnit.SECONDS)) {
                    exchange.sendResponseHeaders(503, -1);
                }
            } catch (InterruptedException _) {
                Thread.currentThread().interrupt();
            }
        });
        try {
            assertThatThrownBy(() -> client.execute("identify", new Vector<>(), Duration.ofMillis(150)))
                    .isInstanceOf(HttpTimeoutException.class);
        } finally {
            releaseResponse.countDown();
        }
    }

    @Test
    void shouldUseTheDefaultTimeout_whenTheOverrideIsMissingOrNotPositive() throws Exception {
        serveXml("<methodResponse><params><param><value>ok</value></param></params></methodResponse>");
        for (Duration timeout : new Duration[]{null, Duration.ZERO, Duration.ofSeconds(-1)}) {
            assertThat(client.execute("identify", new Vector<>(), timeout)).isEqualTo("ok");
        }
    }

    @Test
    void shouldNotDispatch_whenTheCallerIsAlreadyInterrupted() {
        Thread.currentThread().interrupt();
        try {
            assertThatThrownBy(() -> client.execute("identify", new Vector<>()))
                    .isInstanceOf(InterruptedException.class);
        } finally {
            Thread.interrupted();
        }
    }

    @Test
    void shouldCancelThePendingResponse_whenTheCallerIsInterrupted() throws Exception {
        // Observe the HTTP/1.1 peer directly: interrupting get() alone leaves its exchange open.
        try (var server = new ServerSocket()) {
            server.bind(new InetSocketAddress("127.0.0.1", 0));
            server.setSoTimeout(5000);
            var stalled = new SimpleXmlRpcClient("http://127.0.0.1:" + server.getLocalPort());
            var outcome = new java.util.concurrent.CompletableFuture<Exception>();
            Thread caller = Thread.ofPlatform().start(() -> {
                try {
                    stalled.execute("identify", new Vector<>());
                    outcome.complete(null);
                } catch (Exception failure) {
                    outcome.complete(failure);
                }
            });
            try (var peer = server.accept()) {
                peer.setSoTimeout(5000);
                var request = peer.getInputStream();
                assertThat(request.read()).isNotNegative();
                caller.interrupt();
                assertThat(outcome.get(5, TimeUnit.SECONDS)).isInstanceOf(InterruptedException.class);
                try {
                    // EOF or a reset confirms cancellation. An orphaned request times out here
                    // well before the 30-second RPC deadline.
                    request.transferTo(java.io.OutputStream.nullOutputStream());
                } catch (SocketException _) {
                    // The peer reset the connection instead of sending a FIN.
                }
            } finally {
                caller.interrupt();
                caller.join(5000);
            }
        }
    }

    @Test
    @DisplayName("should enforce HTTPS for non-loopback DrugRef endpoints unless explicitly opted in")
    void shouldEnforceHttps_forNonLoopbackEndpoints() throws Exception {
        java.net.URI httpsUri = java.net.URI.create("https://drugref.example.invalid/drugref2/DrugrefService");
        assertThat(SimpleXmlRpcClient.validateEndpointUri(httpsUri)).isEqualTo(httpsUri);

        java.net.URI loopbackV6 = java.net.URI.create("http://[::1]:8080/drugref2/DrugrefService");
        assertThat(SimpleXmlRpcClient.validateEndpointUri(loopbackV6)).isEqualTo(loopbackV6);
        assertThat(SimpleXmlRpcClient.isLoopbackHost(null)).isFalse();
        assertThat(SimpleXmlRpcClient.isLoopbackHost("[unclosed")).isFalse();
        assertThat(SimpleXmlRpcClient.isLoopbackHost("127.0.0.1")).isTrue();
        assertThat(SimpleXmlRpcClient.isLoopbackHost("10.0.0.5")).isFalse();
        assertThat(SimpleXmlRpcClient.isLoopbackHost("drugref")).isFalse();

        assertThatThrownBy(() -> SimpleXmlRpcClient.validateEndpointUri(
                java.net.URI.create("ftp://drugref.example.invalid/drugref2")))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("Unsupported");

        java.net.URI dockerHttp = java.net.URI.create("http://drugref:8080/drugref2/DrugrefService");
        try (var props = org.mockito.Mockito.mockStatic(io.github.carlos_emr.CarlosProperties.class);
             var logs = LogCapture.forLogger(SimpleXmlRpcClient.class)) {
            var config = org.mockito.Mockito.mock(io.github.carlos_emr.CarlosProperties.class);
            props.when(io.github.carlos_emr.CarlosProperties::getInstance).thenReturn(config);

            org.mockito.Mockito.when(config.getProperty(SimpleXmlRpcClient.ALLOW_INSECURE_HTTP_PROPERTY))
                    .thenReturn(null);
            org.mockito.Mockito.when(config.getProperty("drugref_url")).thenReturn(
                    "http://fixture-user:fixture-secret@drugref.invalid:8080/drugref2/DrugrefService?token=fixture-token");
            assertThat(new RxDrugRef().atc("fixture drug")).isNull();
            assertThat(logs.events()).singleElement().satisfies(event -> {
                assertThat(event.getLevel()).isEqualTo(Level.WARN);
                assertThat(event.getThrown()).isNull();
                assertThat(event.getMessage().getFormattedMessage())
                        .contains("drugref_url", "HTTPS", "drugref.allow.insecure.http=true")
                        .doesNotContain("fixture-user", "fixture-secret", "drugref.invalid", "fixture-token", "fixture drug");
            });
            assertThatThrownBy(() -> SimpleXmlRpcClient.validateEndpointUri(dockerHttp))
                    .isInstanceOf(IOException.class)
                    .hasMessageContaining(SimpleXmlRpcClient.ALLOW_INSECURE_HTTP_PROPERTY);
            assertThat(logs.events()).hasSize(1);

            org.mockito.Mockito.when(config.getProperty(SimpleXmlRpcClient.ALLOW_INSECURE_HTTP_PROPERTY))
                    .thenReturn("true");
            assertThat(SimpleXmlRpcClient.validateEndpointUri(dockerHttp)).isEqualTo(dockerHttp);
        }
    }

    @Test
    void shouldReportTransportFailure_whenTheServerClosesWithoutAResponse() {
        mockServer.createContext("/", HttpExchange::close);
        assertThatThrownBy(() -> client.execute("identify", new Vector<>())).isInstanceOf(IOException.class);
    }

    @Test
    void shouldTimeOutReadingTheBody_whenHeadersArriveBeforeTheDeadline() {
        CountDownLatch releaseBody = new CountDownLatch(1);
        CountDownLatch bodyStarted = new CountDownLatch(1);
        mockServer.createContext("/", exchange -> {
            try (exchange) {
                exchange.sendResponseHeaders(200, 100);
                exchange.getResponseBody().write('<');
                exchange.getResponseBody().flush();
                bodyStarted.countDown();
                releaseBody.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException _) {
                Thread.currentThread().interrupt();
            }
        });
        try {
            assertThatThrownBy(() -> client.execute("identify", new Vector<>(), Duration.ofSeconds(1)))
                    .isInstanceOf(HttpTimeoutException.class);
            assertThat(bodyStarted.getCount()).isZero();
        } finally {
            releaseBody.countDown();
        }
    }

    @Test
    void shouldAcceptResponse_whenExactlyAtByteLimit() throws Exception {
        String xml = "<methodResponse/>";
        serveXml(xml + " ".repeat(SimpleXmlRpcClient.MAX_RESPONSE_BYTES - xml.length()));
        assertThat(client.execute("test", new Vector<>())).isNull();
    }

    @Test
    void shouldRejectResponse_whenBodyExceedsMaxBytes() {
        serveXml(" ".repeat(SimpleXmlRpcClient.MAX_RESPONSE_BYTES + 1));
        assertThatThrownBy(() -> client.execute("test", new Vector<>()))
                .isInstanceOf(IOException.class)
                .hasMessageContaining(Integer.toString(SimpleXmlRpcClient.MAX_RESPONSE_BYTES));
    }

    @Test
    void shouldPreserveTransportTimeout_whenRequestDeadlineFiresFirst() {
        var timeout = new HttpTimeoutException("request timed out");
        assertThatThrownBy(() -> SimpleXmlRpcClient.awaitResponse(
                CompletableFuture.failedFuture(timeout), Duration.ofSeconds(1)))
                .isSameAs(timeout);
    }

    @Test
    void shouldKeepCause_whenAsyncHandlerFails() {
        var failure = new IllegalStateException("response handler failed");
        assertThatThrownBy(() -> SimpleXmlRpcClient.awaitResponse(
                CompletableFuture.failedFuture(failure), Duration.ofSeconds(1)))
                .isInstanceOf(IOException.class)
                .hasCause(failure);
    }

    @Test
    void shouldDecodeAccents_whenServerDeclaresLatin1() throws Exception {
        mockServer.createContext("/", exchange -> {
            String xml = "<methodResponse><params><param><value><string>médicament</string></value>"
                    + "</param></params></methodResponse>";
            byte[] bytes = xml.getBytes(StandardCharsets.ISO_8859_1);
            exchange.getResponseHeaders().set("Content-Type", "text/xml; charset=ISO-8859-1");
            exchange.sendResponseHeaders(200, bytes.length);
            try (var out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        });
        assertThat(client.execute("test", new Vector<>())).isEqualTo("médicament");
    }

    @Test
    void shouldCancelRequest_whenCallerIsInterrupted() throws Exception {
        var sent = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        mockServer.createContext("/", exchange -> {
            try (exchange) {
                sent.countDown();
                release.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        var call = new FutureTask<>(() -> client.execute("test", new Vector<>()));
        Thread caller = Thread.startVirtualThread(call);
        try {
            assertThat(sent.await(5, TimeUnit.SECONDS)).isTrue();
            caller.interrupt();
            assertThatThrownBy(() -> call.get(5, TimeUnit.SECONDS))
                    .hasCauseInstanceOf(InterruptedException.class);
        } finally {
            release.countDown();
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldStopWaiting_whenResponseStallsBeforeOrAfterHeaders(boolean sendHeaders) {
        var sent = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        mockServer.createContext("/", exchange -> {
            try (exchange) {
                if (sendHeaders) {
                    exchange.sendResponseHeaders(200, 0);
                    exchange.getResponseBody().write('<');
                    exchange.getResponseBody().flush();
                }
                sent.countDown();
                release.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        var impatient = new SimpleXmlRpcClient("http://localhost:" + mockServer.getAddress().getPort(),
                Duration.ofSeconds(2));
        try {
            assertThatThrownBy(() -> impatient.execute("test", new Vector<>()))
                    .isInstanceOf(HttpTimeoutException.class);
            assertThat(sent.getCount()).isZero();
        } finally {
            release.countDown();
        }
    }
}
