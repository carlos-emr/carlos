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
import jakarta.xml.soap.SOAPMessage;
import jakarta.xml.ws.BindingProvider;
import jakarta.xml.ws.Dispatch;
import jakarta.xml.ws.Service;
import jakarta.xml.ws.soap.SOAPBinding;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.InetAddress;
import java.net.URI;
import java.security.KeyStore;
import java.security.cert.X509Certificate;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import javax.net.ssl.KeyManager;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.xml.namespace.QName;
import org.apache.cxf.configuration.jsse.TLSClientParameters;
import org.apache.cxf.jaxws.DispatchImpl;
import org.apache.cxf.transport.http.HTTPConduit;
import org.apache.cxf.transports.http.configuration.HTTPClientPolicy;
import org.apache.logging.log4j.Logger;
import org.apache.wss4j.common.WSEncryptionPart;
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
 * {@link Merlin}) with TLS 1.2+ mutual TLS authentication, pinned CA truststore verification
 * ({@code disableCNCheck = false}), and zero Axis2 or raw JDK {@code HttpClient} dependencies.</p>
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
        if (enforcePublicDns) {
            validateDnsAddresses(endpointUri.getHost());
        }

        try {
            Document unsignedDoc = OlisSoapEnvelopeCodec.buildSoap11RequestDocument(request);
            Document signedDoc = signSoapDocument(unsignedDoc, credentials);
            byte[] signedXml = OlisSoapEnvelopeCodec.serializeDocument(signedDoc);

            MessageFactory messageFactory = MessageFactory.newInstance(SOAPConstants.SOAP_1_1_PROTOCOL);
            SOAPMessage soapRequest = messageFactory.createMessage(null, new ByteArrayInputStream(signedXml));

            Service service = Service.create(SERVICE_QNAME);
            service.addPort(PORT_QNAME, SOAPBinding.SOAP11HTTP_BINDING, endpointUri.toString());
            Dispatch<SOAPMessage> dispatch = service.createDispatch(PORT_QNAME, SOAPMessage.class, Service.Mode.MESSAGE);

            configureBindingAndConduit(dispatch, endpointUri.toString(), credentials);

            SOAPMessage soapResponse = dispatch.invoke(soapRequest);
            ByteArrayOutputStream respOut = new ByteArrayOutputStream();
            soapResponse.writeTo(respOut);
            long durationMs = Math.max(0L, Duration.between(startedAt, clock.instant()).toMillis());
            return OlisSoapEnvelopeCodec.parseSoap11Response(
                    respOut.toByteArray(), credentials.getMaxResponseBytes(), 200, durationMs);
        } catch (OlisTransportException ex) {
            throw ex;
        } catch (Exception ex) {
            LOGGER.warn("OLIS CXF SOAP transport invocation failed: {}", ex.getClass().getSimpleName());
            throw classifyTransportException(ex);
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
            signature.setSignatureAlgorithm(WSConstants.RSA_SHA256);
            signature.setDigestAlgo(WSConstants.SHA256);
            signature.getParts().addAll(List.of(
                    new WSEncryptionPart("Timestamp", WSConstants.WSU_NS, ""),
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
     * Builds hardened Apache CXF {@link TLSClientParameters} configured for TLS 1.2+, strict CN/SAN
     * hostname verification ({@code disableCNCheck = false}), in-memory mTLS client key managers,
     * and in-memory pinned CA trust managers.
     *
     * @param credentials OlisDecryptedSoapCredentials decrypted mTLS keystore and CA truststore PEM
     * @return TLSClientParameters configured CXF TLS client parameters
     */
    public TLSClientParameters buildTlsClientParameters(OlisDecryptedSoapCredentials credentials) {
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

            TLSClientParameters tlsParams = new TLSClientParameters();
            tlsParams.setSecureSocketProtocol("TLSv1.2");
            tlsParams.setDisableCNCheck(false);
            tlsParams.setKeyManagers(keyManagers);
            tlsParams.setTrustManagers(trustManagers);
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

    private void configureBindingAndConduit(
            Dispatch<SOAPMessage> dispatch,
            String endpointUrl,
            OlisDecryptedSoapCredentials credentials) {
        dispatch.getRequestContext().put(BindingProvider.ENDPOINT_ADDRESS_PROPERTY, endpointUrl);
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
            conduit.setTlsClientParameters(buildTlsClientParameters(credentials));
        }
    }

    private void validateDnsAddresses(String host) {
        try {
            InetAddress[] resolved = InetAddress.getAllByName(host);
            OlisSoapEndpointValidator.validateResolvedAddresses(host, resolved);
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
