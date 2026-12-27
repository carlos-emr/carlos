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
import jakarta.xml.soap.MessageFactory;
import jakarta.xml.soap.SOAPConstants;
import jakarta.xml.soap.SOAPFault;
import jakarta.xml.soap.SOAPMessage;
import jakarta.xml.ws.BindingProvider;
import jakarta.xml.ws.Dispatch;
import jakarta.xml.ws.Service;
import jakarta.xml.ws.soap.SOAPBinding;
import jakarta.xml.ws.soap.SOAPFaultException;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.security.KeyStore;
import java.security.cert.X509Certificate;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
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
import org.apache.cxf.configuration.jsse.TLSClientParameters;
import org.apache.cxf.interceptor.Fault;
import org.apache.cxf.jaxws.DispatchImpl;
import org.apache.cxf.message.Message;
import org.apache.cxf.phase.AbstractPhaseInterceptor;
import org.apache.cxf.phase.Phase;
import org.apache.cxf.transport.http.HTTPConduit;
import org.apache.cxf.transports.http.configuration.HTTPClientPolicy;
import org.apache.logging.log4j.Logger;
import org.apache.wss4j.common.WSEncryptionPart;
import org.apache.wss4j.common.WSS4JConstants;
import org.apache.wss4j.common.crypto.Merlin;
import org.apache.wss4j.dom.WSConstants;
import org.apache.wss4j.dom.message.WSSecHeader;
import org.apache.wss4j.dom.message.WSSecSignature;
import org.apache.wss4j.dom.message.WSSecTimestamp;
import org.w3c.dom.Document;

/**
 * Apache CXF 4.1.9 + Apache WSS4J SOAP 1.1 transport client for Ontario Health OLIS HL7 v2.5.1
 * ({@code R01.32}).
 *
 * <p>Implements document/literal SOAP 1.1 dispatch strictly through Apache CXF
 * ({@link DispatchImpl}, {@link HTTPConduit}, {@link TLSClientParameters}, {@link HTTPClientPolicy})
 * and WSS4J ({@link WSSecHeader}, {@link WSSecTimestamp}, {@link WSSecSignature}, in-memory
 * {@link Merlin}) with TLS 1.2/1.3 mutual TLS authentication, pinned CA truststore verification
 * ({@code disableCNCheck = false}), pre-SAAJ inbound byte-cap enforcement, and zero Axis2 or raw
 * JDK {@code HttpClient} dependencies.</p>
 *
 * @since 2026-12-20
 */
public class CxfOlisSoapClient implements OlisSoapTransport {

    private static final Logger LOGGER = MiscUtils.getLogger();
    private static final QName SERVICE_QNAME = new QName(OlisSoapEnvelopeCodec.HIAL_NS, "OLISService");
    private static final QName PORT_QNAME = new QName(OlisSoapEnvelopeCodec.HIAL_NS, "OLISPort");
    private static final int TIMESTAMP_TTL_SECONDS = 300;

    private final Clock clock;
    private final boolean enforcePublicDns;

    /**
     * Constructs the production Apache CXF OLIS SOAP 1.1 client enforcing HTTPS and public IP DNS.
     *
     * @param clock Clock UTC clock
     */
    public CxfOlisSoapClient(Clock clock) {
        this(clock, true);
    }

    /**
     * Package-private constructor allowing local unit tests to exercise TLS/WSS configuration
     * without public DNS enforcement.
     *
     * @param clock            Clock UTC clock
     * @param enforcePublicDns boolean whether to validate DNS-resolved IPs against private ranges
     */
    CxfOlisSoapClient(Clock clock, boolean enforcePublicDns) {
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
            ByteArrayOutputStream respOut = new ByteArrayOutputStream();
            soapResponse.writeTo(respOut);
            long durationMs = Math.max(0L, Duration.between(startedAt, clock.instant()).toMillis());
            return OlisSoapEnvelopeCodec.parseSoap11Response(
                    respOut.toByteArray(), effectiveCap, 200, durationMs);
        } catch (SOAPFaultException faultEx) {
            long durationMs = Math.max(0L, Duration.between(startedAt, clock.instant()).toMillis());
            String faultCode = extractSanitizedFaultCode(faultEx);
            LOGGER.warn("OLIS CXF SOAP endpoint returned SOAP fault: code={}", faultCode);
            return new OlisSoapResponse(false, 500, null, null, faultCode, "SOAP_FAULT", durationMs);
        } catch (OlisTransportException ex) {
            throw ex;
        } catch (Exception ex) {
            OlisTransportException nested = findNestedOlisTransportException(ex);
            if (nested != null) {
                throw nested;
            }
            LOGGER.warn("OLIS CXF SOAP transport invocation failed: {}", ex.getClass().getSimpleName());
            throw classifyTransportException(ex);
        }
    }

    /** Keep signed request generation and response processing common to transport comparisons. */
    SOAPMessage invoke(SOAPMessage soapRequest, URI endpointUri, InetAddress[] pinnedAddrs,
            OlisDecryptedSoapCredentials credentials, int effectiveCap) {
        Service service = Service.create(SERVICE_QNAME);
        service.addPort(PORT_QNAME, SOAPBinding.SOAP11HTTP_BINDING, endpointUri.toString());
        Dispatch<SOAPMessage> dispatch = service.createDispatch(PORT_QNAME, SOAPMessage.class, Service.Mode.MESSAGE);

        configureBindingAndConduit(dispatch, endpointUri, pinnedAddrs, credentials, effectiveCap);

        return dispatch.invoke(soapRequest);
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

    /**
     * Builds hardened Apache CXF {@link TLSClientParameters} configured strictly for TLS 1.2 and
     * TLS 1.3, strict CN/SAN hostname verification ({@code disableCNCheck = false}), in-memory
     * mTLS client key managers, and in-memory pinned CA trust managers.
     *
     * @param credentials OlisDecryptedSoapCredentials decrypted mTLS keystore and CA truststore PEM
     * @return TLSClientParameters configured CXF TLS client parameters
     */
    public TLSClientParameters buildTlsClientParameters(OlisDecryptedSoapCredentials credentials) {
        return buildTlsClientParameters(credentials, null, null);
    }

    TLSClientParameters buildTlsClientParameters(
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
            SSLSocketFactory hardenedFactory = new PinnedTlsSocketFactory(
                    sslContext.getSocketFactory(), pinnedHost, pinnedAddrs, connectTimeoutMs);

            TLSClientParameters tlsParams = new TLSClientParameters();
            tlsParams.setSecureSocketProtocol("TLSv1.2");
            tlsParams.setDisableCNCheck(false);
            tlsParams.setKeyManagers(keyManagers);
            tlsParams.setTrustManagers(trustManagers);
            tlsParams.setSSLSocketFactory(hardenedFactory);
            return tlsParams;
        } catch (OlisTransportException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new OlisTransportException(
                    "TLS_OR_SIGNATURE_ERROR",
                    "MTLS_CONFIG_FAILED",
                    "Failed to initialize in-memory mTLS TLSClientParameters for OLIS SOAP",
                    ex);
        } finally {
            Arrays.fill(mtlsBytes, (byte) 0);
            Arrays.fill(mtlsPass, '\0');
        }
    }

    void configureBindingAndConduit(
            Dispatch<SOAPMessage> dispatch,
            String endpointUrl,
            OlisDecryptedSoapCredentials credentials,
            int effectiveCap) {
        configureBindingAndConduit(dispatch, URI.create(endpointUrl), null, credentials, effectiveCap);
    }

    private void configureBindingAndConduit(
            Dispatch<SOAPMessage> dispatch,
            URI endpointUri,
            InetAddress[] pinnedAddrs,
            OlisDecryptedSoapCredentials credentials,
            int effectiveCap) {
        dispatch.getRequestContext().put(BindingProvider.ENDPOINT_ADDRESS_PROPERTY, endpointUri.toString());
        dispatch.getRequestContext().put(BindingProvider.SOAPACTION_USE_PROPERTY, Boolean.TRUE);
        dispatch.getRequestContext().put(BindingProvider.SOAPACTION_URI_PROPERTY,
                OlisSoapEnvelopeCodec.OLIS_SOAP_ACTION);

        if (dispatch instanceof DispatchImpl<?> dispatchImpl
                && dispatchImpl.getClient().getConduit() instanceof HTTPConduit conduit) {
            HTTPClientPolicy policy = new HTTPClientPolicy();
            policy.setConnectionTimeout(credentials.getConnectTimeoutSeconds() * 1000L);
            policy.setReceiveTimeout(credentials.getReadTimeoutSeconds() * 1000L);
            policy.setAutoRedirect(false);
            policy.setAllowChunking(false);
            conduit.setClient(policy);
            conduit.setTlsClientParameters(buildTlsClientParameters(
                    credentials, endpointUri.getHost(), pinnedAddrs));

            BoundedInboundInterceptor capInterceptor = new BoundedInboundInterceptor(effectiveCap);
            dispatchImpl.getClient().getInInterceptors().add(capInterceptor);
            dispatchImpl.getClient().getInFaultInterceptors().add(capInterceptor);
        } else {
            throw new OlisTransportException(
                    "TLS_OR_SIGNATURE_ERROR",
                    "CXF_CONDUIT_UNAVAILABLE",
                    "Apache CXF HTTPConduit is required to enforce OLIS mTLS and response size limits");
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

    /**
     * CXF {@link Phase#RECEIVE} inbound interceptor capping raw HTTP response bytes BEFORE SAAJ
     * or StAX materializes the SOAP XML payload in memory.
     */
    static final class BoundedInboundInterceptor extends AbstractPhaseInterceptor<Message> {

        private final int maxBytes;

        BoundedInboundInterceptor(int maxBytes) {
            super(Phase.RECEIVE);
            this.maxBytes = maxBytes;
        }

        @Override
        public void handleMessage(Message message) throws Fault {
            Object headersObj = message.get(Message.PROTOCOL_HEADERS);
            if (headersObj instanceof Map<?, ?> headers) {
                for (Map.Entry<?, ?> entry : headers.entrySet()) {
                    if (entry.getKey() != null
                            && "content-length".equals(entry.getKey().toString().toLowerCase(Locale.ROOT))
                            && entry.getValue() instanceof List<?> values
                            && !values.isEmpty() && values.get(0) != null) {
                        try {
                            long declaredLen = Long.parseLong(values.get(0).toString().trim());
                            if (declaredLen > maxBytes) {
                                throw new Fault(new OlisTransportException(
                                        "SOAP_RESPONSE_TOO_LARGE",
                                        "RESPONSE_TOO_LARGE",
                                        "OLIS SOAP response Content-Length exceeded configured size cap"));
                            }
                        } catch (NumberFormatException ignored) {
                            // Unparseable header falls through to streaming byte cap below
                        }
                    }
                }
            }
            InputStream raw = message.getContent(InputStream.class);
            if (raw != null) {
                message.setContent(InputStream.class, new BoundedResponseInputStream(raw, maxBytes));
            }
        }
    }

    /** Streaming byte-limit wrapper preventing oversized SOAP responses from entering SAAJ. */
    static final class BoundedResponseInputStream extends FilterInputStream {

        private final long maxBytes;
        private long totalRead;

        BoundedResponseInputStream(InputStream in, long maxBytes) {
            super(in);
            this.maxBytes = maxBytes;
        }

        @Override
        public int read() throws IOException {
            int b = super.read();
            if (b != -1) {
                incrementAndCheck(1);
            }
            return b;
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            int n = super.read(b, off, len);
            if (n > 0) {
                incrementAndCheck(n);
            }
            return n;
        }

        private void incrementAndCheck(int count) {
            totalRead += count;
            if (totalRead > maxBytes) {
                throw new OlisTransportException(
                        "SOAP_RESPONSE_TOO_LARGE",
                        "RESPONSE_TOO_LARGE",
                        "OLIS SOAP inbound stream exceeded configured size cap before SAAJ parsing");
            }
        }
    }
}
