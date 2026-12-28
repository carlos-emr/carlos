/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.integration.ebs.client.ng;

import ca.ontario.health.ebs.EbsFault;
import com.google.common.base.Suppliers;
import com.google.common.io.Closer;
import io.github.carlos_emr.carlos.integration.SoapHttpsTransport;
import io.github.carlos_emr.carlos.utility.xml.SoapEnvelopeOrder;
import io.github.carlos_emr.carlos.utility.xml.SoapMediaType;
import jakarta.activation.DataHandler;
import jakarta.mail.util.ByteArrayDataSource;
import jakarta.xml.bind.JAXBContext;
import jakarta.xml.bind.JAXBElement;
import jakarta.xml.bind.JAXBException;
import jakarta.xml.bind.attachment.AttachmentUnmarshaller;
import jakarta.xml.soap.MessageFactory;
import jakarta.xml.soap.MimeHeaders;
import jakarta.xml.soap.SOAPConstants;
import jakarta.xml.soap.SOAPException;
import jakarta.xml.soap.SOAPFactory;
import jakarta.xml.soap.SOAPMessage;
import jakarta.xml.ws.BindingProvider;
import jakarta.xml.ws.WebServiceException;
import jakarta.xml.ws.handler.MessageContext;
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
import org.apache.wss4j.dom.util.WSSecurityUtil;
import org.w3c.dom.Element;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLSocketFactory;
import javax.security.auth.callback.UnsupportedCallbackException;
import javax.xml.XMLConstants;
import javax.xml.namespace.QName;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.stream.XMLStreamException;
import javax.xml.transform.dom.DOMSource;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.URL;
import java.net.URLDecoder;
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
import java.util.function.BiFunction;
import java.util.function.Supplier;

/** The generated Ontario ports share an endpoint-scoped transport and WSS4J policy. */
abstract class EbsSoapClient<F extends Exception> implements java.io.Closeable {
    private static final String SOAP = "http://schemas.xmlsoap.org/soap/envelope/";
    private static final String EBS = "http://ebs.health.ontario.ca/";
    private static final String IDP = "http://idp.ebs.health.ontario.ca/";
    private static final String XOP = "http://www.w3.org/2004/08/xop/include";
    private static final int MAX_ATTACHMENTS = 20;
    static final String CONNECT_TIMEOUT = "connectTimeout";
    static final String REQUEST_TIMEOUT = "readTimeout";
    static final String SSL_SOCKET_FACTORY = "sslSocketFactory";
    private static final Supplier<JAXBContext> BINDING = Suppliers.memoize(() -> {
        try {
            return JAXBContext.newInstance(ca.ontario.health.edt.ObjectFactory.class,
                    ca.ontario.health.hcv.ObjectFactory.class, ca.ontario.health.ebs.ObjectFactory.class);
        } catch (JAXBException e) {
            throw new WebServiceException("Unable to load Ontario SOAP bindings", e);
        }
    });

    private final Security security;
    private final URI endpoint;
    private final BiFunction<String, EbsFault, F> fault;
    private final Map<String, Object> options = new ConcurrentHashMap<>();

    EbsSoapClient(EdtClientBuilderConfig config, Supplier<Crypto> crypto, SSLSocketFactory tls,
                  BiFunction<String, EbsFault, F> fault) {
        this.security = new Security(crypto, new EdtClientBuilderConfig(config));
        this.endpoint = serviceEndpoint(security.config().getServiceUrl());
        this.fault = fault;
        options.put(BindingProvider.ENDPOINT_ADDRESS_PROPERTY, endpoint.toString());
        options.put(CONNECT_TIMEOUT, 100_000);
        options.put(REQUEST_TIMEOUT, 240_000);
        options.put(SSL_SOCKET_FACTORY, tls);
    }

    private static URI serviceEndpoint(String configured) {
        if (configured != null) {
            try {
                URI endpoint = SoapHttpsTransport.requireHttps(URI.create(configured));
                if (endpoint.getHost() != null) return endpoint;
            } catch (IllegalArgumentException ignored) {
                // URI syntax exceptions include the configured value. Report the requirement only.
            }
        }
        throw new WebServiceException("Configure an absolute HTTPS URL for the Ontario service");
    }

    final Map<String, Object> getRequestContext() { return options; }

    @Override public final void close() {
        // Existing callers close the port. All connection and replay resources are scoped to a single call.
        options.clear();
    }

    /** Bind only the expected document/literal result, and only after verifying the complete envelope. */
    final <R> R call(JAXBElement<?> request, Class<R> responseType) throws F {
        var settings = Map.copyOf(options);
        if (!endpoint.toString().equals(settings.get(BindingProvider.ENDPOINT_ADDRESS_PROPERTY))) {
            throw new WebServiceException("Cannot override the configured HTTPS service URL");
        }
        if (!(settings.get(SSL_SOCKET_FACTORY) instanceof SSLSocketFactory tls)) {
            throw new WebServiceException("Missing EBS TLS configuration");
        }
        try {
            var transport = new SoapHttpsTransport(endpoint, responseCache(settings)) {
                @Override protected HttpsURLConnection openHttpsConnection(URL url) throws IOException {
                    // HCV and MCEDT deployments can require the JVM-selected HTTPS proxy.
                    return (HttpsURLConnection) url.openConnection();
                }
            };
            var message = MessageFactory.newInstance().createMessage();
            BINDING.get().createMarshaller().marshal(request, message.getSOAPBody());
            security.sign(message);
            if (security.config().isLoggingRequired()) EbsDiagnostics.record(true, Map.of());
            // Preserve the lower-case media type Ontario's published clients send. The boundary is case-sensitive.
            String contentType = message.getMimeHeaders().getHeader("Content-Type")[0]
                    .replace("Multipart/Related", "multipart/related");
            var post = new SoapHttpsTransport.Request(tls, (int) settings.get(CONNECT_TIMEOUT),
                    (int) settings.get(REQUEST_TIMEOUT), contentType, "", message::writeTo);
            try (var replay = new BufferedInputStream(transport.post(post))) {
                var reply = decode(replay, transport.contentType());
                if (security.config().isLoggingRequired()) {
                    EbsDiagnostics.record(false, Map.of(MessageContext.HTTP_RESPONSE_CODE, transport.status()));
                }
                return bind(reply, transport.status(), request.getName(), responseType);
            }
        } catch (WSSecurityException | SOAPException failure) {
            throw securityFault("Client");
        } catch (IOException | JAXBException failure) {
            throw new WebServiceException("Unable to process Ontario SOAP message", failure);
        }
    }

    private <R> R bind(Verified reply, int status, QName request, Class<R> responseType) throws F, JAXBException {
        var payload = reply.payload();
        checkRequiredHeaders(payload);
        var reader = BINDING.get().createUnmarshaller();
        if (SOAP.equals(payload.getNamespaceURI()) && "Fault".equals(payload.getLocalName())) {
            try {
                var message = MessageFactory.newInstance().createMessage();
                message.getSOAPPart().setContent(new DOMSource(payload.getOwnerDocument()));
                var problem = message.getSOAPBody().getFault();
                var detail = problem.getDetail();
                if (detail != null) {
                    var entries = detail.getDetailEntries();
                    if (entries.hasNext()) {
                        var entry = entries.next();
                        if (entry.getElementQName().equals(new QName(EBS, "EBSFault"))) {
                            var info = reader.unmarshal(entry, EbsFault.class).getValue();
                            throw fault.apply(problem.getFaultString(), info);
                        }
                    }
                }
                throw new SOAPFaultException(problem);
            } catch (SOAPException failure) {
                throw securityFault("Server");
            }
        }
        if (status != 200 || !request.getNamespaceURI().equals(payload.getNamespaceURI())
                || !(request.getLocalPart() + "Response").equals(payload.getLocalName())) {
            throw new WebServiceException("Unexpected Ontario SOAP response");
        }
        if (!reply.binaries().isEmpty()) reader.setAttachmentUnmarshaller(new VerifiedAttachments(reply.binaries()));
        return reader.unmarshal(payload, responseType).getValue();
    }

    /** WSS4J has processed the Security header. No other mandatory business headers are supported. */
    private static void checkRequiredHeaders(Element payload) {
        var header = WSSecurityUtil.getSOAPHeader(payload.getOwnerDocument());
        if (header == null) throw securityFault("Server");
        for (var node = header.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (!(node instanceof Element block)) continue;
            String required = block.getAttributeNS(SOAP, "mustUnderstand");
            if (!"1".equals(required) && !"true".equals(required)) continue;
            String actor = block.getAttributeNS(SOAP, "actor");
            if (!actor.isEmpty() && !SOAPConstants.URI_SOAP_ACTOR_NEXT.equals(actor)) continue;
            if (WSConstants.WSSE_NS.equals(block.getNamespaceURI()) && "Security".equals(block.getLocalName())) continue;
            throw soapFault("MustUnderstand", "Unsupported mandatory Ontario SOAP response header");
        }
    }

    static SoapHttpsTransport.ResponseCache responseCache(Map<String, Object> options) throws IOException {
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
        return new SoapHttpsTransport.ResponseCache(limit, threshold, directory);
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
        return soapFault(code, "EBS security processing failed");
    }

    private static SOAPFaultException soapFault(String code, String message) {
        try {
            return new SOAPFaultException(SOAPFactory.newInstance().createFault(message, new QName(SOAP, code, "s")));
        } catch (SOAPException failure) {
            throw new WebServiceException(message, failure);
        }
    }

    /** Verify the original XOP elements before JAXB expands them, including on SOAP faults. */
    private Verified decode(BufferedInputStream replay, String contentType) {
        EbsEnvelope.Inspection inspection;
        String type = SoapMediaType.normalize(contentType == null ? "text/xml" : contentType);
        // HTML gateway pages can contain a DOCTYPE. They carry no SOAP fault or card decision.
        if ("text/html".equalsIgnoreCase(type.split(";", 2)[0].trim())) {
            throw new WebServiceException("Unable to read EBS SOAP envelope");
        }
        try {
            inspection = EbsEnvelope.inspect(replay, type, EbsEnvelope.DEFAULT_MAX_SCAN_BYTES);
        } catch (IOException e) {
            // An outage page cannot establish the validity of a health card.
            throw new WebServiceException("Unable to read EBS SOAP envelope");
        } catch (XMLStreamException e) {
            throw securityFault("Server");
        }

        try (var streams = Closer.create()) {
            MimeHeaders headers = new MimeHeaders();
            if (type.regionMatches(true, 0, "multipart/", 0, 10)) {
                type = multipartContentType(type);
            }
            headers.addHeader("Content-Type", type);
            var raw = MessageFactory.newInstance().createMessage(headers, inspection.replay());
            return security.verify(raw, streams, inspection.encryptions());
        } catch (Exception e) {
            throw securityFault("Server");
        }
    }

    private record Verified(Element payload, Map<String, byte[]> binaries) { }

    /** Resolve only signed XOP references from this response, without a base64 round trip. */
    static final class VerifiedAttachments extends AttachmentUnmarshaller {
        private final Map<String, byte[]> binaries;

        VerifiedAttachments(Map<String, byte[]> binaries) { this.binaries = binaries; }

        @Override public boolean isXOPPackage() { return true; }

        @Override public byte[] getAttachmentAsByteArray(String cid) {
            var bytes = binaries.get(cid);
            if (bytes == null) throw new WebServiceException("Missing EBS attachment");
            return bytes;
        }

        @Override public DataHandler getAttachmentAsDataHandler(String cid) {
            return new DataHandler(new ByteArrayDataSource(getAttachmentAsByteArray(cid), "application/octet-stream"));
        }
    }

    private record Security(Supplier<Crypto> crypto, EdtClientBuilderConfig config) {
        private static void attachContents(SOAPMessage message) throws SOAPException {
            // The JAXB marshaller writes binary fields as base64 in SAAJ.
            var contents = message.getSOAPBody().getElementsByTagName("content");
            for (int i = 0; i < contents.getLength(); i++) {
                var content = (Element) contents.item(i);
                if (content.getElementsByTagNameNS(XOP, "Include").getLength() != 0) continue;
                var bytes = Base64.getDecoder().decode(content.getTextContent());
                String id = UUID.randomUUID() + "@carlos";
                var file = message.createAttachmentPart();
                file.setContentId("<" + id + ">");
                file.setRawContentBytes(bytes, 0, bytes.length, "application/octet-stream");
                file.setMimeHeader("Content-Transfer-Encoding", "binary");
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
            if (alias == null || alias.isEmpty()
                    || config.getUserNameTokenUser() == null || config.getUserNameTokenPassword() == null
                    || config.getConformanceKey() == null || config.getAuditId() == null || config.getServiceId() == null) {
                throw securityFault("Server");
            }
            var envelope = message.getSOAPPart().getEnvelope();
            var header = envelope.getHeader() == null ? envelope.addHeader() : envelope.getHeader();
            var ebs = header.addHeaderElement(new QName(EBS, "EBS", "ebs"));
            ebs.addChildElement("SoftwareConformanceKey").addTextNode(config.getConformanceKey());
            ebs.addChildElement("AuditId").addTextNode(config.getAuditId());
            var idp = header.addHeaderElement(new QName(IDP, "IDP", "idp"));
            idp.addChildElement("ServiceUserMUID").addTextNode(config.getServiceId());
            if (config.isMtomEnabled()) {
                attachContents(message);
                message.getSOAPPart().setMimeHeader("Content-Transfer-Encoding", "binary");
                message.getMimeHeaders().setHeader("Content-Type", "application/xop+xml; type=\"text/xml\"");
            }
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
                    throw soapFault("Client", refusal.getMessage());
                }
                throw securityFault("Client");
            } catch (IllegalArgumentException malformedProperties) {
                throw securityFault("Server");
            }
        }

        private Verified verify(SOAPMessage message, Closer streams, int expected) throws Exception {
            var document = DocumentBuilderFactory.newDefaultNSInstance().newDocumentBuilder().newDocument();
            document.appendChild(document.importNode(message.getSOAPPart().getDocumentElement(), true));
            if (!SoapEnvelopeOrder.isValid(document.getDocumentElement())) {
                throw new WebServiceException("Unexpected EBS envelope");
            }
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
            var binaries = new LinkedHashMap<String, byte[]>();
            var decoded = new IdentityHashMap<Attachment, byte[]>();
            var includes = body.getElementsByTagNameNS(XOP, "Include");
            for (int i = 0; i < includes.getLength(); i++) {
                var include = (Element) includes.item(i);
                String href = include.getAttribute("href");
                if (!href.startsWith("cid:") || !signedAttachments.contains(contentId(href))) {
                    throw new WebServiceException("Unsigned EBS attachment");
                }
                var part = parts.get(contentId(href.substring(4)));
                if (part == null) throw new WebServiceException("Missing EBS attachment");
                var binary = decoded.get(part);
                if (binary == null) {
                    binary = part.getSourceStream().readAllBytes();
                    decoded.put(part, binary);
                }
                binaries.put(href, binary);
            }
            Element payload = null;
            for (var child = body.getFirstChild(); child != null; child = child.getNextSibling()) {
                if (child instanceof Element element) {
                    if (payload != null) throw new WebServiceException("Unexpected EBS body");
                    payload = element;
                }
            }
            if (payload == null) throw new WebServiceException("Missing EBS payload");
            return new Verified(payload, binaries);
        }
    }
}
