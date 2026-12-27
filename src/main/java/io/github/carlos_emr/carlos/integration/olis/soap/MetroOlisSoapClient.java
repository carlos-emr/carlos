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

import com.sun.xml.ws.api.message.Packet;
import com.sun.xml.ws.api.pipe.Codec;
import com.sun.xml.ws.api.pipe.ContentType;
import com.sun.xml.ws.developer.JAXWSProperties;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.integration.MetroHttpsTransport;
import io.github.carlos_emr.carlos.integration.olis.config.OlisTransportException;
import io.github.carlos_emr.carlos.integration.olis.config.OlisValidationException;
import io.github.carlos_emr.carlos.integration.olis.crypto.OlisCredentialVaultException;
import io.github.carlos_emr.carlos.integration.olis.crypto.OlisCredentialVaultService;
import io.github.carlos_emr.carlos.integration.olis.crypto.OlisDecryptedSoapCredentials;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.xml.SoapMediaType;
import jakarta.activation.MimeType;
import jakarta.activation.MimeTypeParseException;
import jakarta.xml.soap.MessageFactory;
import jakarta.xml.soap.SOAPConstants;
import jakarta.xml.soap.SOAPMessage;
import jakarta.xml.ws.BindingProvider;
import jakarta.xml.ws.Service;
import jakarta.xml.ws.soap.SOAPBinding;
import java.io.ByteArrayInputStream;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketAddress;
import java.net.URI;
import java.net.URL;
import java.net.UnknownHostException;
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
import java.util.function.Function;
import javax.net.ssl.HandshakeCompletedListener;
import javax.net.ssl.HttpsURLConnection;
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
import org.apache.logging.log4j.Logger;
import org.xml.sax.InputSource;

/**
 * Metro SOAP 1.1 client for Ontario Health OLIS. The query travels in a PKCS#7 signature
 * ({@link OlisSignedMessage}) over mutually authenticated TLS. The reply is bounded before XML parsing.
 *
 * @since 2026-12-20
 */
public final class MetroOlisSoapClient implements OlisSoapTransport {

    private static final Logger LOGGER = MiscUtils.getLogger();
    private static final QName SERVICE_QNAME = new QName(OlisSoapEnvelopeCodec.SERVICE_NS, "OLIS");
    private static final QName PORT_QNAME = new QName(OlisSoapEnvelopeCodec.SERVICE_NS, "OLISSoap");

    private final Clock clock;
    private final Function<String, InetAddress[]> hostResolver;

    /**
     * Constructs the production Metro OLIS SOAP 1.1 client enforcing HTTPS and public IP DNS.
     *
     * @param clock Clock UTC clock
     */
    public MetroOlisSoapClient(Clock clock) {
        this(clock, MetroOlisSoapClient::resolvePublicAddresses);
    }

    /**
     * Package-private constructor for tests, whose stand-in for OLIS answers on this computer.
     *
     * @param clock        Clock UTC clock
     * @param hostResolver Function giving the addresses to connect to for a host name
     */
    MetroOlisSoapClient(Clock clock, Function<String, InetAddress[]> hostResolver) {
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
        ExchangeRecorder exchange = new ExchangeRecorder(endpointUri, effectiveCap);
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

            Service service = exchange.create(null, SERVICE_QNAME);
            service.addPort(PORT_QNAME, SOAPBinding.SOAP11HTTP_BINDING, endpointUri.toString());
            var dispatch = service.createDispatch(PORT_QNAME, SOAPMessage.class, Service.Mode.MESSAGE);
            try (var ignored = (Closeable) dispatch) {
                var context = dispatch.getRequestContext();
                context.put(BindingProvider.SOAPACTION_USE_PROPERTY, true);
                context.put(BindingProvider.SOAPACTION_URI_PROPERTY, OlisSoapEnvelopeCodec.OLIS_SOAP_ACTION);
                context.put(JAXWSProperties.CONNECT_TIMEOUT,
                        Math.multiplyExact(credentials.getConnectTimeoutSeconds(), 1000));
                context.put(JAXWSProperties.REQUEST_TIMEOUT,
                        Math.multiplyExact(credentials.getReadTimeoutSeconds(), 1000));
                context.put(JAXWSProperties.SSL_SOCKET_FACTORY, tlsSocketFactory(
                        credentials, endpointUri.getHost(), pinnedAddrs, event -> exchange.secured = true));
                dispatch.invoke(soapRequest);
            }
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
        Integer status = exchange.httpStatus;
        OlisTransportException problem;
        try {
            OlisSoapReply reply = exchange.reply;
            if (reply != null && reply.faultCode() != null) {
                return new OlisSoapResponse(false, status, null, null, reply.faultCode(),
                        OlisFailureCause.SOAP_FAULT, durationMs);
            }
            // The recorder reads the entity before Metro validates it. Only a completed dispatch can deliver HL7.
            if (reply != null && status == HttpURLConnection.HTTP_OK && failure == null) {
                return new OlisSoapResponse(true, status, null, checkedMessage(request, reply, credentials), null,
                        null, durationMs);
            }
            problem = exchange.overLimit()
                    ? new OlisTransportException(OlisFailureCause.RESPONSE_TOO_LARGE, "RESPONSE_TOO_LARGE",
                            "OLIS SOAP response exceeded configured size cap")
                    : OlisFailureCause.of(failure, exchange.secured);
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

    /** Restrict TLS to the configured client identity, validated addresses and trusted authorities. */
    SSLSocketFactory tlsSocketFactory(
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
            return new PinnedTlsSocketFactory(
                    sslContext.getSocketFactory(), pinnedHost, pinnedAddrs, connectTimeoutMs, whenSecured);
        } catch (OlisTransportException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new OlisTransportException(
                    OlisFailureCause.TLS_OR_SIGNATURE_ERROR,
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

    /** Metro and the bounded reader must interpret the same SOAP 1.1 media type. */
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

    /** One per dispatch. Retain the status even if Metro cannot decode a SOAP response. */
    private static final class ExchangeRecorder extends MetroHttpsTransport {
        /** After the handshake, a lost answer can mean the override has already reached OLIS. */
        private volatile boolean secured;
        private HttpsURLConnection connection;
        private Integer httpStatus;
        private OlisSoapReply reply;

        ExchangeRecorder(URI endpoint, int maxBytes) {
            super(endpoint, maxBytes);
        }

        @Override
        protected Codec codec(Codec original) {
            return new OlisCodec(original);
        }

        @Override
        protected HttpsURLConnection openHttpsConnection(URL url) throws IOException {
            connection = super.openHttpsConnection(url);
            return connection;
        }

        @Override
        protected ResponseCache cache(Packet request) throws IOException {
            // Record the headers before the transport checks encoding and obtains the response stream.
            httpStatus = connection.getResponseCode();
            // A response confirms the handshake even if its asynchronous listener has not run yet.
            secured = true;
            return super.cache(request);
        }

        @Override
        protected InputStream readBody(ResponseCache cache, int status, InputStream input, long length)
                throws IOException {
            // An interim acknowledgement or gateway error never completes a query, even with a valid payload.
            if (status != HttpURLConnection.HTTP_OK && status != HttpURLConnection.HTTP_INTERNAL_ERROR) {
                try (input) {
                    throw new OlisTransportException(OlisFailureCause.HTTP_ERROR, "HTTP_" + status,
                            "Unexpected OLIS HTTP status");
                }
            }
            // The OLIS cache is entirely in memory. Parse the actual bounded entity, then replay it for Metro.
            InputStream replay = super.readBody(cache, status, input, length);
            if (replay.available() == 0) {
                throw new OlisTransportException("SOAP_EMPTY_RESPONSE", "EMPTY_RESPONSE",
                        "OLIS SOAP response body was empty");
            }
            try {
                String type = SoapMediaType.normalize(connection.getContentType());
                MimeType media = new MimeType(type == null ? "" : type);
                if (!"text/xml".equals(media.getBaseType())) {
                    throw new MimeTypeParseException();
                }
                replay.mark((int) cap);
                InputSource source = new InputSource(replay);
                source.setEncoding(media.getParameter("charset"));
                reply = OlisSoapEnvelopeCodec.readBoundedResponse(source);
                replay.reset();
                return replay;
            } catch (MimeTypeParseException ex) {
                throw new OlisTransportException("SOAP_INVALID_ENVELOPE", "INVALID_CONTENT_TYPE",
                        "Expected a SOAP 1.1 response from OLIS");
            }
        }
    }
}
