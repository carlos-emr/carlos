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

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.integration.olis.config.OlisTransportException;
import io.github.carlos_emr.carlos.integration.olis.config.OlisValidationException;
import io.github.carlos_emr.carlos.integration.olis.crypto.OlisCredentialVaultException;
import io.github.carlos_emr.carlos.integration.olis.crypto.OlisCredentialVaultService;
import io.github.carlos_emr.carlos.integration.olis.crypto.OlisDecryptedSoapCredentials;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.xml.soap.MessageFactory;
import jakarta.xml.soap.SOAPConstants;
import jakarta.xml.soap.SOAPMessage;
import jakarta.xml.ws.BindingProvider;
import jakarta.xml.ws.Dispatch;
import jakarta.xml.ws.Service;
import jakarta.xml.ws.soap.SOAPBinding;
import java.io.ByteArrayInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketAddress;
import java.net.URI;
import java.net.UnknownHostException;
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
import java.util.function.Function;
import javax.net.ssl.HandshakeCompletedListener;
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

/**
 * Apache CXF SOAP 1.1 transport client for the HL7 interface of Ontario Health's OLIS.
 *
 * <p>Implements document/literal SOAP 1.1 dispatch strictly through Apache CXF
 * ({@link DispatchImpl}, {@link HTTPConduit}, {@link TLSClientParameters}, {@link HTTPClientPolicy})
 * with TLS 1.2/1.3 mutual TLS authentication, pinned CA truststore verification
 * ({@code disableCNCheck = false}) and pre-SAAJ inbound byte-cap enforcement. The query travels in a
 * PKCS#7 signature ({@link OlisSignedMessage}); the interface has no WS-Security header.</p>
 *
 * @since 2026-12-20
 */
public class CxfOlisSoapClient implements OlisSoapTransport {

    private static final Logger LOGGER = MiscUtils.getLogger();
    private static final QName SERVICE_QNAME = new QName(OlisSoapEnvelopeCodec.SERVICE_NS, "OLIS");
    private static final QName PORT_QNAME = new QName(OlisSoapEnvelopeCodec.SERVICE_NS, "OLISSoap");

    private final Clock clock;
    private final Function<String, InetAddress[]> hostResolver;

    /**
     * Constructs the production Apache CXF OLIS SOAP 1.1 client enforcing HTTPS and public IP DNS.
     *
     * @param clock Clock UTC clock
     */
    public CxfOlisSoapClient(Clock clock) {
        this(clock, CxfOlisSoapClient::resolvePublicAddresses);
    }

    /**
     * Package-private constructor for tests, whose stand-in for OLIS answers on this computer.
     *
     * @param clock        Clock UTC clock
     * @param hostResolver Function giving the addresses to connect to for a host name
     */
    CxfOlisSoapClient(Clock clock, Function<String, InetAddress[]> hostResolver) {
        this.clock = Objects.requireNonNull(clock, "clock");
        this.hostResolver = Objects.requireNonNull(hostResolver, "hostResolver");
    }

    @Override
    public OlisSoapResponse send(OlisSoapRequest request, OlisDecryptedSoapCredentials credentials) {
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(credentials, "credentials");

        Instant startedAt = clock.instant();
        URI endpointUri = OlisSoapEndpointValidator.validateEndpointUrl(credentials.getSoapEndpointUrl());
        InetAddress[] pinnedAddrs = hostResolver.apply(endpointUri.getHost());

        int effectiveCap = effectiveResponseCap(credentials.getMaxResponseBytes());
        ExchangeRecorder exchange = new ExchangeRecorder(effectiveCap);
        Exception failure = null;
        try {
            requireUnexpiredCertificate(credentials.getMtlsKeystoreBytes(), credentials.getMtlsPassword(),
                    "CLIENT_CERTIFICATE_EXPIRED");
            requireUnexpiredCertificate(credentials.getWssKeystoreBytes(), credentials.getWssPassword(),
                    "SIGNING_CERTIFICATE_EXPIRED");
            byte[] signedRequest = OlisSignedMessage.sign(
                    OlisSoapEnvelopeCodec.requestMessage(request.hl7Payload()), credentials);
            byte[] requestXml = OlisSoapEnvelopeCodec.serializeDocument(
                    OlisSoapEnvelopeCodec.buildSoap11RequestDocument(request.clientTransactionId(), signedRequest));

            MessageFactory messageFactory = MessageFactory.newInstance(SOAPConstants.SOAP_1_1_PROTOCOL);
            SOAPMessage soapRequest = messageFactory.createMessage(null, new ByteArrayInputStream(requestXml));

            Service service = Service.create(SERVICE_QNAME);
            service.addPort(PORT_QNAME, SOAPBinding.SOAP11HTTP_BINDING, endpointUri.toString());
            Dispatch<SOAPMessage> dispatch = service.createDispatch(PORT_QNAME, SOAPMessage.class, Service.Mode.MESSAGE);

            configureBindingAndConduit(dispatch, endpointUri, pinnedAddrs, credentials, exchange);

            dispatch.invoke(soapRequest);
        } catch (Exception ex) {
            failure = ex;
        }
        long durationMs = Math.max(0L, Duration.between(startedAt, clock.instant()).toMillis());
        return answer(request, credentials, exchange, failure, durationMs);
    }

    /**
     * Decides from what arrived, not from the exception of the SOAP library: that library reports a connection that
     * never stood and an answer that it cannot read as a SOAP fault, too.
     *
     * @throws OlisTransportException when no server answered
     */
    private OlisSoapResponse answer(OlisSoapRequest request, OlisDecryptedSoapCredentials credentials,
            ExchangeRecorder exchange, Exception failure, long durationMs) {
        Integer status = exchange.httpStatus != null ? exchange.httpStatus : OlisFailureCause.httpStatusOf(failure);
        OlisTransportException problem;
        try {
            if (exchange.body != null) {
                OlisSoapReply reply = OlisSoapEnvelopeCodec.parseSoap11Response(exchange.body, exchange.maxBytes);
                return reply.faultCode() != null
                        ? new OlisSoapResponse(false, status, null, null, reply.faultCode(),
                                OlisFailureCause.SOAP_FAULT, durationMs)
                        : new OlisSoapResponse(true, status, null, checkedMessage(request, reply, credentials), null,
                                null, durationMs);
            }
            problem = OlisFailureCause.of(failure, exchange.secured);
        } catch (OlisTransportException ex) {
            problem = ex;
        }
        String category = problem.getErrorCategory();
        String code = problem.getDiagnosticCode();
        if (status != null && status != HttpURLConnection.HTTP_OK) {
            category = OlisFailureCause.HTTP_ERROR;
            code = "HTTP_" + status;
        }
        LOGGER.warn("OLIS query over HL7 failed: category={}, code={}", category, code);
        if (status == null) {
            throw problem;
        }
        return new OlisSoapResponse(false, status, null, null, code, category, durationMs);
    }

    /** Follows the receiving system procedure of the specification (R01.33, 11.5.4), steps 3 to 9. */
    private String checkedMessage(
            OlisSoapRequest request, OlisSoapReply reply, OlisDecryptedSoapCredentials credentials) {
        if (reply.clientTransactionId() == null
                || !request.clientTransactionId().equals(reply.clientTransactionId().trim())) {
            throw answerToAnotherQuery("CLIENT_TRANSACTION_ID");
        }
        String hl7 = OlisSoapEnvelopeCodec.hl7Of(OlisSignedMessage.open(reply.signedData(),
                OlisCredentialVaultService.validateTruststorePem(credentials.getTruststorePem()), clock.instant()));
        // The transaction ID above is outside the signature. MSA-2 repeats it inside, so an older answer that was
        // really signed by OLIS cannot be passed off as the answer to this query.
        if (!OlisSoapEnvelopeCodec.acknowledges(hl7, request.clientTransactionId())) {
            throw answerToAnotherQuery("MESSAGE_CONTROL_ID");
        }
        return hl7;
    }

    private static OlisTransportException answerToAnotherQuery(String code) {
        return new OlisTransportException(OlisFailureCause.REPLY_TRANSACTION_MISMATCH, code,
                "The answer of OLIS was refused: "
                        + OlisFailureCause.inWords(OlisFailureCause.REPLY_TRANSACTION_MISMATCH));
    }

    /** OLIS would refuse the connection or the message, and not always with an alert that names the certificate. */
    private void requireUnexpiredCertificate(byte[] keystoreBytes, char[] password, String code) {
        try {
            Instant expiresAt = OlisCredentialVaultService
                    .loadAndValidateKeyStore(keystoreBytes, password, "keystore").expiresAt();
            if (expiresAt != null && clock.instant().isAfter(expiresAt)) {
                throw new OlisTransportException(OlisFailureCause.CERTIFICATE_EXPIRED, code,
                        "The query was not sent: a certificate of the clinic for OLIS has expired");
            }
        } catch (OlisCredentialVaultException ex) {
            throw new OlisTransportException(OlisFailureCause.TLS_OR_SIGNATURE_ERROR, "CERTIFICATE_UNUSABLE",
                    "A certificate of the OLIS settings could not be used", ex);
        } finally {
            Arrays.fill(keystoreBytes, (byte) 0);
            Arrays.fill(password, '\0');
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
        return buildTlsClientParameters(credentials, null, null, null);
    }

    private TLSClientParameters buildTlsClientParameters(
            OlisDecryptedSoapCredentials credentials, String pinnedHost, InetAddress[] pinnedAddrs,
            HandshakeCompletedListener whenSecured) {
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
                    sslContext.getSocketFactory(), pinnedHost, pinnedAddrs, connectTimeoutMs, whenSecured);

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
                    OlisFailureCause.TLS_OR_SIGNATURE_ERROR,
                    "MTLS_CONFIG_FAILED",
                    "Failed to initialize in-memory mTLS TLSClientParameters for OLIS SOAP",
                    ex);
        } finally {
            Arrays.fill(mtlsBytes, (byte) 0);
            Arrays.fill(mtlsPass, '\0');
        }
    }

    private void configureBindingAndConduit(
            Dispatch<SOAPMessage> dispatch,
            URI endpointUri,
            InetAddress[] pinnedAddrs,
            OlisDecryptedSoapCredentials credentials,
            ExchangeRecorder exchange) {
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
                    credentials, endpointUri.getHost(), pinnedAddrs, event -> exchange.secured = true));

            dispatchImpl.getClient().getInInterceptors().add(exchange);
        } else {
            throw new OlisTransportException(
                    OlisFailureCause.TLS_OR_SIGNATURE_ERROR,
                    "CXF_CONDUIT_UNAVAILABLE",
                    "Apache CXF HTTPConduit is required to enforce OLIS mTLS and response size limits");
        }
    }

    static int effectiveResponseCap(int requestedMaxBytes) {
        return requestedMaxBytes <= 0
                ? OlisSoapEnvelopeCodec.DEFAULT_MAX_RESPONSE_BYTES
                : Math.min(requestedMaxBytes, OlisSoapEnvelopeCodec.HARD_MAX_RESPONSE_BYTES);
    }

    private static InetAddress[] resolvePublicAddresses(String host) {
        try {
            InetAddress[] resolved = InetAddress.getAllByName(host);
            OlisSoapEndpointValidator.validateResolvedAddresses(host, resolved);
            return resolved;
        } catch (UnknownHostException ex) {
            throw OlisFailureCause.of(ex, false);
        } catch (OlisValidationException ex) {
            throw new OlisTransportException(OlisFailureCause.TRANSPORT_ERROR, "ADDRESS_NOT_PUBLIC",
                    "OLIS SOAP endpoint host does not resolve to an allowed public IP", ex);
        }
    }

    /**
     * {@link SSLSocketFactory} wrapper that restricts enabled protocols strictly to TLS 1.2 / TLS 1.3
     * and pins outbound TCP connections to the pre-validated {@link InetAddress} list to prevent
     * DNS-rebinding SSRF TOCTOU races while preserving TLS SNI and HTTPS hostname verification.
     */
    static final class PinnedTlsSocketFactory extends SSLSocketFactory {
        private final SSLSocketFactory delegate;
        private final String pinnedHost;
        private final InetAddress[] pinnedAddrs;
        private final int connectTimeoutMs;
        private final HandshakeCompletedListener whenSecured;

        PinnedTlsSocketFactory(SSLSocketFactory delegate, String pinnedHost, InetAddress[] pinnedAddrs,
                int connectTimeoutMs, HandshakeCompletedListener whenSecured) {
            this.delegate = delegate;
            this.pinnedHost = pinnedHost;
            this.pinnedAddrs = pinnedAddrs != null ? pinnedAddrs.clone() : null;
            this.connectTimeoutMs = connectTimeoutMs;
            this.whenSecured = whenSecured;
        }

        @Override
        public String[] getDefaultCipherSuites() {
            return delegate.getDefaultCipherSuites();
        }

        @Override
        public String[] getSupportedCipherSuites() {
            return delegate.getSupportedCipherSuites();
        }

        /**
         * The JDK's HTTPS client connects such a socket by the host name and wraps it in TLS afterwards. The host
         * must not be looked up again there, because the second answer has not been checked.
         */
        @Override
        @SuppressFBWarnings(
                value = "UNENCRYPTED_SOCKET",
                justification = "Pre-TLS unconnected socket pinned to validated IP; JDK HTTPS client immediately layers TLS via createSocket(Socket, host, port, autoClose)")
        public Socket createSocket() throws IOException {
            if (pinnedAddrs == null || pinnedAddrs.length == 0) {
                return delegate.createSocket();
            }
            return new Socket() {
                @Override
                public void connect(SocketAddress endpoint, int timeout) throws IOException {
                    super.connect(new InetSocketAddress(
                            pinnedAddrs[0], ((InetSocketAddress) endpoint).getPort()), timeout);
                }
            };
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

        private SSLSocket harden(SSLSocket socket, String host) {
            if (whenSecured != null) {
                socket.addHandshakeCompletedListener(whenSecured);
            }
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

    /**
     * What is known of one exchange. As a CXF {@link Phase#RECEIVE} inbound interceptor it keeps the HTTP status and
     * the raw answer, capping the bytes BEFORE SAAJ or StAX materializes the SOAP XML payload in memory.
     */
    private static final class ExchangeRecorder extends AbstractPhaseInterceptor<Message> {

        private final int maxBytes;
        /** The TLS handshake is complete: from here on the query may have reached OLIS. */
        private volatile boolean secured;
        private Integer httpStatus;
        private byte[] body;

        ExchangeRecorder(int maxBytes) {
            super(Phase.RECEIVE);
            this.maxBytes = maxBytes;
        }

        @Override
        public void handleMessage(Message message) throws Fault {
            httpStatus = (Integer) message.get(Message.RESPONSE_CODE);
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
                                        OlisFailureCause.RESPONSE_TOO_LARGE,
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
                try {
                    body = new BoundedResponseInputStream(raw, maxBytes).readAllBytes();
                } catch (IOException ex) {
                    throw new Fault(ex);
                }
                message.setContent(InputStream.class, new ByteArrayInputStream(body));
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
                        OlisFailureCause.RESPONSE_TOO_LARGE,
                        "RESPONSE_TOO_LARGE",
                        "OLIS SOAP inbound stream exceeded configured size cap before SAAJ parsing");
            }
        }
    }
}
