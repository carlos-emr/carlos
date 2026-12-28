/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.integration.ebs.client.ng;

import com.google.common.io.Closer;
import com.sun.xml.stream.buffer.MutableXMLStreamBuffer;
import com.sun.xml.stream.buffer.stax.StreamWriterBufferCreator;
import com.sun.xml.ws.api.message.Message;
import com.sun.xml.ws.api.message.Messages;
import com.sun.xml.ws.api.message.Packet;
import com.sun.xml.ws.api.model.wsdl.WSDLService;
import com.sun.xml.ws.api.pipe.Codec;
import com.sun.xml.ws.api.pipe.ContentType;
import com.sun.xml.ws.api.server.ContainerResolver;
import com.sun.xml.ws.client.WSServiceDelegate;
import com.sun.xml.ws.developer.JAXWSProperties;
import com.sun.xml.ws.message.saaj.SAAJMessage;
import io.github.carlos_emr.carlos.integration.MetroHttpsTransport;
import io.github.carlos_emr.carlos.utility.xml.SoapMediaType;
import io.github.carlos_emr.carlos.utility.xml.XmlWriterSupport;
import jakarta.xml.soap.MessageFactory;
import jakarta.xml.soap.MimeHeaders;
import jakarta.xml.soap.SOAPException;
import jakarta.xml.soap.SOAPFactory;
import jakarta.xml.soap.SOAPMessage;
import jakarta.xml.ws.BindingProvider;
import jakarta.xml.ws.Service;
import jakarta.xml.ws.WebServiceException;
import jakarta.xml.ws.handler.MessageContext;
import jakarta.xml.ws.handler.soap.SOAPHandler;
import jakarta.xml.ws.handler.soap.SOAPMessageContext;
import jakarta.xml.ws.soap.MTOMFeature;
import jakarta.xml.ws.soap.SOAPFaultException;
import org.apache.wss4j.common.WSEncryptionPart;
import org.apache.wss4j.common.crypto.Crypto;
import org.apache.wss4j.common.ext.Attachment;
import org.apache.wss4j.common.ext.AttachmentRequestCallback;
import org.apache.wss4j.common.ext.AttachmentResultCallback;
import org.apache.wss4j.common.ext.WSSecurityException;
import org.apache.wss4j.dom.WSConstants;
import org.apache.wss4j.dom.WSDataRef;
import org.apache.wss4j.dom.engine.WSSecurityEngine;
import org.apache.wss4j.dom.engine.WSSecurityEngineResult;
import org.apache.wss4j.dom.handler.RequestData;
import org.apache.wss4j.dom.message.WSSecHeader;
import org.apache.wss4j.dom.message.WSSecSignature;
import org.apache.wss4j.dom.message.WSSecTimestamp;
import org.apache.wss4j.dom.message.WSSecUsernameToken;
import org.jvnet.staxex.Base64Data;
import org.w3c.dom.Element;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLSocketFactory;
import javax.security.auth.callback.UnsupportedCallbackException;
import javax.xml.XMLConstants;
import javax.xml.namespace.QName;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import javax.xml.transform.dom.DOMSource;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.URL;
import java.net.URLDecoder;
import java.nio.channels.Channels;
import java.nio.channels.ReadableByteChannel;
import java.nio.channels.WritableByteChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/** The generated Ontario ports share an endpoint-scoped transport and WSS4J policy. */
final class MetroEbsClientBuilder {
    private static final String SOAP = "http://schemas.xmlsoap.org/soap/envelope/";
    private static final String EBS = "http://ebs.health.ontario.ca/";
    private static final String IDP = "http://idp.ebs.health.ontario.ca/";
    private static final String XOP = "http://www.w3.org/2004/08/xop/include";
    private static final String VERIFIED = MetroEbsClientBuilder.class.getName() + ".verified";
    private static final int MAX_ATTACHMENTS = 20;
    // Only the two packaged WSDLs are shared. Metro evaluates their policies when parsing them.
    private static final Map<QName, WSDLService> CONTRACTS = new ConcurrentHashMap<>();
    private final Security security;
    private final SSLSocketFactory tls;

    MetroEbsClientBuilder(EdtClientBuilderConfig config, Supplier<Crypto> crypto, SSLSocketFactory tls) {
        this.security = new Security(crypto, new EdtClientBuilderConfig(config));
        this.tls = tls;
    }

    <T> T build(URL wsdl, QName serviceName, QName name, Class<T> type) {
        URI endpoint = serviceEndpoint(security.config().getServiceUrl());
        var transport = new MetroHttpsTransport(endpoint, EbsEnvelope.DEFAULT_MAX_RESPONSE_BYTES) {
            @Override protected HttpsURLConnection openHttpsConnection(URL url) throws IOException {
                // HCV and MCEDT deployments can require the JVM-selected HTTPS proxy.
                return (HttpsURLConnection) url.openConnection();
            }

            @Override protected Codec codec(Codec original) {
                return new VerifiedCodec(original, security);
            }

            @Override protected ResponseCache cache(Packet request) throws IOException {
                return responseCache(request.invocationProperties);
            }
        };
        var mtom = new MTOMFeature(security.config().isMtomEnabled(), 0);
        // Custom resolvers need not use Metro's thread-local container. Pass it explicitly in that case.
        T client = ContainerResolver.getInstance() == ContainerResolver.getDefault()
                ? service(wsdl, serviceName, transport).getPort(name, type, mtom)
                : transport.create(wsdl, serviceName).getPort(name, type, mtom);
        var port = (BindingProvider) client;
        var context = port.getRequestContext();
        context.put(BindingProvider.ENDPOINT_ADDRESS_PROPERTY, endpoint.toString());
        context.put(JAXWSProperties.CONNECT_TIMEOUT, 100_000);
        context.put(JAXWSProperties.REQUEST_TIMEOUT, 240_000);
        // Streaming prevents HttpURLConnection from replaying a buffered POST if the reply is lost.
        context.put(JAXWSProperties.HTTP_CLIENT_STREAMING_CHUNK_SIZE, 8192);
        context.put(JAXWSProperties.SSL_SOCKET_FACTORY, tls);
        port.getBinding().setHandlerChain(List.of(security));
        return client;
    }

    private static URI serviceEndpoint(String configured) {
        if (configured != null) {
            try {
                URI endpoint = new URI(configured);
                if ("https".equalsIgnoreCase(endpoint.getScheme()) && endpoint.getHost() != null) {
                    return endpoint;
                }
            } catch (java.net.URISyntaxException ignored) {
                // URI syntax exceptions include the configured value. Report the requirement only.
            }
        }
        throw new WebServiceException("Configure an absolute HTTPS URL for the Ontario service");
    }

    /** Metro's model constructor takes its container from the calling thread. Keep it local to this delegate. */
    private static WSServiceDelegate service(URL wsdl, QName name, MetroHttpsTransport transport) {
        var resolver = ContainerResolver.getDefault();
        var model = CONTRACTS.computeIfAbsent(name,
                key -> new WSServiceDelegate(wsdl, key, Service.class).getWsdlService());
        var previous = resolver.enterContainer(transport);
        try {
            var service = new WSServiceDelegate(null, model, name, Service.class);
            if (service.getContainer() != transport) throw new WebServiceException("Missing EBS HTTPS transport");
            return service;
        } finally {
            resolver.exitContainer(previous);
        }
    }

    static MetroHttpsTransport.ResponseCache responseCache(Map<String, Object> options) throws IOException {
        Path directory = null;
        Object configured = options.get("attachment-directory");
        if (configured != null) {
            directory = Path.of(configured.toString()).normalize();
            if (!directory.isAbsolute() || !Files.isDirectory(directory) || !Files.isWritable(directory)) {
                throw new IOException("Invalid EBS attachment directory");
            }
        }
        long limit = byteCount(options.getOrDefault(EbsEnvelope.RESPONSE_MAX_SIZE, EbsEnvelope.DEFAULT_MAX_RESPONSE_BYTES), 1);
        long threshold = byteCount(options.getOrDefault("attachment-memory-threshold", 64 * 1024), 0);
        return new MetroHttpsTransport.ResponseCache(limit, threshold, directory);
    }

    private static long byteCount(Object configured, int minimum) throws IOException {
        try {
            long bytes = Long.parseLong(configured.toString().trim());
            if (bytes >= minimum) return bytes;
        } catch (NumberFormatException ignored) {
            // Avoid echoing the configured value.
        }
        throw new IOException("Expected a positive EBS byte limit");
    }

    /** Match escaped MIME references with the Content-ID supplied by the gateway. */
    static String contentId(String value) {
        return URLDecoder.decode(value, StandardCharsets.UTF_8);
    }

    /** Ontario uses the first MIME part, even when the gateway sends a stale or unquoted start ID. */
    static String multipartContentType(String value) throws IOException, jakarta.activation.MimeTypeParseException {
        var mime = new jakarta.activation.MimeType(EbsEnvelope.parseContentType(value).withoutStart());
        // Older SOAP 1.1 replies can declare text/xml only on the XOP root. SAAJ also needs it here.
        if ("multipart/related".equalsIgnoreCase(mime.getBaseType())
                && "application/xop+xml".equalsIgnoreCase(mime.getParameter("type"))
                && mime.getParameter("start-info") == null) {
            mime.setParameter("start-info", "text/xml");
        }
        return mime.toString();
    }

    /** OnlineHCValidator maps SOAP faults to validation results. Keep provider diagnostics out of those results. */
    private static SOAPFaultException securityFault(String code) {
        return securityFault(code, "EBS security processing failed");
    }

    private static SOAPFaultException securityFault(String code, String message) {
        try {
            return new SOAPFaultException(SOAPFactory.newInstance().createFault(message, new QName(SOAP, code, "s")));
        } catch (SOAPException failure) {
            throw new WebServiceException(message, failure);
        }
    }

    /** Verify the original XOP elements before Metro expands them, including on SOAP faults. */
    private record VerifiedCodec(Codec delegate, Security security) implements Codec {
        @Override public Codec copy() { return new VerifiedCodec(delegate.copy(), security); }
        @Override public String getMimeType() { return delegate.getMimeType(); }
        @Override public ContentType getStaticContentType(Packet p) { return delegate.getStaticContentType(p); }
        @Override public ContentType encode(Packet p, OutputStream out) throws IOException {
            return delegate.encode(p, out);
        }
        @Override public ContentType encode(Packet p, WritableByteChannel out) {
            return delegate.encode(p, out);
        }
        @Override public void decode(ReadableByteChannel input, String type, Packet packet) {
            decode(Channels.newInputStream(input), type, packet);
        }
        @Override public void decode(InputStream input, String type, Packet packet) {
            try (var replay = new BufferedInputStream(input)) {
                type = SoapMediaType.normalize(type);
                var inspection = EbsEnvelope.inspect(replay, type, EbsEnvelope.DEFAULT_MAX_SCAN_BYTES);
                decodeEnvelope(inspection, type, packet);
            } catch (IOException e) {
                // OnlineHCValidator turns SOAP faults into code 05. A gateway response
                // without a SOAP envelope cannot establish the validity of a card.
                throw new WebServiceException("Unable to read EBS SOAP envelope");
            } catch (XMLStreamException e) {
                throw securityFault("Server");
            }
        }

        private void decodeEnvelope(EbsEnvelope.Inspection inspection, String type, Packet packet) {
            try (var streams = Closer.create()) {
                MimeHeaders headers = new MimeHeaders();
                if (type.regionMatches(true, 0, "multipart/", 0, 10)) {
                    type = multipartContentType(type);
                }
                headers.addHeader("Content-Type", type);
                var raw = MessageFactory.newInstance().createMessage(headers, inspection.replay());
                packet.setMessage(security.verify(raw, streams, inspection.encryptions()));
                packet.invocationProperties.put(VERIFIED, true);
            } catch (Exception e) {
                throw securityFault("Server");
            }
        }
    }

    static MutableXMLStreamBuffer binaryPayload(Element payload, Map<Element, Base64Data> binaries)
            throws XMLStreamException {
        var buffer = new MutableXMLStreamBuffer();
        var writer = new StreamWriterBufferCreator(buffer);
        XmlWriterSupport.copy(payload, writer, element -> {
            var binary = binaries.get(element);
            if (binary == null) return false;
            writer.writePCDATA(binary);
            return true;
        });
        return buffer;
    }

    private record Security(Supplier<Crypto> crypto, EdtClientBuilderConfig config)
            implements SOAPHandler<SOAPMessageContext> {
        @Override public Set<QName> getHeaders() {
            return Set.of(new QName(WSConstants.WSSE_NS, "Security"));
        }
        @Override public boolean handleMessage(SOAPMessageContext context) {
            try {
                boolean outbound = Boolean.TRUE.equals(context.get(MessageContext.MESSAGE_OUTBOUND_PROPERTY));
                if (outbound) {
                    SOAPMessage message = context.getMessage();
                    sign(message);
                    context.setMessage(message);
                } else if (!Boolean.TRUE.equals(context.get(VERIFIED))) {
                    throw new WebServiceException("Unverified response");
                }
                if (config.isLoggingRequired()) EbsDiagnostics.record(outbound, context);
                return true;
            } catch (WSSecurityException | SOAPException failure) {
                throw securityFault("Client");
            }
        }

        @Override public boolean handleFault(SOAPMessageContext context) { return handleMessage(context); }
        @Override public void close(MessageContext context) { }

        private static void attachContents(SOAPMessage message) throws SOAPException {
            // SOAPHandler conversion materializes binary JAXB fields as base64 in SAAJ.
            var contents = message.getSOAPBody().getElementsByTagName("content");
            for (int i = 0; i < contents.getLength(); i++) {
                var content = (Element) contents.item(i);
                if (content.getElementsByTagNameNS(XOP, "Include").getLength() != 0) continue;
                var bytes = Base64.getDecoder().decode(content.getTextContent());
                String id = UUID.randomUUID() + "@carlos";
                var file = message.createAttachmentPart();
                file.setContentId("<" + id + ">");
                file.setRawContentBytes(bytes, 0, bytes.length, "application/octet-stream");
                message.addAttachmentPart(file);
                var include = message.getSOAPPart().createElementNS(XOP, "xop:Include");
                include.setAttributeNS(XMLConstants.XMLNS_ATTRIBUTE_NS_URI, "xmlns:xop", XOP);
                include.setAttribute("href", "cid:" + id);
                content.setTextContent("");
                content.appendChild(include);
            }
        }

        private void sign(SOAPMessage message) throws WSSecurityException, SOAPException {
            // HCV distinguishes missing local settings (Server) from a configured but unknown alias (Client).
            String alias = config.getKeystoreUser();
            if (alias == null || alias.isEmpty() || config.getUserNameTokenPassword() == null) {
                throw securityFault("Server");
            }
            var envelope = message.getSOAPPart().getEnvelope();
            var header = envelope.getHeader() == null ? envelope.addHeader() : envelope.getHeader();
            var ebs = header.addHeaderElement(new QName(EBS, "EBS", "ebs"));
            ebs.addChildElement("SoftwareConformanceKey").addTextNode(config.getConformanceKey());
            ebs.addChildElement("AuditId").addTextNode(config.getAuditId());
            var idp = header.addHeaderElement(new QName(IDP, "IDP", "idp"));
            idp.addChildElement("ServiceUserMUID").addTextNode(config.getServiceId());
            if (config.isMtomEnabled()) attachContents(message);
            var security = new WSSecHeader(message.getSOAPPart());
            security.insertSecurityHeader();
            var token = new WSSecUsernameToken(security);
            token.setUserInfo(config.getUserNameTokenUser(), config.getUserNameTokenPassword());
            token.setPasswordType(WSConstants.PASSWORD_TEXT);
            token.build();
            // Ontario EBS technical specification v3.0, pp. 15–17 (IDP profile).
            var timestamp = new WSSecTimestamp(security);
            timestamp.setTimeToLive(600);
            timestamp.build();
            var signature = new WSSecSignature(security);
            signature.setUserInfo(alias, config.getKeystorePassword());
            signature.setKeyIdentifierType(WSConstants.BST_DIRECT_REFERENCE);
            signature.getParts().addAll(List.of(new WSEncryptionPart("EBS", EBS, "Element"),
                    new WSEncryptionPart("IDP", IDP, "Element"),
                    new WSEncryptionPart("UsernameToken", WSConstants.WSSE_NS, "Element"),
                    new WSEncryptionPart("Timestamp", WSConstants.WSU_NS, "Element"),
                    new WSEncryptionPart("Body", SOAP, "Element")));
            signature.build(signingCrypto());
            message.saveChanges();
        }

        // The signing store is loaded lazily. Report configuration failures to HCV just like
        // signing failures, without disclosing file paths or changing transport exceptions.
        private Crypto signingCrypto() {
            try {
                return crypto.get();
            } catch (WebServiceException failure) {
                if (failure.getCause() instanceof PlaintextCryptoPasswordEncryptor.EncryptedPasswordException refusal) {
                    throw securityFault("Client", refusal.getMessage());
                }
                throw securityFault("Client");
            } catch (IllegalArgumentException malformedProperties) {
                throw securityFault("Server");
            }
        }

        private Message verify(SOAPMessage message, Closer streams, int expected) throws Exception {
            var document = DocumentBuilderFactory.newDefaultNSInstance().newDocumentBuilder().newDocument();
            document.appendChild(document.importNode(message.getSOAPPart().getDocumentElement(), true));
            Map<String, Attachment> parts = new LinkedHashMap<>();
            var input = message.getAttachments();
            while (input.hasNext()) {
                var part = input.next();
                var file = new Attachment();
                file.setId(contentId(part.getContentId().replace("<", "").replace(">", "")));
                file.setMimeType(part.getContentType());
                // SwA complete signatures cover the MIME headers as well as the bytes.
                part.getAllMimeHeaders().forEachRemaining(header ->
                        file.addHeader(header.getName(), header.getValue()));
                file.setSourceStream(streams.register(part.getRawContent()));
                if (parts.size() >= MAX_ATTACHMENTS || parts.putIfAbsent(file.getId(), file) != null) {
                    throw new WebServiceException("Unexpected EBS attachment");
                }
            }
            var data = new RequestData();
            data.setSigVerCrypto(crypto.get());
            data.setDecCrypto(crypto.get());
            data.setExpandXopInclude(false);
            // Preserve the Ontario binding's existing key transport policy.
            data.setAllowRSA15KeyTransportAlgorithm(true);
            data.setCallbackHandler(new ClientPasswordCallback(config.getUserNameTokenUser(),
                    config.getUserNameTokenPassword(), config.getKeystoreUser(), config.getKeystorePassword()));
            data.setAttachmentCallbackHandler(callbacks -> {
                for (var cb : callbacks) {
                    if (cb instanceof AttachmentRequestCallback request) {
                        var id = request.getAttachmentId();
                        if (id == null || "Attachments".equals(id)) {
                            request.setAttachments(new ArrayList<>(parts.values()));
                        } else {
                            // WSS4J already decoded the cid URI. Decoding again turns an escaped plus into a space.
                            var part = parts.get(id);
                            request.setAttachments(part == null ? List.of() : List.of(part));
                        }
                    } else if (cb instanceof AttachmentResultCallback result) {
                        streams.register(result.getAttachment().getSourceStream());
                        parts.put(result.getAttachmentId(), result.getAttachment());
                    } else throw new UnsupportedCallbackException(cb);
                }
            });
            var results = new WSSecurityEngine().processSecurityHeader(document, data);
            if (results == null) throw new WebServiceException("Missing EBS security");
            var bodies = document.getElementsByTagNameNS(SOAP, "Body");
            var timestamps = document.getElementsByTagNameNS(WSConstants.WSU_NS, "Timestamp");
            if (bodies.getLength() != 1 || timestamps.getLength() != 1
                    || bodies.item(0).getParentNode() != document.getDocumentElement()) {
                throw new WebServiceException("Unexpected EBS envelope");
            }
            Element body = (Element) bodies.item(0);
            Set<Element> signed = new HashSet<>();
            Set<String> signedAttachments = new HashSet<>();
            for (var result : results.getResults()) {
                if (Integer.valueOf(WSConstants.SIGN).equals(result.get(WSSecurityEngineResult.TAG_ACTION))
                        && result.get(WSSecurityEngineResult.TAG_DATA_REF_URIS) instanceof List<?> refs) {
                    for (var ref : refs) {
                        var reference = (WSDataRef) ref;
                        if (reference.isAttachment()) signedAttachments.add(contentId(reference.getWsuId()));
                        else signed.add(reference.getProtectedElement());
                    }
                }
            }
            if (!signed.contains(body) || !signed.contains(timestamps.item(0))
                    || !new EbsEnvelope().matches(results.getResults(), expected)) {
                throw new WebServiceException("Incomplete EBS security");
            }
            var binaries = new IdentityHashMap<Element, Base64Data>();
            var decoded = new IdentityHashMap<Attachment, Base64Data>();
            var includes = body.getElementsByTagNameNS(XOP, "Include");
            for (int i = 0; i < includes.getLength(); i++) {
                var include = (Element) includes.item(i);
                String href = include.getAttribute("href");
                if (!href.startsWith("cid:") || !signedAttachments.contains(contentId(href))) {
                    throw new WebServiceException("Unsigned EBS attachment");
                }
                var part = parts.get(contentId(href.substring(4)));
                if (part == null) throw new WebServiceException("Missing EBS attachment");
                // JAXB requires byte[]. Keep the verified bytes binary through Metro's StAX
                // reader instead of retaining a Base64 string and decoding it a second time.
                var binary = decoded.get(part);
                if (binary == null) {
                    byte[] bytes = part.getSourceStream().readAllBytes();
                    binary = new Base64Data();
                    binary.set(bytes, bytes.length, part.getMimeType(), true);
                    decoded.put(part, binary);
                }
                binaries.put(include, binary);
            }
            var result = MessageFactory.newInstance().createMessage();
            result.getSOAPPart().setContent(new DOMSource(document));
            result.saveChanges();
            if (binaries.isEmpty()) return Messages.create(result);
            Element payload = (Element) body.getElementsByTagNameNS("*", "*").item(0);
            var buffer = binaryPayload(payload, binaries);
            // Leave the SAAJ envelope and headers available to Metro. The generated
            // document/literal port reads the payload through this binary-aware reader.
            return new SAAJMessage(result) {
                @Override public XMLStreamReader readPayload() throws XMLStreamException {
                    var reader = buffer.readAsXMLStreamReader();
                    reader.nextTag();
                    return reader;
                }
            };
        }
    }
}
