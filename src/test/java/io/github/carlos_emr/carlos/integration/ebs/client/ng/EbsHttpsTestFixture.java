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
package io.github.carlos_emr.carlos.integration.ebs.client.ng;

import ca.ontario.health.edt.EDTDelegate;
import ca.ontario.health.edt.UploadData;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigInteger;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.cert.X509Certificate;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import javax.crypto.KeyGenerator;
import javax.net.ssl.KeyManager;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.security.auth.callback.Callback;
import javax.security.auth.callback.CallbackHandler;
import javax.security.auth.callback.UnsupportedCallbackException;
import javax.xml.XMLConstants;
import javax.xml.namespace.QName;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsExchange;
import com.sun.net.httpserver.HttpsParameters;
import com.sun.net.httpserver.HttpsServer;
import jakarta.mail.internet.MimeMultipart;
import jakarta.mail.util.ByteArrayDataSource;
import jakarta.xml.bind.JAXBContext;
import org.apache.wss4j.common.WSEncryptionPart;
import org.apache.wss4j.common.crypto.Merlin;
import org.apache.wss4j.common.ext.Attachment;
import org.apache.wss4j.common.ext.AttachmentRequestCallback;
import org.apache.wss4j.common.ext.AttachmentResultCallback;
import org.apache.wss4j.common.ext.WSPasswordCallback;
import org.apache.wss4j.dom.WSConstants;
import org.apache.wss4j.dom.WSDataRef;
import org.apache.wss4j.dom.engine.WSSConfig;
import org.apache.wss4j.dom.engine.WSSecurityEngine;
import org.apache.wss4j.dom.engine.WSSecurityEngineResult;
import org.apache.wss4j.dom.handler.RequestData;
import org.apache.wss4j.dom.message.WSSecEncrypt;
import org.apache.wss4j.dom.message.WSSecHeader;
import org.apache.wss4j.dom.message.WSSecSignature;
import org.apache.wss4j.dom.message.WSSecTimestamp;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x509.BasicConstraints;
import org.bouncycastle.asn1.x509.Extension;
import org.bouncycastle.asn1.x509.GeneralName;
import org.bouncycastle.asn1.x509.GeneralNames;
import org.bouncycastle.asn1.x509.KeyUsage;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

/** Independent loopback SOAP peer: real WSS4J verification, signing, encryption and MIME. */
public final class EbsHttpsTestFixture implements AutoCloseable {
    static final String SOAP = "http://schemas.xmlsoap.org/soap/envelope/";
    static final String EBS = "http://ebs.health.ontario.ca/";
    static final String IDP = "http://idp.ebs.health.ontario.ca/";
    static final String PASSWORD = "synthetic-keystore-password";
    static final String TOKEN_PASSWORD = "synthetic-token-password";
    static final String AUDIT = "00000000-0000-4000-8000-000000000001";
    static final String ATTACHMENT_ID = "synthetic-download";
    static final byte[] PAYLOAD = new byte[32 * 1024];
    static final byte[] SECOND_PAYLOAD = "second synthetic attachment\n".repeat(128).getBytes(StandardCharsets.UTF_8);
    static {
        for (int i = 0; i < PAYLOAD.length; i++) {
            PAYLOAD[i] = (byte) (i * 31 + 7);
        }
    }

    enum Mode { NORMAL, DUPLICATE_HEADER, COMPLETE_SIGNATURE, SIGNED_ONLY, MULTIPLE_DOWNLOAD_FILES, UNSIGNED, TAMPERED_SIGNATURE, UNTRUSTED_SIGNER, EXPIRED,
        STALLED_HEADERS, STALLED_BODY, PROGRESSING_BODY, TRUNCATED, TAMPERED_ATTACHMENT, UNQUOTED_START, MISSING_START_INFO,
        EMPTY_HTTP_PARAMETER, DUPLICATE_ATTACHMENT,
        SOAP_FAULT, ENCRYPTED_SOAP_FAULT, DECLARED_FAULT, DROP_REPLY }

    record Keys(Path clientProperties, KeyManager[] clientIdentity, TrustManager[] trust,
                SSLContext tlsServer, Merlin serverCrypto, Merlin rogueCrypto) { }
    record Request(String operation, boolean multipart, List<byte[]> attachments, Set<QName> signedParts,
                   String inlineContent) { }
    record GatewayReply(int status, String type, String body) { }
    record ReplyHeader(boolean mandatory, String actor) { }
    private record Wire(byte[] bytes, String contentType, boolean encryptedAttachment) { }
    private record Identity(KeyPair pair, X509Certificate certificate) { }

    private final Keys keys;
    private final HttpsServer server;
    private final ExecutorService workers = Executors.newFixedThreadPool(4);
    private final JAXBContext binding;
    private final ConcurrentLinkedQueue<Throwable> failures = new ConcurrentLinkedQueue<>();
    final ConcurrentLinkedQueue<Request> requests = new ConcurrentLinkedQueue<>();
    final AtomicInteger activeRequests = new AtomicInteger();
    volatile Mode mode = Mode.NORMAL;
    volatile GatewayReply gatewayReply;
    volatile ReplyHeader replyHeader;
    volatile String firstAttachmentId = ATTACHMENT_ID;
    volatile boolean prependUtf8Bom;
    volatile boolean signAttachmentWithDisposition;
    volatile boolean sentEncryptedAttachment;
    volatile String negotiatedProtocol;

    EbsHttpsTestFixture(Keys keys, boolean requireClientIdentity) throws Exception {
        this.keys = keys;
        binding = JAXBContext.newInstance(ca.ontario.health.edt.ObjectFactory.class,
                ca.ontario.health.hcv.ObjectFactory.class, ca.ontario.health.ebs.ObjectFactory.class);
        server = HttpsServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setHttpsConfigurator(new HttpsConfigurator(keys.tlsServer()) {
            @Override public void configure(HttpsParameters parameters) {
                SSLParameters ssl = getSSLContext().getDefaultSSLParameters();
                ssl.setNeedClientAuth(requireClientIdentity);
                parameters.setSSLParameters(ssl);
            }
        });
        server.setExecutor(workers);
        server.createContext("/", this::handle);
        server.start();
    }

    String address() { return "https://localhost:" + server.getAddress().getPort(); }
    Keys keys() { return keys; }

    void assertHealthy() {
        if (!failures.isEmpty()) {
            throw new AssertionError("Synthetic EBS peer failed", failures.peek());
        }
    }

    private void handle(HttpExchange exchange) throws IOException {
        activeRequests.incrementAndGet();
        boolean writing = false;
        try (exchange) {
            if (exchange.getRequestURI().getPath().equals("/control")) {
                byte[] body = "control-ok".getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "text/plain; charset=UTF-8");
                writing = true;
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
                return;
            }
            Mode responseMode = mode;
            byte[] input = exchange.getRequestBody().readNBytes(2 * 1024 * 1024 + 1);
            if (input.length > 2 * 1024 * 1024) {
                throw new IOException("Synthetic EBS request exceeds fixture limit");
            }
            String contentType = exchange.getRequestHeaders().getFirst("Content-Type");
            negotiatedProtocol = ((HttpsExchange) exchange).getSSLSession().getProtocol();
            if (!"POST".equals(exchange.getRequestMethod())
                    || !"\"\"".equals(exchange.getRequestHeaders().getFirst("SOAPAction"))) {
                throw new IOException("Expected SOAP 1.1 POST with the empty action declared in both Ontario WSDLs");
            }
            Request request = verifyRequest(input, contentType);
            requests.add(request);
            var gateway = gatewayReply;
            if (gateway != null) {
                var bytes = gateway.body().getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", gateway.type());
                exchange.sendResponseHeaders(gateway.status(), bytes.length);
                exchange.getResponseBody().write(bytes);
                return;
            }
            // The peer accepted the complete request but disconnected before sending any headers.
            if (responseMode == Mode.DROP_REPLY) return;
            Wire reply = response(request.operation(), responseMode);
            sentEncryptedAttachment = reply.encryptedAttachment();
            writing = true;
            if (responseMode == Mode.STALLED_HEADERS) {
                pause(1500);
            }
            String responseType = reply.contentType();
            if (responseMode == Mode.EMPTY_HTTP_PARAMETER) {
                // RFC 9110 section 5.6.6 permits empty parameter slots in the HTTP field.
                responseType = responseType.replaceFirst(";", ";;");
            }
            exchange.getResponseHeaders().set("Content-Type", responseType);
            exchange.sendResponseHeaders(isSoapFault(responseMode) ? 500 : 200, reply.bytes().length);
            if (responseMode == Mode.TRUNCATED) {
                exchange.getResponseBody().write(reply.bytes(), 0, reply.bytes().length / 2);
            } else if (responseMode == Mode.STALLED_BODY) {
                int first = Math.min(4096, reply.bytes().length - 1);
                exchange.getResponseBody().write(reply.bytes(), 0, first);
                exchange.getResponseBody().flush();
                pause(1500);
                exchange.getResponseBody().write(reply.bytes(), first, reply.bytes().length - first);
            } else if (responseMode == Mode.PROGRESSING_BODY) {
                for (int offset = 0; offset < reply.bytes().length; offset += 4096) {
                    exchange.getResponseBody().write(reply.bytes(), offset, Math.min(4096, reply.bytes().length - offset));
                    exchange.getResponseBody().flush();
                    pause(250);
                }
            } else {
                exchange.getResponseBody().write(reply.bytes());
            }
        } catch (Exception e) {
            // Timeouts/truncation deliberately close a live response; do not hide peer setup errors.
            if (!writing) failures.add(e);
        } finally {
            activeRequests.decrementAndGet();
        }
    }

    private Request verifyRequest(byte[] input, String contentType) throws Exception {
        boolean multipart = contentType != null && contentType.startsWith("multipart/");
        Map<String, byte[]> binaries = new LinkedHashMap<>();
        Map<String, Attachment> attachments = new LinkedHashMap<>();
        byte[] envelope = input;
        if (multipart) {
            var media = new jakarta.activation.MimeType(contentType);
            if (!"multipart/related".equals(media.getBaseType())
                    || !"application/xop+xml".equals(media.getParameter("type"))
                    || !"text/xml".equals(media.getParameter("start-info"))) {
                throw new IOException("Expected an MTOM SOAP 1.1 request");
            }
            MimeMultipart mime = new MimeMultipart(new ByteArrayDataSource(input, contentType));
            if (!mime.getBodyPart(0).isMimeType("application/xop+xml")) {
                throw new IOException("Expected the first part to be the XOP root");
            }
            for (int i = 0; i < mime.getCount(); i++) {
                String[] encodings = mime.getBodyPart(i).getHeader("Content-Transfer-Encoding");
                if (encodings == null || encodings.length != 1 || !"binary".equalsIgnoreCase(encodings[0])) {
                    throw new IOException("Expected binary transfer encoding on MTOM part " + i);
                }
            }
            envelope = mime.getBodyPart(0).getInputStream().readAllBytes();
            for (int i = 1; i < mime.getCount(); i++) {
                var part = mime.getBodyPart(i);
                byte[] data = part.getInputStream().readAllBytes();
                Attachment attachment = new Attachment();
                String id = part.getHeader("Content-ID")[0].replace("<", "").replace(">", "");
                if (binaries.putIfAbsent(id, data) != null) throw new IOException("Duplicate attachment ID");
                attachment.setId(id);
                attachment.setMimeType(part.getContentType());
                attachment.setSourceStream(new ByteArrayInputStream(data));
                attachments.put(id, attachment);
            }
        }
        Document document = parse(envelope);
        var security = (Element) document.getElementsByTagNameNS(WSConstants.WSSE_NS, "Security").item(0);
        if (security == null || !"1".equals(security.getAttributeNS(SOAP, "mustUnderstand"))) {
            throw new IOException("Missing mandatory Ontario Security header");
        }
        Instant created = Instant.parse(text(document, WSConstants.WSU_NS, "Created"));
        Instant expires = Instant.parse(text(document, WSConstants.WSU_NS, "Expires"));
        if (!created.plusSeconds(600).equals(expires)) throw new IOException("Expected 10-minute EBS timestamp");
        RequestData data = new RequestData();
        data.setSigVerCrypto(keys.serverCrypto());
        data.setDecCrypto(keys.serverCrypto());
        data.setExpandXopInclude(false);
        data.setAttachmentCallbackHandler(new Attachments(attachments));
        data.setCallbackHandler(callbacks -> {
            for (Callback callback : callbacks) {
                WSPasswordCallback password = (WSPasswordCallback) callback;
                password.setPassword(password.getUsage() == WSPasswordCallback.USERNAME_TOKEN
                        ? TOKEN_PASSWORD : PASSWORD);
            }
        });
        var verified = new WSSecurityEngine().processSecurityHeader(document, data).getResults();
        Set<QName> signed = new java.util.HashSet<>();
        boolean username = false;
        for (var result : verified) {
            if (Integer.valueOf(WSConstants.UT).equals(result.get(WSSecurityEngineResult.TAG_ACTION))) {
                username = true;
            }
            if (Integer.valueOf(WSConstants.SIGN).equals(result.get(WSSecurityEngineResult.TAG_ACTION))
                    && result.get(WSSecurityEngineResult.TAG_DATA_REF_URIS) instanceof List<?> refs) {
                for (Object ref : refs) signed.add(((WSDataRef) ref).getName());
            }
        }
        Set<QName> required = Set.of(new QName(SOAP, "Body"), new QName(WSConstants.WSU_NS, "Timestamp"),
                new QName(WSConstants.WSSE_NS, "UsernameToken"), new QName(EBS, "EBS"), new QName(IDP, "IDP"));
        if (!username || !signed.containsAll(required)) {
            throw new IOException("Synthetic EBS request is not authenticated and signed as required");
        }
        if (!"fixture-conformance".equals(text(document, "", "SoftwareConformanceKey"))
                || !"fixture-audit".equals(text(document, "", "AuditId"))
                || !"TEST0001".equals(text(document, "", "ServiceUserMUID"))) {
            throw new IOException("Synthetic EBS/IDP headers do not match the fixture contract");
        }
        Element body = (Element) document.getElementsByTagNameNS(SOAP, "Body").item(0);
        Element operation = null;
        for (var node = body.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (node instanceof Element element) { operation = element; break; }
        }
        if (operation == null) throw new IOException("Synthetic EBS request has no operation");
        EbsFixtureContracts.validateRequest(operation, new LinkedHashMap<>(binaries));
        return new Request(operation.getLocalName(), multipart, List.copyOf(binaries.values()), Set.copyOf(signed),
                text(document, "", "content"));
    }

    private Wire response(String operation, Mode responseMode) throws Exception {
        Document doc = parse(("<s:Envelope xmlns:s='" + SOAP + "'><s:Header/><s:Body/></s:Envelope>")
                .getBytes(StandardCharsets.UTF_8));
        var header = replyHeader;
        if (header != null) {
            var notice = doc.createElementNS("urn:synthetic:business", "fixture:Notice");
            notice.setAttributeNS(XMLConstants.XMLNS_ATTRIBUTE_NS_URI, "xmlns:fixture", "urn:synthetic:business");
            notice.setAttributeNS(SOAP, "s:mustUnderstand", header.mandatory() ? "1" : "0");
            if (header.actor() != null) notice.setAttributeNS(SOAP, "s:actor", header.actor());
            doc.getElementsByTagNameNS(SOAP, "Header").item(0).appendChild(notice);
        }
        Element body = (Element) doc.getElementsByTagNameNS(SOAP, "Body").item(0);
        Map<String, Attachment> attachments = new LinkedHashMap<>();
        boolean includeDisposition = signAttachmentWithDisposition;
        boolean completeSignature = responseMode == Mode.COMPLETE_SIGNATURE || includeDisposition;
        String disposition = "attachment; filename=synthetic.bin";
        List<byte[]> payloads = responseMode == Mode.MULTIPLE_DOWNLOAD_FILES
                ? List.of(PAYLOAD, SECOND_PAYLOAD) : List.of(PAYLOAD);
        if (isSoapFault(responseMode)) {
            Element fault = doc.createElementNS(SOAP, "s:Fault");
            Element code = doc.createElementNS(null, "faultcode"); code.setTextContent("s:Server");
            Element description = doc.createElementNS(null, "faultstring"); description.setTextContent("synthetic service fault");
            fault.appendChild(code); fault.appendChild(description); body.appendChild(fault);
            if (responseMode == Mode.DECLARED_FAULT) {
                EbsFixtureContracts.declaredFault(binding, fault, operation);
            }
        } else {
            EbsFixtureContracts.respond(binding, body, operation, payloads);
        }
        if (operation.equals("download")) {
            for (int i = 0; i < payloads.size(); i++) {
                Element content;
                if (isSoapFault(responseMode)) {
                    Element fault = (Element) doc.getElementsByTagNameNS(SOAP, "Fault").item(0);
                    Element detail = doc.createElementNS(null, "detail");
                    content = doc.createElementNS("urn:synthetic:fault", "fixture:content");
                    content.setAttributeNS(XMLConstants.XMLNS_ATTRIBUTE_NS_URI, "xmlns:fixture", "urn:synthetic:fault");
                    detail.appendChild(content); fault.appendChild(detail);
                } else {
                    content = (Element) doc.getElementsByTagName("content").item(i);
                }
                String attachmentId = i == 0 ? firstAttachmentId : ATTACHMENT_ID + "-" + (i + 1);
                content.setTextContent("");
                Element xop = doc.createElementNS("http://www.w3.org/2004/08/xop/include", "xop:Include");
                xop.setAttributeNS(XMLConstants.XMLNS_ATTRIBUTE_NS_URI, "xmlns:xop",
                        "http://www.w3.org/2004/08/xop/include");
                xop.setAttribute("href", "cid:" + attachmentId); content.appendChild(xop);
                Attachment attachment = new Attachment(); attachment.setId(attachmentId);
                attachment.setMimeType("application/octet-stream");
                attachment.addHeaders(Map.of("Content-ID", "<" + attachmentId + ">",
                        "Content-Type", attachment.getMimeType()));
                if (includeDisposition) attachment.addHeader("Content-Disposition", disposition);
                attachment.setSourceStream(new ByteArrayInputStream(payloads.get(i)));
                attachments.put(attachmentId, attachment);
            }
        }
        if (responseMode != Mode.UNSIGNED) {
            WSSecHeader security = new WSSecHeader(doc); security.insertSecurityHeader();
            WSSecTimestamp timestamp = new WSSecTimestamp(security);
            if (responseMode == Mode.EXPIRED) timestamp.setWsTimeSource(() -> Instant.now().minusSeconds(900));
            timestamp.build();
            Attachments callback = new Attachments(attachments);
            WSSecSignature signature = new WSSecSignature(security);
            signature.setUserInfo(responseMode == Mode.UNTRUSTED_SIGNER ? "rogue" : "server", PASSWORD);
            signature.setKeyIdentifierType(WSConstants.BST_DIRECT_REFERENCE);
            signature.getParts().add(new WSEncryptionPart("Body", SOAP, "Element"));
            signature.getParts().add(new WSEncryptionPart("Timestamp", WSConstants.WSU_NS, "Element"));
            if (!attachments.isEmpty()) {
                signature.getParts().add(new WSEncryptionPart("cid:Attachments", completeSignature ? "Element" : "Content"));
                signature.setAttachmentCallbackHandler(callback);
            }
            signature.build(responseMode == Mode.UNTRUSTED_SIGNER ? keys.rogueCrypto() : keys.serverCrypto());
            if (responseMode != Mode.SOAP_FAULT && responseMode != Mode.SIGNED_ONLY) {
                WSSecEncrypt encrypt = new WSSecEncrypt(security); encrypt.setUserInfo("client");
                encrypt.setKeyIdentifierType(WSConstants.BST_DIRECT_REFERENCE);
                encrypt.setKeyEncAlgo(WSConstants.KEYTRANSPORT_RSA15);
                encrypt.setSymmetricEncAlgorithm(WSConstants.AES_128);
                encrypt.getParts().add(new WSEncryptionPart("Body", SOAP, "Content"));
                if (!attachments.isEmpty()) {
                    encrypt.getParts().add(new WSEncryptionPart("cid:Attachments", "Content"));
                    encrypt.setAttachmentCallbackHandler(callback);
                }
                KeyGenerator generator = KeyGenerator.getInstance("AES"); generator.init(128);
                encrypt.build(keys.serverCrypto(), generator.generateKey());
            }
            if (responseMode == Mode.TAMPERED_SIGNATURE) {
                Element digest = (Element) doc.getElementsByTagNameNS(WSConstants.SIG_NS, "DigestValue").item(0);
                String original = digest.getTextContent();
                digest.setTextContent((original.startsWith("A") ? "B" : "A") + original.substring(1));
            }
        }
        if (responseMode == Mode.DUPLICATE_HEADER) {
            doc.getDocumentElement().insertBefore(doc.createElementNS(SOAP, "s:Header"), body);
        }
        byte[] envelope = serialize(doc, prependUtf8Bom);
        if (attachments.isEmpty()) return new Wire(envelope, "text/xml; charset=UTF-8", false);
        ByteArrayOutputStream wire = new ByteArrayOutputStream();
        String boundary = "carlos-synthetic-ebs";
        write(wire, "--" + boundary + "\r\nContent-Type: application/xop+xml; charset=UTF-8; type=\"text/xml\""
                + "\r\nContent-ID: <root>\r\nContent-Transfer-Encoding: binary\r\n\r\n");
        wire.write(envelope);
        boolean encrypted = false;
        int ordinal = 0;
        for (Attachment attachment : attachments.values()) {
            byte[] bytes = attachment.getSourceStream().readAllBytes();
            encrypted |= !Arrays.equals(bytes, payloads.get(ordinal++));
            if (responseMode == Mode.TAMPERED_ATTACHMENT) bytes[bytes.length / 2] ^= 1;
            String part = "\r\n--" + boundary + "\r\nContent-Type: " + attachment.getMimeType()
                    + (includeDisposition ? "\r\nContent-Disposition: " + disposition : "")
                    + "\r\nContent-ID: <" + attachment.getId() + ">\r\nContent-Transfer-Encoding: binary\r\n\r\n";
            write(wire, part);
            wire.write(bytes);
            if (responseMode == Mode.DUPLICATE_ATTACHMENT) {
                write(wire, part);
                wire.write(bytes);
            }
        }
        write(wire, "\r\n--" + boundary + "--\r\n");
        String start = responseMode == Mode.UNQUOTED_START || responseMode == Mode.DUPLICATE_ATTACHMENT
                ? "soap-root@carlos" : "\"<root>\"";
        String startInfo = responseMode == Mode.MISSING_START_INFO ? "" : "; start-info=\"text/xml\"";
        return new Wire(wire.toByteArray(), "multipart/related; boundary=\"" + boundary
                + "\"; type=\"application/xop+xml\"; start=" + start + startInfo, encrypted);
    }

    private static boolean isSoapFault(Mode mode) {
        return mode == Mode.SOAP_FAULT || mode == Mode.ENCRYPTED_SOAP_FAULT || mode == Mode.DECLARED_FAULT;
    }

    private static final class Attachments implements CallbackHandler {
        private final Map<String, Attachment> attachments;
        Attachments(Map<String, Attachment> attachments) { this.attachments = attachments; }
        @Override public void handle(Callback[] callbacks) throws UnsupportedCallbackException {
            for (Callback callback : callbacks) {
                if (callback instanceof AttachmentRequestCallback request) {
                    String id = request.getAttachmentId();
                    request.setAttachments(id == null || id.equals("Attachments")
                            ? new ArrayList<>(attachments.values())
                            : attachments.containsKey(id) ? List.of(attachments.get(id)) : List.of());
                } else if (callback instanceof AttachmentResultCallback result) {
                    attachments.put(result.getAttachmentId(), result.getAttachment());
                } else throw new UnsupportedCallbackException(callback);
            }
        }
    }

    static EdtClientBuilderConfig configuration(EbsHttpsTestFixture peer) {
        var config = new EdtClientBuilderConfig();
        config.setServiceUrl(peer.address() + "/ebs");
        config.setConformanceKey("fixture-conformance");
        config.setAuditId("fixture-audit");
        config.setServiceId("TEST0001");
        config.setKeystoreUser("client");
        config.setKeystorePassword(PASSWORD);
        config.setUserNameTokenUser("synthetic-user");
        config.setUserNameTokenPassword(TOKEN_PASSWORD);
        return config;
    }

    /**
     * Observes two signed uploads from the same client, one before and one after an inbound SOAP call.
     *
     * @param directory {@link Path} to an existing, writable test directory for the synthetic keystore
     *                  and client properties
     * @param mtom {@code boolean} enabling MTOM on the client for both uploads
     * @param inbound {@code Callable<?>} invoked once between uploads, with its result ignored
     * @return {@code List<Boolean>} with the multipart flags in request order, first before the
     *         callback and then after it. Each flag is true for a multipart upload.
     * @throws Exception if fixture setup, either upload, the callback or cleanup fails
     */
    public static List<Boolean> uploadFormats(Path directory, boolean mtom,
                                               java.util.concurrent.Callable<?> inbound) throws Exception {
        var keys = createKeys(directory);
        try (var peer = new EbsHttpsTestFixture(keys, true)) {
            var config = configuration(peer);
            config.setMtomEnabled(mtom);
            var builder = new EdtClientBuilder(config);
            builder.setClientKeystoreFilename(keys.clientProperties().toUri().toString());
            var tls = SSLContext.getInstance("TLS");
            tls.init(keys.clientIdentity(), keys.trust(), null);
            var edt = builder.build(EDTDelegate.class);
            try (var client = (EbsSoapClient<?>) edt) {
                client.getRequestContext().put(EbsSoapClient.SSL_SOCKET_FACTORY, tls.getSocketFactory());
                var upload = new UploadData();
                upload.setContent(PAYLOAD);
                upload.setDescription("synthetic");
                upload.setResourceType("fixture");
                edt.upload(List.of(upload));
                inbound.call();
                edt.upload(List.of(upload));
                peer.assertHealthy();
                return peer.requests.stream().map(Request::multipart).toList();
            }
        }
    }

    static Keys createKeys(Path directory) throws Exception {
        WSSConfig.init();
        Identity client = identity("synthetic-client", false), server = identity("localhost", true);
        Identity rogue = identity("synthetic-untrusted", false);
        KeyStore clientStore = store("client", client, "server", server);
        KeyStore serverStore = store("server", server, "client", client);
        KeyStore rogueStore = store("rogue", rogue, "client", client);
        Path clientPath = directory.resolve("client.p12");
        try (var output = Files.newOutputStream(clientPath)) { clientStore.store(output, PASSWORD.toCharArray()); }
        Properties properties = new Properties();
        properties.setProperty("org.apache.wss4j.crypto.provider", Merlin.class.getName());
        String prefix = "org.apache.wss4j.crypto.merlin.";
        for (String part : List.of("keystore", "truststore")) {
            properties.setProperty(prefix + part + ".type", "PKCS12");
            properties.setProperty(prefix + part + ".password", PASSWORD);
            properties.setProperty(prefix + part + ".file", clientPath.toUri().toString());
        }
        Path props = directory.resolve("client.properties");
        try (var output = Files.newOutputStream(props)) { properties.store(output, "Synthetic test keys only"); }
        TrustManagerFactory trust = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        trust.init(clientStore);
        SSLContext tls = SSLContext.getInstance("TLS");
        TrustManagerFactory serverTrust = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        serverTrust.init(serverStore);
        tls.init(keyManagers(serverStore), serverTrust.getTrustManagers(), null);
        Merlin serverCrypto = new Merlin(); serverCrypto.setKeyStore(serverStore); serverCrypto.setTrustStore(serverStore);
        Merlin rogueCrypto = new Merlin(); rogueCrypto.setKeyStore(rogueStore); rogueCrypto.setTrustStore(rogueStore);
        return new Keys(props, keyManagers(clientStore), trust.getTrustManagers(), tls, serverCrypto, rogueCrypto);
    }

    private static Identity identity(String name, boolean localhost) throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA"); generator.initialize(2048);
        KeyPair pair = generator.generateKeyPair(); Instant now = Instant.now();
        X500Name subject = new X500Name("CN=" + name);
        var builder = new JcaX509v3CertificateBuilder(subject, new BigInteger(80, new java.security.SecureRandom()),
                Date.from(now.minusSeconds(60)), Date.from(now.plusSeconds(86400)), subject, pair.getPublic());
        builder.addExtension(Extension.basicConstraints, true, new BasicConstraints(false));
        builder.addExtension(Extension.keyUsage, true, new KeyUsage(KeyUsage.digitalSignature | KeyUsage.keyEncipherment));
        if (localhost) builder.addExtension(Extension.subjectAlternativeName, false,
                new GeneralNames(new GeneralName(GeneralName.dNSName, "localhost")));
        X509Certificate certificate = new JcaX509CertificateConverter().getCertificate(
                builder.build(new JcaContentSignerBuilder("SHA256withRSA").build(pair.getPrivate())));
        return new Identity(pair, certificate);
    }

    private static KeyStore store(String alias, Identity owner, String peerAlias, Identity peer) throws Exception {
        KeyStore store = KeyStore.getInstance("PKCS12"); store.load(null, null);
        store.setKeyEntry(alias, owner.pair().getPrivate(), PASSWORD.toCharArray(),
                new java.security.cert.Certificate[]{owner.certificate()});
        store.setCertificateEntry(peerAlias, peer.certificate()); return store;
    }

    private static KeyManager[] keyManagers(KeyStore store) throws Exception {
        KeyManagerFactory factory = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        factory.init(store, PASSWORD.toCharArray()); return factory.getKeyManagers();
    }

    static Document parse(byte[] bytes) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newDefaultInstance();
        factory.setNamespaceAware(true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        return factory.newDocumentBuilder().parse(new ByteArrayInputStream(bytes));
    }

    private static byte[] serialize(Document doc, boolean prependUtf8Bom) throws Exception {
        TransformerFactory factory = TransformerFactory.newDefaultInstance();
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_STYLESHEET, "");
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        if (prependUtf8Bom) write(output, "\uFEFF");
        factory.newTransformer().transform(new DOMSource(doc), new StreamResult(output)); return output.toByteArray();
    }

    private static String text(Document doc, String namespace, String name) {
        var node = doc.getElementsByTagNameNS(namespace, name).item(0);
        return node == null ? null : node.getTextContent();
    }

    private static void write(ByteArrayOutputStream output, String text) throws IOException {
        output.write(text.getBytes(StandardCharsets.UTF_8));
    }

    /** Deliberate wire delay: exercise idle timeouts and responses that keep making progress. */
    @SuppressWarnings("java:S2925") // A simulated slow peer must delay actual network bytes.
    private static void pause(long milliseconds) throws InterruptedException {
        Thread.sleep(milliseconds);
    }

    @Override public void close() {
        server.stop(0); workers.shutdownNow();
    }
}
