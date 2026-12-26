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

import ca.ontario.health.edt.EDTDelegate;
import io.github.carlos_emr.carlos.integration.ebs.client.ng.EdtClientBuilder;
import io.github.carlos_emr.carlos.integration.ebs.client.ng.EdtClientBuilderConfig;
import io.github.carlos_emr.carlos.utility.XmlUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.jws.WebMethod;
import jakarta.jws.WebService;
import jakarta.servlet.ServletConfig;
import jakarta.servlet.ServletException;
import org.apache.catalina.Context;
import org.apache.catalina.startup.Tomcat;
import org.apache.cxf.Bus;
import org.apache.cxf.BusFactory;
import org.apache.cxf.attachment.AttachmentDeserializer;
import org.apache.cxf.bus.extension.ExtensionManagerBus;
import org.apache.cxf.endpoint.Client;
import org.apache.cxf.endpoint.Server;
import org.apache.cxf.frontend.ClientProxy;
import org.apache.cxf.jaxws.JaxWsServerFactoryBean;
import org.apache.cxf.transport.servlet.CXFNonSpringServlet;
import org.apache.wss4j.dom.engine.WSSecurityEngine;
import org.apache.wss4j.dom.handler.RequestData;
import org.apache.wss4j.dom.handler.WSHandlerResult;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.xml.sax.InputSource;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayOutputStream;
import java.io.StringReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.zip.GZIPOutputStream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * End-to-end CXF JAX-WS + Tomcat 11 + WSS4J + MCEDT integration tests for SOAP inbound hardening
 * (issues #6592, #6676, #6854).
 *
 * <p>Verifies through a live HTTP Tomcat + CXF servlet pipeline that:</p>
 * <ul>
 *   <li>Inbound multipart SOAP requests are rejected with HTTP 415 before attachment parsing;</li>
 *   <li>Inbound gzip-compressed SOAP requests are rejected with HTTP 415 before decompression;</li>
 *   <li>Plain SOAP requests continue to succeed;</li>
 *   <li>The restricted {@link WSSecurityEngine} ignores SAML/Signature/EncryptedKey elements
 *       without invoking OpenSAML or XML crypto processors;</li>
 *   <li>{@link EdtClientBuilder} preserves MCEDT outbound MTOM attachment bounds even when the
 *       default bus configures {@code attachment-max-count=0}.</li>
 * </ul>
 *
 * @since 2026-12-06
 */
@Tag("integration")
@Tag("security")
@DisplayName("SOAP inbound transport, WSS4J restriction, and MCEDT client preservation")
class SoapInboundHardeningIntegrationTest {

    private static final int SMALL_LIMIT_BYTES = 256;
    private static Path baseDir;
    private static Tomcat tomcat;
    private static int port;
    private static Bus serverBus;
    private static Server server;
    private static Server smallLimitServer;

    /**
     * Minimal SOAP service exposed in the embedded Tomcat test container to verify inbound
     * transport hardening end-to-end.
     */
    @WebService(targetNamespace = "urn:test:hardening")
    public static class PingService {
        /**
         * Echoes the supplied value with a {@code pong:} prefix.
         *
         * @param value String the caller-supplied input token
         * @return String the echoed response payload
         */
        @WebMethod
        public String ping(String value) {
            return "pong:" + value;
        }
    }

    @BeforeAll
    static void startServer() throws Exception {
        baseDir = Files.createTempDirectory("carlos-soap-hardening");
        Path docBase = Files.createDirectories(baseDir.resolve("webapp"));
        tomcat = new Tomcat();
        tomcat.setBaseDir(Files.createDirectories(baseDir.resolve("tomcat")).toString());
        tomcat.setPort(0);
        tomcat.getConnector().setProperty("address", "127.0.0.1");
        tomcat.getHost().setAutoDeploy(false);

        Context context = tomcat.addContext("/carlos", docBase.toString());
        context.setParentClassLoader(SoapInboundHardeningIntegrationTest.class.getClassLoader());
        Tomcat.initWebappDefaults(context);

        CXFNonSpringServlet cxfServlet = new CXFNonSpringServlet() {
            @Override
            protected void loadBus(ServletConfig servletConfig) {
                super.loadBus(servletConfig);
                serverBus = getBus();
                serverBus.setProperty("org.apache.cxf.stax.maxElementCount", "50000");
                serverBus.setProperty(AttachmentDeserializer.ATTACHMENT_MAX_COUNT, "0");
                serverBus.setProperty(AttachmentDeserializer.ATTACHMENT_DIRECTORY,
                        SoapAttachmentSpillDirectory.resolveOrCreate(baseDir));

                JaxWsServerFactoryBean factory = new JaxWsServerFactoryBean();
                factory.setBus(serverBus);
                factory.setAddress("/PingService");
                factory.setServiceBean(new PingService());
                factory.setInInterceptors(List.of(new SoapRequestGuardInInterceptor()));
                server = factory.create();

                JaxWsServerFactoryBean smallFactory = new JaxWsServerFactoryBean();
                smallFactory.setBus(serverBus);
                smallFactory.setAddress("/SmallPingService");
                smallFactory.setServiceBean(new PingService());
                smallFactory.setInInterceptors(List.of(new SoapRequestGuardInInterceptor(SMALL_LIMIT_BYTES)));
                smallLimitServer = smallFactory.create();
            }
        };
        Tomcat.addServlet(context, "cxf", cxfServlet).setLoadOnStartup(1);
        context.addServletMappingDecoded("/ws/*", "cxf");

        tomcat.start();
        port = tomcat.getConnector().getLocalPort();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (smallLimitServer != null) {
            smallLimitServer.destroy();
        }
        if (server != null) {
            server.destroy();
        }
        if (serverBus != null) {
            serverBus.shutdown(true);
        }
        if (tomcat != null) {
            try {
                tomcat.stop();
            } finally {
                tomcat.destroy();
            }
        }
    }

    @Test
    @DisplayName("should reject inbound multipart SOAP with HTTP 415 without spilling attachments")
    void shouldRejectMultipartSoap_withHttp415OverHttp() throws Exception {
        String boundary = "----HardeningBoundary123";
        String multipartBody = "--" + boundary + "\r\n"
                + "Content-Type: application/xop+xml; charset=UTF-8; type=\"text/xml\"\r\n"
                + "Content-ID: <root@example.test>\r\n\r\n"
                + soapEnvelope("hello") + "\r\n"
                + "--" + boundary + "\r\n"
                + "Content-Type: application/octet-stream\r\n"
                + "Content-ID: <att1@example.test>\r\n\r\n"
                + "A".repeat(200_000) + "\r\n"
                + "--" + boundary + "--\r\n";

        HttpResponse<String> response = post(
                "multipart/related; type=\"application/xop+xml\"; boundary=\"" + boundary + "\"",
                null,
                multipartBody.getBytes(StandardCharsets.UTF_8));

        assertThat(response.statusCode()).isEqualTo(415);
        Path spillDir = baseDir.resolve(SoapAttachmentSpillDirectory.SUBDIRECTORY_NAME);
        try (var entries = Files.list(spillDir)) {
            assertThat(entries.toList())
                    .as("no attachment spill files may be written for rejected multipart SOAP")
                    .isEmpty();
        }
    }

    @Test
    @DisplayName("should reject inbound gzip-compressed SOAP with HTTP 415 before decompression")
    void shouldRejectGzipSoap_withHttp415OverHttp() throws Exception {
        ByteArrayOutputStream compressed = new ByteArrayOutputStream();
        try (GZIPOutputStream gzip = new GZIPOutputStream(compressed)) {
            gzip.write(soapEnvelope("compressed").getBytes(StandardCharsets.UTF_8));
        }

        HttpResponse<String> response = post("text/xml; charset=UTF-8", "gzip", compressed.toByteArray());

        assertThat(response.statusCode()).isEqualTo(415);
    }

    @Test
    @DisplayName("should process plain uncompressed SOAP requests normally")
    void shouldProcessPlainSoap_whenUncompressedTextXml() throws Exception {
        HttpResponse<String> response = post(
                "text/xml; charset=UTF-8",
                null,
                soapEnvelope("clinical-ok").getBytes(StandardCharsets.UTF_8));

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).contains("pong:clinical-ok");
    }

    @Test
    @DisplayName("should accept a chunked SOAP request exactly at the byte limit")
    void shouldAcceptChunkedSoap_atByteLimit() throws Exception {
        int payloadBytes = SMALL_LIMIT_BYTES - soapEnvelope("").getBytes(StandardCharsets.UTF_8).length;
        String payload = "X".repeat(payloadBytes);
        byte[] body = soapEnvelope(payload).getBytes(StandardCharsets.UTF_8);

        HttpResponse<String> response = postTo("/carlos/ws/SmallPingService", "text/xml; charset=UTF-8", null, body, true);

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).contains("pong:" + payload);
    }

    @Test
    @DisplayName("should reject oversized fixed-length SOAP POST with HTTP 413 over live HTTP")
    void shouldRejectOversizedFixedLengthSoap_withHttp413OverHttp() throws Exception {
        byte[] oversized = soapEnvelope("X".repeat(600)).getBytes(StandardCharsets.UTF_8);

        HttpResponse<String> response = postTo("/carlos/ws/SmallPingService", "text/xml; charset=UTF-8", null, oversized, false);

        assertThat(response.statusCode()).isEqualTo(413);
        assertThat(response.headers().firstValue("Connection")).contains("close");
    }

    @Test
    @DisplayName("should reject oversized chunked SOAP POST with HTTP 413 over live HTTP")
    void shouldRejectOversizedChunkedSoap_withHttp413OverHttp() throws Exception {
        byte[] oversized = soapEnvelope("Y".repeat(600)).getBytes(StandardCharsets.UTF_8);

        HttpResponse<String> response = postTo("/carlos/ws/SmallPingService", "text/xml; charset=UTF-8", null, oversized, true);

        assertThat(response.statusCode()).isEqualTo(413);
        assertThat(response.headers().firstValue("Connection")).contains("close");
    }

    @Test
    @DisplayName("should ignore SAML, Signature, EncryptedKey, and Kerberos BST elements in restricted WSSecurityEngine")
    void shouldIgnoreUnsupportedSecurityHeaders_inRestrictedWssEngine() throws Exception {
        String xml = """
                <soap:Envelope xmlns:soap="http://schemas.xmlsoap.org/soap/envelope/"
                               xmlns:wsse="http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-secext-1.0.xsd"
                               xmlns:ds="http://www.w3.org/2000/09/xmldsig#"
                               xmlns:xenc="http://www.w3.org/2001/04/xmlenc#"
                               xmlns:saml2="urn:oasis:names:tc:SAML:2.0:assertion">
                  <soap:Header>
                    <wsse:Security>
                      <saml2:Assertion ID="a1"><saml2:Issuer>untrusted</saml2:Issuer></saml2:Assertion>
                      <ds:Signature><ds:SignedInfo/><ds:SignatureValue>AAAA</ds:SignatureValue></ds:Signature>
                      <xenc:EncryptedKey><xenc:CipherData><xenc:CipherValue>BBBB</xenc:CipherValue></xenc:CipherData></xenc:EncryptedKey>
                      <wsse:BinarySecurityToken>CCCC</wsse:BinarySecurityToken>
                      <wsse:BinarySecurityToken ValueType="http://docs.oasis-open.org/wss/oasis-wss-kerberos-token-profile-1.1#GSS_Kerberosv5_AP_REQ">DDDD</wsse:BinarySecurityToken>
                    </wsse:Security>
                  </soap:Header>
                  <soap:Body/>
                </soap:Envelope>
                """;
        DocumentBuilderFactory dbf = XmlUtils.createSecureDocumentBuilderFactory();
        dbf.setNamespaceAware(true);
        Document doc = dbf.newDocumentBuilder().parse(new InputSource(new StringReader(xml)));
        Element securityHeader = (Element) doc.getElementsByTagNameNS(
                "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-secext-1.0.xsd",
                "Security").item(0);

        AuthenticationInWSS4JInterceptor interceptor = new AuthenticationInWSS4JInterceptor();
        interceptor.initialize();
        WSSecurityEngine engine = interceptor.getSecurityEngine(true);
        RequestData data = new RequestData();
        data.setWssConfig(engine.getWssConfig());

        // None of the disabled SAML/Signature/EncryptedKey/BST processors run (which would throw
        // crypto/SAML parsing failures on malformed tokens); zero security results are produced.
        WSHandlerResult result = engine.processSecurityHeader(securityHeader, data);
        assertThat(result.getResults()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("should preserve outbound MCEDT client MTOM attachment limits even when bus caps inbound count at zero")
    void shouldPreserveMcedtClientAttachments_whenServerBusCapsInboundAtZero(boolean configuredBus) {
        Bus previous = BusFactory.getThreadDefaultBus(false);
        var outbound = new ExtensionManagerBus();
        outbound.initialize();
        var beans = new org.springframework.beans.factory.support.DefaultListableBeanFactory();
        if (configuredBus) {
            beans.registerSingleton("ebsOutboundBus", outbound);
        }
        BusFactory.setThreadDefaultBus(serverBus);
        try (var spring = org.mockito.Mockito.mockStatic(SpringUtils.class, org.mockito.Mockito.CALLS_REAL_METHODS)) {
            spring.when(SpringUtils::getBeanFactory).thenReturn(beans);
            EdtClientBuilderConfig config = new EdtClientBuilderConfig();
            config.setLoggingRequired(false);
            config.setMtomEnabled(true);
            config.setServiceUrl("https://localhost/mcedt-stub");
            config.setConformanceKey("CONF-TEST");
            config.setAuditId("AUDIT-TEST");
            config.setServiceId("12345");
            config.setUserNameTokenUser("synthetic-user");
            config.setUserNameTokenPassword("synthetic-pass");
            config.setKeystoreUser("synthetic-ks");
            config.setKeystorePassword("synthetic-ks-pass");

            EDTDelegate proxy = new EdtClientBuilder(config).build(EDTDelegate.class);
            Client client = ClientProxy.getClient(proxy);
            try {
                assertThat(client.getBus()).isSameAs(configuredBus ? outbound : serverBus);
                assertThat(client.getEndpoint().get(AttachmentDeserializer.ATTACHMENT_MAX_COUNT))
                        .isEqualTo(AttachmentDeserializer.DEFAULT_ATTACHMENT_MAX_COUNT);
                assertThat(client.getEndpoint().get(AttachmentDeserializer.ATTACHMENT_MAX_SIZE))
                        .isEqualTo(AttachmentDeserializer.DEFAULT_ATTACHMENT_MAX_SIZE);
                assertThat(client.getEndpoint().get(AttachmentDeserializer.ATTACHMENT_MEMORY_THRESHOLD))
                        .isEqualTo(AttachmentDeserializer.THRESHOLD);
            } finally {
                client.destroy();
            }
        } finally {
            BusFactory.setThreadDefaultBus(previous);
            outbound.shutdown(true);
        }
    }

    private static HttpResponse<String> post(String contentType, String contentEncoding, byte[] body) throws Exception {
        return postTo("/carlos/ws/PingService", contentType, contentEncoding, body, false);
    }

    private static HttpResponse<String> postTo(
            String path, String contentType, String contentEncoding, byte[] body, boolean chunked) throws Exception {
        try (HttpClient client = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(10))
                .build()) {
            HttpRequest.BodyPublisher publisher = chunked
                    ? HttpRequest.BodyPublishers.ofInputStream(() -> new java.io.ByteArrayInputStream(body))
                    : HttpRequest.BodyPublishers.ofByteArray(body);
            HttpRequest.Builder req = HttpRequest.newBuilder(
                            URI.create("http://127.0.0.1:" + port + path))
                    .timeout(Duration.ofSeconds(20))
                    .header("Content-Type", contentType)
                    .POST(publisher);
            if (contentEncoding != null) {
                req.header("Content-Encoding", contentEncoding);
            }
            return client.send(req.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        }
    }

    private static String soapEnvelope(String value) {
        return "<soap:Envelope xmlns:soap=\"http://schemas.xmlsoap.org/soap/envelope/\""
                + " xmlns:h=\"urn:test:hardening\"><soap:Body>"
                + "<h:ping><arg0>" + value + "</arg0></h:ping>"
                + "</soap:Body></soap:Envelope>";
    }
}
