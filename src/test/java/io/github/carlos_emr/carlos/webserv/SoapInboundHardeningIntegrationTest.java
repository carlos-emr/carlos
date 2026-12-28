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

import io.github.carlos_emr.carlos.integration.ebs.client.ng.EbsHttpsTestFixture;
import io.github.carlos_emr.carlos.utility.XmlUtils;
import org.apache.catalina.Context;
import org.apache.catalina.startup.Tomcat;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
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
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.zip.GZIPOutputStream;

import static org.assertj.core.api.Assertions.assertThat;

/** Replay requests through the production SOAP servlet on a loopback-only Tomcat. */
@Tag("integration")
@Tag("security")
class SoapInboundHardeningIntegrationTest {

    private static Tomcat tomcat;
    private static int port;

    @BeforeAll
    static void startServer(@org.junit.jupiter.api.io.TempDir Path baseDir) throws Exception {
        Path docBase = Files.createDirectories(baseDir.resolve("webapp"));
        tomcat = new Tomcat();
        tomcat.setBaseDir(Files.createDirectories(baseDir.resolve("tomcat")).toString());
        tomcat.setPort(0);
        tomcat.getConnector().setProperty("address", "127.0.0.1");
        tomcat.getHost().setAutoDeploy(false);

        Context context = tomcat.addContext("/carlos", docBase.toString());
        context.setParentClassLoader(SoapInboundHardeningIntegrationTest.class.getClassLoader());
        var beans = new DefaultListableBeanFactory();
        SoapEndpoints.services().forEach((name, type) -> beans.registerSingleton(name, mock(type)));
        when(beans.getBean(SystemInfoWs.class).isAlive()).thenReturn("alive");
        var servlet = new SoapServlet(beans, mock(OscarUsernameTokenValidator.class),
                new SoapRequestGuardInInterceptor(512));
        Tomcat.addServlet(context, "soap", servlet).setLoadOnStartup(1);
        context.addServletMappingDecoded("/ws/SystemInfoService", "soap");
        tomcat.start();
        port = tomcat.getConnector().getLocalPort();
    }

    @AfterAll
    static void stopServer() throws Exception {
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
        Path spillDir = SoapAttachmentSpillDirectory.resolveOrCreate().toPath();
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
        assertThat(response.body()).contains("<return>alive</return>");
    }

    @ParameterizedTest
    @ValueSource(strings = {"http://www.w3.org/2003/05/soap-envelope", "urn:unknown"})
    void shouldReportVersionMismatch_onlyForSoap11MediaTypes(String namespace) throws Exception {
        byte[] body = soapEnvelope("version").replace("http://schemas.xmlsoap.org/soap/envelope/", namespace)
                .getBytes(StandardCharsets.UTF_8);
        var response = post("text/xml", null, body);
        assertThat(response.statusCode()).isEqualTo(500);
        assertThat(response.body()).contains(">soap:VersionMismatch</faultcode>");
        assertThat(post("application/soap+xml", null, body).statusCode()).isEqualTo(415);
    }

    @ParameterizedTest
    @ValueSource(strings = {"text/xml", "text/xml; charset=UTF-8"})
    void shouldReadAnXmlDeclaration_afterAUtf8ByteOrderMark(String contentType) throws Exception {
        String xml = "\uFEFF<?xml version=\"1.0\" encoding=\"UTF-8\"?>" + soapEnvelope("utf8");
        var response = post(contentType, null, xml.getBytes(StandardCharsets.UTF_8));
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).contains("<return>alive</return>");
    }

    @ParameterizedTest
    @ValueSource(strings = {"UTF-16", "UTF-16LE", "UTF-16BE", "UTF_16LE", "UTF_16BE",
            "UnicodeLittleUnmarked", "UnicodeBigUnmarked"})
    void shouldPreserveByteOrder_whenReadingLegacyUtf16Requests(String charset) throws Exception {
        // The generic UTF-16 encoder writes its own BOM. Legacy senders also include one
        // when the HTTP header explicitly names the byte order.
        Charset encoding = Charset.forName(charset);
        String mark = StandardCharsets.UTF_16.equals(encoding) ? "" : "\uFEFF";
        String xml = mark + "<?xml version=\"1.0\" encoding=\"" + encoding.name() + "\"?>" + soapEnvelope("legacy");
        var response = post("text/xml; charset=" + charset, null, xml.getBytes(encoding));
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).contains("<return>alive</return>");
    }

    @Test
    @DisplayName("should reject oversized fixed-length SOAP POST with HTTP 413 over live HTTP")
    void shouldRejectOversizedFixedLengthSoap_withHttp413OverHttp() throws Exception {
        byte[] oversized = soapEnvelope("X".repeat(600)).getBytes(StandardCharsets.UTF_8);

        HttpResponse<String> response = postTo("/carlos/ws/SystemInfoService", "text/xml; charset=UTF-8", null, oversized, false);

        assertThat(response.statusCode()).isEqualTo(413);
    }

    @Test
    @DisplayName("should reject oversized chunked SOAP POST with HTTP 413 over live HTTP")
    void shouldRejectOversizedChunkedSoap_withHttp413OverHttp() throws Exception {
        byte[] oversized = soapEnvelope("Y".repeat(600)).getBytes(StandardCharsets.UTF_8);

        HttpResponse<String> response = postTo("/carlos/ws/SystemInfoService", "text/xml; charset=UTF-8", null, oversized, true);

        assertThat(response.statusCode()).isEqualTo(413);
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

        var engine = new WSSecurityEngine();
        engine.setWssConfig(SoapAuthentication.buildRestrictedWssConfig(true));
        RequestData data = new RequestData();
        data.setWssConfig(engine.getWssConfig());

        // None of the disabled SAML/Signature/EncryptedKey/BST processors run (which would throw
        // crypto/SAML parsing failures on malformed tokens); zero security results are produced.
        WSHandlerResult result = engine.processSecurityHeader(securityHeader, data);
        assertThat(result.getResults()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldPreserveOutboundMtomSettings_whenTheInboundGuardRejectsMultipart(
            boolean mtom, @org.junit.jupiter.api.io.TempDir Path directory) throws Exception {
        var formats = EbsHttpsTestFixture.uploadFormats(directory, mtom,
                () -> assertThat(post("multipart/related", null, new byte[1]).statusCode()).isEqualTo(415));
        assertThat(formats).containsExactly(mtom, mtom);
    }

    private static HttpResponse<String> post(String contentType, String contentEncoding, byte[] body) throws Exception {
        return postTo("/carlos/ws/SystemInfoService", contentType, contentEncoding, body, false);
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
            return client.send(req.build(), HttpResponse.BodyHandlers.ofString());
        }
    }

    private static String soapEnvelope(String value) {
        return "<soap:Envelope xmlns:soap=\"http://schemas.xmlsoap.org/soap/envelope/\""
                + " xmlns:h=\"http://ws.oscarehr.org/\"><soap:Body>"
                + "<!--" + value + "--><h:isAlive/>"
                + "</soap:Body></soap:Envelope>";
    }
}
