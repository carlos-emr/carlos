/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.ebs.client.ng;

import com.google.common.io.Closer;
import com.sun.xml.ws.api.message.Messages;
import com.sun.xml.ws.api.message.Packet;
import com.sun.xml.ws.api.pipe.Codec;
import com.sun.xml.ws.api.pipe.ContentType;
import com.sun.xml.ws.developer.JAXWSProperties;
import io.github.carlos_emr.carlos.integration.MetroHttpsTransport;
import jakarta.xml.soap.MessageFactory;
import jakarta.xml.soap.MimeHeaders;
import jakarta.xml.soap.SOAPMessage;
import jakarta.xml.ws.BindingProvider;
import jakarta.xml.ws.Service;
import jakarta.xml.ws.WebServiceException;
import jakarta.xml.ws.handler.MessageContext;
import jakarta.xml.ws.handler.soap.SOAPHandler;
import jakarta.xml.ws.handler.soap.SOAPMessageContext;
import jakarta.xml.ws.soap.MTOMFeature;
import org.apache.cxf.io.CachedOutputStream;
import org.apache.wss4j.common.WSEncryptionPart;
import org.apache.wss4j.common.crypto.Crypto;
import org.apache.wss4j.common.crypto.CryptoFactory;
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
import org.w3c.dom.Element;

import javax.net.ssl.SSLSocketFactory;
import javax.security.auth.callback.UnsupportedCallbackException;
import javax.xml.XMLConstants;
import javax.xml.namespace.QName;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.dom.DOMSource;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.nio.channels.Channels;
import java.nio.channels.ReadableByteChannel;
import java.nio.channels.WritableByteChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;

/** Metro ports backed by the same Ontario service interfaces and WSS4J as the CXF builder. */
public final class MetroEbsClientBuilder {
    private static final String SOAP = "http://schemas.xmlsoap.org/soap/envelope/";
    private static final String EBS = "http://ebs.health.ontario.ca/";
    private static final String IDP = "http://idp.ebs.health.ontario.ca/";
    private static final String XOP = "http://www.w3.org/2004/08/xop/include";
    private static final String VERIFIED = MetroEbsClientBuilder.class.getName() + ".verified";
    private static final long DEFAULT_RESPONSE_BYTES = 1024L * 1024 * 1024;
    private static final int MAX_ATTACHMENTS = 20;
    private final Security security;
    private final SSLSocketFactory tls;

    public MetroEbsClientBuilder(EdtClientBuilderConfig config, Properties properties, SSLSocketFactory tls)
            throws WSSecurityException {
        var crypto = CryptoFactory.getInstance(properties, getClass().getClassLoader(),
                PlaintextCryptoPasswordEncryptor.INSTANCE);
        this.security = new Security(crypto, config);
        this.tls = tls;
    }

    public <T> T build(Service snapshot, QName name, Class<T> type, boolean mtom) {
        URI endpoint = URI.create(security.config().getServiceUrl());
        var transport = new MetroHttpsTransport(endpoint, DEFAULT_RESPONSE_BYTES) {
            @Override protected Codec codec(Codec original) {
                return new VerifiedCodec(original, security);
            }

            @Override protected long configureCache(Packet request, CachedOutputStream cache) throws IOException {
                var options = request.invocationProperties;
                if (options.get("attachment-directory") != null) {
                    var directory = Path.of(options.get("attachment-directory").toString()).normalize();
                    if (!directory.isAbsolute() || !Files.isDirectory(directory) || !Files.isWritable(directory)) {
                        throw new IOException("Invalid EBS attachment directory");
                    }
                    cache.setOutputDir(directory.toFile());
                }
                Object threshold = options.get("attachment-memory-threshold");
                if (threshold != null) cache.setThreshold(positiveBytes(threshold));
                Object limit = options.get("carlos.mcedt.response-max-size");
                return limit == null ? cap : positiveBytes(limit);
            }
        };
        Service service = transport.create(snapshot.getWSDLDocumentLocation(), snapshot.getServiceName());
        T client = service.getPort(name, type, new MTOMFeature(mtom, 0));
        var port = (BindingProvider) client;
        var context = port.getRequestContext();
        context.put(BindingProvider.ENDPOINT_ADDRESS_PROPERTY, endpoint.toString());
        context.put(JAXWSProperties.CONNECT_TIMEOUT, 100_000);
        context.put(JAXWSProperties.REQUEST_TIMEOUT, 240_000);
        context.put(JAXWSProperties.SSL_SOCKET_FACTORY, tls);
        port.getBinding().setHandlerChain(List.of(security));
        return client;
    }

    private static long positiveBytes(Object configured) throws IOException {
        try {
            long bytes = Long.parseLong(configured.toString().trim());
            if (bytes > 0) return bytes;
        } catch (NumberFormatException ignored) {
            // Avoid echoing the configured value.
        }
        throw new IOException("Expected a positive EBS byte limit");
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
            try (input; var streams = Closer.create()) {
                MimeHeaders headers = new MimeHeaders();
                headers.addHeader("Content-Type", type);
                var raw = MessageFactory.newInstance().createMessage(headers, input);
                packet.setMessage(Messages.create(security.verify(raw, streams)));
                packet.invocationProperties.put(VERIFIED, true);
            } catch (Exception e) {
                throw new WebServiceException("EBS security processing failed", e);
            }
        }
    }

    private record Security(Crypto crypto, EdtClientBuilderConfig config) implements SOAPHandler<SOAPMessageContext> {
        @Override public Set<QName> getHeaders() {
            return Set.of(new QName(WSConstants.WSSE_NS, "Security"));
        }
        @Override public boolean handleMessage(SOAPMessageContext context) {
            try {
                SOAPMessage message = context.getMessage();
                if (Boolean.TRUE.equals(context.get(MessageContext.MESSAGE_OUTBOUND_PROPERTY))) sign(message);
                else if (!Boolean.TRUE.equals(context.get(VERIFIED))) throw new WebServiceException("Unverified response");
                context.setMessage(message);
                return true;
            } catch (Exception e) {
                throw new WebServiceException("EBS security processing failed", e);
            }
        }

        @Override public boolean handleFault(SOAPMessageContext context) { return handleMessage(context); }
        @Override public void close(MessageContext context) { }

        private void sign(SOAPMessage message) throws Exception {
            var envelope = message.getSOAPPart().getEnvelope();
            var header = envelope.getHeader() == null ? envelope.addHeader() : envelope.getHeader();
            var ebs = header.addHeaderElement(new QName(EBS, "EBS", "ebs"));
            ebs.addChildElement("SoftwareConformanceKey").addTextNode(config.getConformanceKey());
            ebs.addChildElement("AuditId").addTextNode(config.getAuditId());
            var idp = header.addHeaderElement(new QName(IDP, "IDP", "idp"));
            idp.addChildElement("ServiceUserMUID").addTextNode(config.getServiceId());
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
            var security = new WSSecHeader(message.getSOAPPart());
            security.insertSecurityHeader();
            var token = new WSSecUsernameToken(security);
            token.setUserInfo(config.getUserNameTokenUser(), config.getUserNameTokenPassword());
            token.setPasswordType(WSConstants.PASSWORD_TEXT);
            token.build();
            new WSSecTimestamp(security).build();
            var signature = new WSSecSignature(security);
            signature.setUserInfo(config.getKeystoreUser(), config.getKeystorePassword());
            signature.setKeyIdentifierType(WSConstants.BST_DIRECT_REFERENCE);
            signature.getParts().addAll(List.of(new WSEncryptionPart("EBS", EBS, "Element"),
                    new WSEncryptionPart("IDP", IDP, "Element"),
                    new WSEncryptionPart("Timestamp", WSConstants.WSU_NS, "Element"),
                    new WSEncryptionPart("Body", SOAP, "Element")));
            signature.build(crypto);
            message.saveChanges();
        }

        private SOAPMessage verify(SOAPMessage message, Closer streams) throws Exception {
            var document = DocumentBuilderFactory.newDefaultNSInstance().newDocumentBuilder().newDocument();
            document.appendChild(document.importNode(message.getSOAPPart().getDocumentElement(), true));
            Map<String, Attachment> parts = new LinkedHashMap<>();
            var input = message.getAttachments();
            while (input.hasNext()) {
                var part = input.next();
                var file = new Attachment();
                file.setId(part.getContentId().replace("<", "").replace(">", ""));
                file.setMimeType(part.getContentType());
                file.addHeaders(Map.of("Content-ID", part.getContentId()));
                file.setSourceStream(streams.register(part.getRawContent()));
                if (parts.size() >= MAX_ATTACHMENTS || parts.putIfAbsent(file.getId(), file) != null) {
                    throw new WebServiceException("Unexpected EBS attachment");
                }
            }
            var data = new RequestData();
            data.setSigVerCrypto(crypto);
            data.setDecCrypto(crypto);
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
                            request.setAttachments(parts.containsKey(id) ? List.of(parts.get(id)) : List.of());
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
                        if (reference.isAttachment()) signedAttachments.add(reference.getWsuId());
                        else signed.add(reference.getProtectedElement());
                    }
                }
            }
            var faults = body.getElementsByTagNameNS(SOAP, "Fault");
            boolean fault = faults.getLength() == 1 && faults.item(0).getParentNode() == body;
            if (!signed.contains(body) || !signed.contains(timestamps.item(0))
                    || !results.getActionResults().containsKey(WSConstants.TS)
                    || (!fault && !results.getActionResults().containsKey(WSConstants.ENCR))) {
                throw new WebServiceException("Incomplete EBS security");
            }
            var result = MessageFactory.newInstance().createMessage();
            var includes = body.getElementsByTagNameNS(XOP, "Include");
            while (includes.getLength() > 0) {
                var include = (Element) includes.item(0);
                String href = include.getAttribute("href");
                if (!href.startsWith("cid:") || !signedAttachments.contains(href)) {
                    throw new WebServiceException("Unsigned EBS attachment");
                }
                var part = parts.get(href.substring(4));
                if (part == null) throw new WebServiceException("Missing EBS attachment");
                // The generated JAXB return type is byte[]. Expand only the verified attachment.
                var encoded = Base64.getEncoder().encodeToString(part.getSourceStream().readAllBytes());
                include.getParentNode().setTextContent(encoded);
            }
            result.getSOAPPart().setContent(new DOMSource(document));
            result.saveChanges();
            return result;
        }
    }
}
