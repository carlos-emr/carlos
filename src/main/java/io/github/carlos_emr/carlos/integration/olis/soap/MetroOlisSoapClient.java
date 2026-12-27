/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.olis.soap;

import io.github.carlos_emr.carlos.integration.olis.config.OlisTransportException;
import io.github.carlos_emr.carlos.integration.olis.crypto.OlisCredentialVaultService;
import io.github.carlos_emr.carlos.integration.olis.crypto.OlisDecryptedSoapCredentials;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.xml.SoapMediaType;
import com.google.common.io.CountingInputStream;
import com.sun.xml.ws.api.message.Packet;
import com.sun.xml.ws.api.pipe.Codec;
import com.sun.xml.ws.api.pipe.ContentType;
import com.sun.xml.ws.client.ClientTransportException;
import com.sun.xml.ws.developer.JAXWSProperties;
import com.sun.xml.ws.server.UnsupportedMediaException;
import com.sun.xml.ws.streaming.XMLStreamReaderException;
import io.github.carlos_emr.carlos.integration.MetroHttpsTransport;
import jakarta.xml.soap.MessageFactory;
import jakarta.xml.soap.SOAPException;
import jakarta.xml.soap.SOAPFactory;
import jakarta.xml.ws.WebServiceException;
import jakarta.xml.soap.SOAPConstants;
import jakarta.xml.soap.SOAPFault;
import jakarta.xml.soap.SOAPMessage;
import jakarta.xml.ws.BindingProvider;
import jakarta.xml.ws.Service;
import jakarta.xml.ws.soap.SOAPBinding;
import jakarta.xml.ws.soap.SOAPFaultException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.nio.channels.ReadableByteChannel;
import java.nio.channels.WritableByteChannel;
import java.security.KeyStore;
import java.security.cert.X509Certificate;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import javax.net.ssl.KeyManager;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SNIHostName;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.xml.namespace.QName;
import javax.xml.stream.XMLStreamException;
import org.apache.logging.log4j.Logger;
import org.apache.wss4j.common.WSEncryptionPart;
import org.apache.wss4j.common.WSS4JConstants;
import org.apache.wss4j.common.crypto.Merlin;
import org.apache.wss4j.dom.WSConstants;
import org.apache.wss4j.dom.message.WSSecHeader;
import org.apache.wss4j.dom.message.WSSecSignature;
import org.apache.wss4j.dom.message.WSSecTimestamp;
import org.w3c.dom.Document;

/** Metro SOAP 1.1 OLIS client with in-memory WSS4J signing, mutual TLS and bounded replies. */
public final class MetroOlisSoapClient implements OlisSoapTransport {

    private static final Logger LOGGER = MiscUtils.getLogger();
    private static final QName SERVICE_QNAME = new QName(OlisSoapEnvelopeCodec.HIAL_NS, "OLISService");
    private static final QName PORT_QNAME = new QName(OlisSoapEnvelopeCodec.HIAL_NS, "OLISPort");
    private static final int TIMESTAMP_TTL_SECONDS = 300;

    private final Clock clock;
    private final boolean enforcePublicDns;

    /**
     * Constructs the production Metro OLIS SOAP 1.1 client enforcing HTTPS and public IP DNS.
     *
     * @param clock Clock UTC clock
     */
    public MetroOlisSoapClient(Clock clock) {
        this(clock, true);
    }

    /**
     * Package-private constructor allowing local unit tests to exercise TLS/WSS configuration
     * without public DNS enforcement.
     *
     * @param clock            Clock UTC clock
     * @param enforcePublicDns boolean whether to validate DNS-resolved IPs against private ranges
     */
    MetroOlisSoapClient(Clock clock, boolean enforcePublicDns) {
        this.clock = Objects.requireNonNull(clock, "clock");
        this.enforcePublicDns = enforcePublicDns;
    }

    @Override
    public OlisSoapResponse send(OlisSoapRequest request, OlisDecryptedSoapCredentials credentials) {
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(credentials, "credentials");

        Instant startedAt = clock.instant();
        URI endpointUri = OlisSoapEndpointValidator.validateEndpointUrl(credentials.getSoapEndpointUrl());
        InetAddress[] pinnedAddrs = null;
        if (enforcePublicDns) {
            pinnedAddrs = validateDnsAddresses(endpointUri.getHost());
        }

        int effectiveCap = effectiveResponseCap(credentials.getMaxResponseBytes());
        try {
            Document unsignedDoc = OlisSoapEnvelopeCodec.buildSoap11RequestDocument(request);
            Document signedDoc = signSoapDocument(unsignedDoc, credentials);
            byte[] signedXml = OlisSoapEnvelopeCodec.serializeDocument(signedDoc);

            MessageFactory messageFactory = MessageFactory.newInstance(SOAPConstants.SOAP_1_1_PROTOCOL);
            SOAPMessage soapRequest = messageFactory.createMessage(null, new ByteArrayInputStream(signedXml));

            SOAPMessage soapResponse = invoke(soapRequest, endpointUri, pinnedAddrs, credentials, effectiveCap);
            long durationMs = Math.max(0L, Duration.between(startedAt, clock.instant()).toMillis());
            // MetroHttpsTransport caps the actual HTTP body. Serializing the parsed
            // envelope again can add namespaces and push a valid reply over that limit.
            return OlisSoapEnvelopeCodec.readBoundedResponse(soapResponse.getSOAPPart(), 200, durationMs);
        } catch (SOAPFaultException faultEx) {
            long durationMs = Math.max(0L, Duration.between(startedAt, clock.instant()).toMillis());
            String faultCode = extractSanitizedFaultCode(faultEx);
            LOGGER.warn("OLIS SOAP endpoint returned SOAP fault: code={}", faultCode);
            return new OlisSoapResponse(false, 500, null, null, faultCode, "SOAP_FAULT", durationMs);
        } catch (OlisTransportException ex) {
            throw ex;
        } catch (Exception ex) {
            OlisTransportException nested = findNestedOlisTransportException(ex);
            if (nested != null) {
                throw nested;
            }
            LOGGER.warn("OLIS SOAP transport invocation failed: {}", ex.getClass().getSimpleName());
            throw classifyTransportException(ex);
        }
    }

    private SOAPMessage invoke(SOAPMessage request, URI endpoint, InetAddress[] addresses,
            OlisDecryptedSoapCredentials credentials, int cap) {
        if ((addresses == null || addresses.length == 0) && !"127.0.0.1".equals(endpoint.getHost())) {
            throw new IllegalArgumentException("Expected the loopback OLIS test peer");
        }
        var container = new MetroHttpsTransport(endpoint, cap) {
            // One container per dispatch. The gateway links inline consent to returned
            // faults, including when the peer accepted the query but its reply broke.
            private boolean soapResponse;
            private String bodyFault;

            @Override protected Codec codec(Codec original) { return new OlisCodec(original); }

            @Override protected InputStream readBody(ResponseCache cache, int status, InputStream input, long length)
                    throws IOException {
                // Neither an asynchronous acknowledgement nor a gateway rejection completes a query.
                if (status != 200 && status != 500 && status != 204) {
                    try (input) {
                        throw new WebServiceException("Unexpected OLIS HTTP status " + status);
                    }
                }
                soapResponse = true;
                var entity = new CountingInputStream(input == null ? InputStream.nullInputStream() : input);
                try {
                    var replay = super.readBody(cache, status, entity, length);
                    if (entity.getCount() == 0) bodyFault = "Client";
                    return replay;
                } catch (IOException e) {
                    bodyFault = entity.getCount() == 0 ? "Server" : "Client";
                    throw e;
                }
            }
        };
        var service = container.create(null, SERVICE_QNAME);
        service.addPort(PORT_QNAME, SOAPBinding.SOAP11HTTP_BINDING, endpoint.toString());
        var dispatch = service.createDispatch(PORT_QNAME, SOAPMessage.class, Service.Mode.MESSAGE);
        var context = dispatch.getRequestContext();
        context.put(BindingProvider.SOAPACTION_USE_PROPERTY, true);
        context.put(BindingProvider.SOAPACTION_URI_PROPERTY, OlisSoapEnvelopeCodec.OLIS_SOAP_ACTION);
        context.put(JAXWSProperties.CONNECT_TIMEOUT, Math.multiplyExact(credentials.getConnectTimeoutSeconds(), 1000));
        context.put(JAXWSProperties.REQUEST_TIMEOUT, Math.multiplyExact(credentials.getReadTimeoutSeconds(), 1000));
        context.put(JAXWSProperties.SSL_SOCKET_FACTORY,
                tlsSocketFactory(credentials, endpoint.getHost(), addresses));
        try (var ignored = (java.io.Closeable) dispatch) {
            return dispatch.invoke(request);
        } catch (IOException e) {
            throw new WebServiceException(e);
        } catch (RuntimeException failure) {
            if (!container.soapResponse || failure instanceof SOAPFaultException) throw failure;
            String code = container.overLimit() ? "Server" : container.bodyFault;
            if (code == null) code = replyFault(failure);
            if (code == null) throw failure;
            // Never include the partial XML, credentials or parsing exception in a local fault.
            try {
                throw new SOAPFaultException(SOAPFactory.newInstance().createFault("Invalid OLIS SOAP response",
                        new QName(OlisSoapEnvelopeCodec.SOAP_11_NS, code, "s")));
            } catch (SOAPException e) {
                throw new WebServiceException(e);
            }
        }
    }

    /** Metro rejects HTML before invoking the SOAP codec. Other unusable entities fail in the reader. */
    private static String replyFault(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof ClientTransportException) return "Server";
            if (cause instanceof UnsupportedMediaException
                    || cause instanceof XMLStreamReaderException || cause instanceof XMLStreamException) return "Client";
        }
        return null;
    }

    private record OlisCodec(Codec delegate) implements Codec {
        @Override public Codec copy() { return new OlisCodec(delegate.copy()); }
        @Override public String getMimeType() { return delegate.getMimeType(); }
        @Override public ContentType getStaticContentType(Packet packet) { return delegate.getStaticContentType(packet); }
        @Override public ContentType encode(Packet packet, OutputStream output) throws IOException {
            return delegate.encode(packet, output);
        }
        @Override public ContentType encode(Packet packet, WritableByteChannel output) {
            return delegate.encode(packet, output);
        }
        @Override public void decode(InputStream input, String type, Packet packet) throws IOException {
            delegate.decode(input, SoapMediaType.normalize(type), packet);
        }
        @Override public void decode(ReadableByteChannel input, String type, Packet packet) {
            delegate.decode(input, SoapMediaType.normalize(type), packet);
        }
    }

    /**
     * Signs a SOAP 1.1 DOM {@link Document} in memory using Apache WSS4J X.509 WS-Security
     * ({@code Timestamp} + XML-DSig {@code Signature} over both {@code Timestamp} and {@code Body})
     * backed strictly by in-memory {@link Merlin} crypto.
     *
     * @param soapDoc     Document unsigned SOAP 1.1 DOM document
     * @param credentials OlisDecryptedSoapCredentials decrypted WS-Security keystore credentials
     * @return Document signed SOAP 1.1 DOM document
     */
    public Document signSoapDocument(Document soapDoc, OlisDecryptedSoapCredentials credentials) {
        Objects.requireNonNull(soapDoc, "soapDoc");
        Objects.requireNonNull(credentials, "credentials");

        byte[] wssBytes = credentials.getWssKeystoreBytes();
        char[] wssPass = credentials.getWssPassword();
        try {
            KeyStore wssKeyStore = OlisCredentialVaultService.loadKeyStoreInMemory(
                    wssBytes, wssPass, "WS-Security keystore");
            OlisCredentialVaultService.KeyStoreMetadata meta =
                    OlisCredentialVaultService.loadAndValidateKeyStore(wssBytes, wssPass, "WS-Security keystore");

            Merlin merlin = new Merlin();
            merlin.setKeyStore(wssKeyStore);

            WSSecHeader secHeader = new WSSecHeader(soapDoc);
            secHeader.insertSecurityHeader();

            WSSecTimestamp timestamp = new WSSecTimestamp(secHeader);
            timestamp.setTimeToLive(TIMESTAMP_TTL_SECONDS);
            timestamp.build();

            WSSecSignature signature = new WSSecSignature(secHeader);
            signature.setUserInfo(meta.alias(), new String(wssPass));
            signature.setKeyIdentifierType(WSConstants.BST_DIRECT_REFERENCE);
            signature.setSignatureAlgorithm(WSS4JConstants.RSA_SHA256);
            signature.setDigestAlgo(WSS4JConstants.SHA256);
            signature.getParts().addAll(List.of(
                    new WSEncryptionPart("Timestamp", WSS4JConstants.WSU_NS, ""),
                    new WSEncryptionPart("Body", OlisSoapEnvelopeCodec.SOAP_11_NS, "")));

            return signature.build(merlin);
        } catch (OlisTransportException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new OlisTransportException(
                    "TLS_OR_SIGNATURE_ERROR",
                    "WSS_SIGNING_FAILED",
                    "Failed to apply WS-Security X.509 signature to OLIS SOAP envelope",
                    ex);
        } finally {
            Arrays.fill(wssBytes, (byte) 0);
            Arrays.fill(wssPass, '\0');
        }
    }

    /** Use the configured client identity, pinned addresses, CA set and strict HTTPS verification. */
    SSLSocketFactory tlsSocketFactory(
            OlisDecryptedSoapCredentials credentials, String pinnedHost, InetAddress[] pinnedAddrs) {
        Objects.requireNonNull(credentials, "credentials");
        byte[] mtlsBytes = credentials.getMtlsKeystoreBytes();
        char[] mtlsPass = credentials.getMtlsPassword();
        try {
            KeyStore clientKs = OlisCredentialVaultService.loadKeyStoreInMemory(
                    mtlsBytes, mtlsPass, "mTLS keystore");
            KeyManagerFactory kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
            kmf.init(clientKs, mtlsPass);
            KeyManager[] keyManagers = kmf.getKeyManagers();

            Collection<X509Certificate> caCerts =
                    OlisCredentialVaultService.validateTruststorePem(credentials.getTruststorePem());
            KeyStore trustKs = KeyStore.getInstance(KeyStore.getDefaultType());
            trustKs.load(null, null);
            int idx = 0;
            for (X509Certificate cert : caCerts) {
                trustKs.setCertificateEntry("olis-ca-" + (++idx), cert);
            }
            TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            tmf.init(trustKs);
            TrustManager[] trustManagers = tmf.getTrustManagers();

            SSLContext sslContext = SSLContext.getInstance("TLS");
            sslContext.init(keyManagers, trustManagers, null);
            int connectTimeoutMs = Math.max(1000, credentials.getConnectTimeoutSeconds() * 1000);
            return new PinnedTlsSocketFactory(
                    sslContext.getSocketFactory(), pinnedHost, pinnedAddrs, connectTimeoutMs);
        } catch (OlisTransportException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new OlisTransportException(
                    "TLS_OR_SIGNATURE_ERROR",
                    "MTLS_CONFIG_FAILED",
                    "Failed to initialize in-memory mTLS socket factory for OLIS SOAP",
                    ex);
        } finally {
            Arrays.fill(mtlsBytes, (byte) 0);
            Arrays.fill(mtlsPass, '\0');
        }
    }

    static int effectiveResponseCap(int requestedMaxBytes) {
        return requestedMaxBytes <= 0
                ? OlisSoapEnvelopeCodec.DEFAULT_MAX_RESPONSE_BYTES
                : Math.min(requestedMaxBytes, OlisSoapEnvelopeCodec.HARD_MAX_RESPONSE_BYTES);
    }

    static String extractSanitizedFaultCode(SOAPFaultException faultEx) {
        if (faultEx == null) {
            return "SOAP_FAULT";
        }
        SOAPFault fault = faultEx.getFault();
        if (fault != null) {
            if (fault.getFaultCodeAsQName() != null && fault.getFaultCodeAsQName().getLocalPart() != null) {
                return OlisSoapEnvelopeCodec.sanitizeNonPhiToken(
                        fault.getFaultCodeAsQName().getLocalPart(), "SOAP_FAULT");
            }
            if (fault.getFaultCode() != null) {
                return OlisSoapEnvelopeCodec.sanitizeNonPhiToken(fault.getFaultCode(), "SOAP_FAULT");
            }
        }
        return "SOAP_FAULT";
    }

    private InetAddress[] validateDnsAddresses(String host) {
        try {
            InetAddress[] resolved = InetAddress.getAllByName(host);
            OlisSoapEndpointValidator.validateResolvedAddresses(host, resolved);
            return resolved;
        } catch (OlisTransportException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new OlisTransportException(
                    "TRANSPORT_ERROR",
                    "DNS_RESOLUTION_FAILED",
                    "OLIS SOAP endpoint host could not be resolved to an allowed public IP",
                    ex);
        }
    }

    /**
     * {@link SSLSocketFactory} wrapper that restricts enabled protocols strictly to TLS 1.2 / TLS 1.3
     * and pins outbound TCP connections to the pre-validated {@link InetAddress} list to prevent
     * DNS-rebinding SSRF TOCTOU races while preserving TLS SNI and HTTPS hostname verification.
     */
    private static final class PinnedTlsSocketFactory extends SSLSocketFactory {
        private final SSLSocketFactory delegate;
        private final String pinnedHost;
        private final InetAddress[] pinnedAddrs;
        private final int connectTimeoutMs;

        PinnedTlsSocketFactory(
                SSLSocketFactory delegate, String pinnedHost, InetAddress[] pinnedAddrs, int connectTimeoutMs) {
            this.delegate = delegate;
            this.pinnedHost = pinnedHost;
            this.pinnedAddrs = pinnedAddrs != null ? pinnedAddrs.clone() : null;
            this.connectTimeoutMs = connectTimeoutMs;
        }

        @Override
        public String[] getDefaultCipherSuites() {
            return delegate.getDefaultCipherSuites();
        }

        @Override
        public String[] getSupportedCipherSuites() {
            return delegate.getSupportedCipherSuites();
        }

        @Override
        public Socket createSocket(Socket s, String host, int port, boolean autoClose) throws IOException {
            return harden((SSLSocket) delegate.createSocket(s, host, port, autoClose), host);
        }

        @Override
        public Socket createSocket(String host, int port) throws IOException {
            if (shouldUsePinned(host)) {
                return connectPinned(host, port, null, 0);
            }
            return harden((SSLSocket) delegate.createSocket(host, port), host);
        }

        @Override
        public Socket createSocket(String host, int port, InetAddress localHost, int localPort) throws IOException {
            if (shouldUsePinned(host)) {
                return connectPinned(host, port, localHost, localPort);
            }
            return harden((SSLSocket) delegate.createSocket(host, port, localHost, localPort), host);
        }

        @Override
        public Socket createSocket(InetAddress host, int port) throws IOException {
            return harden((SSLSocket) delegate.createSocket(host, port), pinnedHost);
        }

        @Override
        public Socket createSocket(InetAddress address, int port, InetAddress localAddress, int localPort)
                throws IOException {
            return harden((SSLSocket) delegate.createSocket(address, port, localAddress, localPort), pinnedHost);
        }

        private boolean shouldUsePinned(String host) {
            return pinnedHost != null && pinnedAddrs != null && pinnedAddrs.length > 0
                    && pinnedHost.equalsIgnoreCase(host);
        }

        private SSLSocket connectPinned(String host, int port, InetAddress localHost, int localPort)
                throws IOException {
            IOException lastFailure = null;
            for (InetAddress addr : pinnedAddrs) {
                Socket plain = new Socket();
                try {
                    if (localHost != null) {
                        plain.bind(new InetSocketAddress(localHost, localPort));
                    }
                    plain.connect(new InetSocketAddress(addr, port), connectTimeoutMs);
                    return harden((SSLSocket) delegate.createSocket(plain, host, port, true), host);
                } catch (IOException ex) {
                    lastFailure = ex;
                    try {
                        plain.close();
                    } catch (IOException ignored) {
                        // Ignore close failure on unsuccessful candidate address
                    }
                }
            }
            throw lastFailure != null ? lastFailure : new IOException("No validated IP addresses available");
        }

        private static SSLSocket harden(SSLSocket socket, String host) {
            List<String> allowed = new ArrayList<>(2);
            for (String proto : socket.getSupportedProtocols()) {
                if ("TLSv1.3".equals(proto) || "TLSv1.2".equals(proto)) {
                    allowed.add(proto);
                }
            }
            if (!allowed.isEmpty()) {
                socket.setEnabledProtocols(allowed.toArray(String[]::new));
            }
            SSLParameters params = socket.getSSLParameters();
            params.setEndpointIdentificationAlgorithm("HTTPS");
            if (host != null && !host.isBlank() && !host.contains(":")) {
                try {
                    params.setServerNames(List.of(new SNIHostName(host)));
                } catch (IllegalArgumentException ignored) {
                    // IP literal hosts cannot be encoded as SNIHostName
                }
            }
            socket.setSSLParameters(params);
            return socket;
        }
    }

    private static OlisTransportException findNestedOlisTransportException(Throwable ex) {
        Throwable cursor = ex;
        while (cursor != null) {
            if (cursor instanceof OlisTransportException tex) {
                return tex;
            }
            cursor = cursor.getCause();
        }
        return null;
    }

    private static OlisTransportException classifyTransportException(Exception ex) {
        Throwable cursor = ex;
        while (cursor != null) {
            if (cursor instanceof javax.net.ssl.SSLException
                    || cursor instanceof java.security.GeneralSecurityException) {
                return new OlisTransportException(
                        "TLS_OR_SIGNATURE_ERROR",
                        "TLS_HANDSHAKE_FAILED",
                        "OLIS SOAP mTLS handshake or certificate validation failed",
                        ex);
            }
            if (cursor instanceof java.net.SocketTimeoutException) {
                return new OlisTransportException(
                        "TIMEOUT",
                        "SOAP_TIMEOUT",
                        "OLIS SOAP endpoint timed out",
                        ex);
            }
            cursor = cursor.getCause();
        }
        return new OlisTransportException(
                "TRANSPORT_ERROR",
                "SOAP_DISPATCH_FAILED",
                "OLIS SOAP dispatch failed",
                ex);
    }

}
