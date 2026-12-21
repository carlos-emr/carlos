/**
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for
 * Magenta Health
 * Toronto, Ontario, Canada
 */
package io.github.carlos_emr.carlos.integration.ebs.client.ng;

import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.security.KeyStore;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicBoolean;

import javax.net.ssl.TrustManagerFactory;
import javax.xml.namespace.QName;
import jakarta.xml.soap.SOAPElement;
import jakarta.xml.soap.SOAPFactory;
import jakarta.xml.ws.BindingProvider;
import jakarta.xml.ws.soap.SOAPBinding;

import org.apache.cxf.Bus;
import org.apache.cxf.attachment.AttachmentDeserializer;
import org.apache.cxf.binding.soap.SoapFault;
import org.apache.cxf.binding.soap.SoapMessage;
import org.apache.cxf.configuration.jsse.TLSClientParameters;
import org.apache.cxf.endpoint.Client;
import org.apache.cxf.frontend.ClientProxy;
import org.apache.cxf.headers.Header;
import org.apache.cxf.jaxws.JaxWsProxyFactoryBean;
import org.apache.cxf.rt.security.utils.SecurityUtils;
import org.apache.cxf.transport.http.HTTPConduit;
import org.apache.cxf.transports.http.configuration.HTTPClientPolicy;
import org.apache.cxf.ws.security.SecurityConstants;
import org.apache.cxf.ws.security.wss4j.WSS4JOutInterceptor;
import org.apache.cxf.ws.security.wss4j.WSS4JUtils;
import org.apache.wss4j.common.crypto.Crypto;
import org.apache.wss4j.common.crypto.CryptoFactory;
import org.apache.wss4j.common.ext.WSSecurityException;
import org.apache.wss4j.dom.WSConstants;
import org.apache.wss4j.dom.handler.RequestData;
import org.apache.wss4j.dom.handler.WSHandlerConstants;
import org.apache.xml.security.exceptions.AlgorithmAlreadyRegisteredException;
import org.apache.xml.security.transforms.Transform;
import org.apache.xml.security.transforms.InvalidTransformException;
import org.apache.xml.security.utils.resolver.ResourceResolver;

import ca.ontario.health.ebs.idp.IdpHeader;

/**
 * Client that encapsulates MCEDT service access.
 * 
 * <h3>Implementation Details</h3>
 * 
 * MCEDT service operates under IPD (Identity Provider Model) authentication
 * model. This means that the sender must use public key technology to sign the
 * SOAP headers and body. The signing certificate can be any available
 * certificate and can be self-signed. If any response data is specified to be
 * encrypted, at least AES128-CBC symmetric encryption algorithm with the public
 * key belonging to the signer of the initial SOAP request must be used.
 * 
 * <p/>
 * 
 * The SOAP message must contain the EBS and IDP headers in the SOAP message
 * header with the user name and password (for the Go-Secure IDP in a
 * WS-Security username token). The SOAP headers and body are then digitally
 * signed to guarantee message integrity and source.
 * 
 * <p/>
 * 
 * If any request data is specified to be encrypted, by the specific www
 * service, it will use the public key of the EBS system. SOAP must be signed
 * with a Timestamp element for each message TTL for the SOAP message
 * will be 10 minutes. Each message must also include the Username token.
 * 
 * <p/>
 * 
 * EBS SOAP header must contains the software conformance key and the service
 * requester
 * audit ID. Security header must be specified with "must understand" flag set
 * to 1
 * 
 * <p/>
 *
 * The service requester must sign all headers and the body using a certificate
 * issued by an issuer approved by MHLTC. The signature must meet the following requirements:
 * Identifier Type
 * - Key Identifier Type: Binary Security Token, Direct Reference Signature
 * - Signature Canonicalization: Inclusive Canonicalization
 */
public class EdtClientBuilder {

    private static final String DEFAULT_CLIENT_KEYSTORE = "clientKeystore.properties";

    // EBS and IDP SOAP header element names and namespaces
    private static final String TAG_NAME_EBS                      = "EBS";
    private static final String TAG_NAME_SOFTWARE_CONFORMANCE_KEY = "SoftwareConformanceKey";
    private static final String TAG_NAME_AUDIT_ID                 = "AuditId";
    private static final String TAG_NAME_IDP                      = "IDP";
    private static final String TAG_NAME_SERVICE_USER_MUID        = "ServiceUserMUID";
    private static final String NS_EBS                            = "http://ebs.health.ontario.ca/";
    private static final String NS_IDP                            = "http://idp.ebs.health.ontario.ca/";

    private static final QName QNAME_EBS = new QName(NS_EBS, TAG_NAME_EBS, "ebs");
    private static final QName QNAME_IDP = new QName(NS_IDP, TAG_NAME_IDP, "idp");

    // Directives for which SOAP parts to sign
    private static final String SIGNED_MESSAGE_ELEMENTS =
        "{Element}{" + NS_EBS + "}EBS;" +
        "{Element}{" + NS_IDP + "}IDP;" +
        "{Element}{http://docs.oasis-open.org/wss/2004/01/"
            + "oasis-200401-wss-wssecurity-utility-1.0.xsd}Timestamp;" +
        "{Element}{http://schemas.xmlsoap.org/soap/envelope/}Body;";

    private static final AtomicBoolean isInitialized = new AtomicBoolean(false);
    private String clientKeystore = DEFAULT_CLIENT_KEYSTORE;

    protected EdtClientBuilderConfig config;

    /**
     * Creates a new builder and registers the attachment resolver
     * necessary for handling custom transforms.
     */
    public EdtClientBuilder() {
        registerAttachmentResolver();
    }

    /**
     * Creates a new builder with the given configuration.
     *
     * @param config user-specified builder configuration
     */
    public EdtClientBuilder(EdtClientBuilderConfig config) {
        this();
        setConfig(config);
    }

    /**
     * @return the current builder configuration
     */
    public EdtClientBuilderConfig getConfig() {
        return config;
    }

    /**
     * @param config the configuration to use for building clients
     */
    public void setConfig(EdtClientBuilderConfig config) {
        this.config = config;
    }

    /**
     * Builds and configures a SOAP client of the given service interface.
     * <p>
     * Steps performed:
     * <ol>
     *   <li>Create proxy via JaxWsProxyFactoryBean</li>
     *   <li>Configure SSL/TLS settings</li>
     *   <li>Install WS-Security in/out interceptors</li>
     *   <li>Enable MTOM on the SOAPBinding if requested</li>
     *   <li>Set HTTP timeouts</li>
     *   <li>Add custom EBS/IDP headers</li>
     * </ol>
     *
     * @param <T>         the service interface
     * @param clientClass the service interface class
     * @return a configured proxy implementing the interface
     */
    public <T> T build(Class<T> clientClass) {
        T port = newDelegate(clientClass);

        Client client = ClientProxy.getClient(port);
        // Configure TLS with the JVM's trusted certificate authorities.
        configureSsl((HTTPConduit) client.getConduit());

        // Add sec interceptors
        configureOutInterceptor(client);
        configureInInterceptor(client);

        // Enable MTOM on SOAPBinding if configured
        BindingProvider bp = (BindingProvider) port;
        // EBS needs URLConnection's TLS protocol handling and socket read timeout,
        // including while receiving signed/encrypted MTOM bodies. Keep this per
        // client: unrelated CXF clients must retain their default transport.
        bp.getRequestContext().put("use.async.http.conduit", Boolean.FALSE);
        bp.getRequestContext().put("force.urlconnection.http.conduit", Boolean.TRUE);
        SOAPBinding sb = (SOAPBinding) bp.getBinding();
        if (getConfig().isMtomEnabled()) {
            sb.setMTOMEnabled(true);
            // Preserve client-side MTOM/SwA response attachment bounds for Ontario MOH EDT
            // downloads independent of the inbound server CXF bus's attachment-max-count=0
            // hardening (issues #6676 / #6854).
            client.getEndpoint().put(AttachmentDeserializer.ATTACHMENT_MAX_COUNT,
                    AttachmentDeserializer.DEFAULT_ATTACHMENT_MAX_COUNT);
            client.getEndpoint().put(AttachmentDeserializer.ATTACHMENT_MAX_SIZE,
                    AttachmentDeserializer.DEFAULT_ATTACHMENT_MAX_SIZE);
            client.getEndpoint().put(AttachmentDeserializer.ATTACHMENT_MEMORY_THRESHOLD,
                    AttachmentDeserializer.THRESHOLD);
        }

        // Configure HTTP timeouts
        bp.getRequestContext().put("com.sun.xml.internal.webserv.request.timeout", 240_000);
        HTTPConduit conduit = (HTTPConduit) client.getConduit();
        HTTPClientPolicy policy = new HTTPClientPolicy();
        policy.setConnectionTimeout(100_000);
        policy.setReceiveTimeout(240_000);
        conduit.setClient(policy);

        // Point WS-Security signature properties to our keystore
        bp.getRequestContext().put("signaturePropFile", clientKeystore);
        bp.getRequestContext().put(SecurityConstants.PASSWORD_ENCRYPTOR_INSTANCE,
                PlaintextCryptoPasswordEncryptor.INSTANCE);

        // Add EBS/IDP SOAP headers
        try {
            configureHeaderList(bp);
        } catch (Exception e) {
            throw new RuntimeException("Unable to configure EBS/IDP headers", e);
        }

        return port;
    }

    /**
     * Creates the actual JAX-WS proxy for the service interface.
     */
    @SuppressWarnings("unchecked")
    protected <T> T newDelegate(Class<T> clientClass) {
        JaxWsProxyFactoryBean factory = new JaxWsProxyFactoryBean();
        var beans = SpringUtils.getBeanFactory();
        if (beans != null && beans.containsBean("ebsOutboundBus")) {
            factory.setBus(beans.getBean("ebsOutboundBus", Bus.class));
        }
        factory.setServiceClass(clientClass);
        factory.setAddress(getConfig().getServiceUrl());
        return (T) factory.create();
    }

    /**
     * Adds the EBS and IDP SOAP headers (AuditId, SoftwareConformanceKey, ServiceUserMUID).
     */
    protected void configureHeaderList(BindingProvider bp) throws Exception {
        SOAPFactory sf = SOAPFactory.newInstance();

        // Build <ebs:EBS> header
        SOAPElement ebs = sf.createElement(QNAME_EBS);
        SOAPElement scKey = sf.createElement(TAG_NAME_SOFTWARE_CONFORMANCE_KEY);
        scKey.setTextContent(getConfig().getConformanceKey());
        ebs.addChildElement(scKey);

        SOAPElement audit = sf.createElement(TAG_NAME_AUDIT_ID);
        audit.setTextContent(getConfig().getAuditId());
        ebs.addChildElement(audit);

        // Build <idp:IDP> header
        SOAPElement idp = sf.createElement(QNAME_IDP);
        SOAPElement muid = sf.createElement(TAG_NAME_SERVICE_USER_MUID);
        muid.setTextContent(getConfig().getServiceId());
        idp.addChildElement(muid);

        List<Header> headers = new ArrayList<>();
        headers.add(new Header(QNAME_EBS, ebs));
        headers.add(new Header(QNAME_IDP, idp));
        bp.getRequestContext().put(Header.HEADER_LIST, headers);
    }

    /**
     * Installs inbound interceptors: payload-free diagnostics, attachment caching and WS-Security.
     */
    protected void configureInInterceptor(Client client) {
        if (getConfig().isLoggingRequired()) {
            client.getEndpoint().getInInterceptors().add(new DownloadInInterceptor());
        }

        // Cache attachments for later processing
        client.getEndpoint().getInInterceptors().add(new AttachmentCachingInterceptor());

        // Apply WS-Security in interceptor
        client.getEndpoint().getInInterceptors().add(new DynamicWSS4JInInterceptor(this));

        client.getEndpoint().getInInterceptors().add(new AttachmentCleanupInterceptor());
        // A valid SOAP Fault switches chains without invoking normal-chain handleFault callbacks.
        client.getEndpoint().getInFaultInterceptors().add(new AttachmentCleanupInterceptor());
    }

    /**
     * Builds the property map for the inbound WS-Security interceptor.
     */
    protected Map<String, Object> newWSSInInterceptorConfiguration() {
        Map<String, Object> props = new HashMap<>();
        props.put(WSHandlerConstants.ACTION, getCxfInHandlerDirectives());
        props.put(WSHandlerConstants.PW_CALLBACK_REF, newCallback());
        props.put(WSHandlerConstants.PASSWORD_ENCRYPTOR_INSTANCE, PlaintextCryptoPasswordEncryptor.INSTANCE);
        
        // Decryption properties - more explicit in CXF 3.5+
        props.put(WSHandlerConstants.DEC_PROP_FILE, clientKeystore);
        props.put(WSHandlerConstants.DEC_PROP_REF_ID, "decryptionProperties");
        props.put("decryptionProperties", loadKeystoreProperties());
        
        // Algorithm support
        props.put(WSHandlerConstants.ALLOW_RSA15_KEY_TRANSPORT_ALGORITHM, "true");
        props.put(WSHandlerConstants.ENC_SYM_ALGO, "http://www.w3.org/2001/04/xmlenc#aes128-cbc");
        props.put(WSHandlerConstants.ENC_KEY_TRANSPORT, "http://www.w3.org/2001/04/xmlenc#rsa-1_5");
        
        // MTOM settings
        props.put(WSHandlerConstants.STORE_BYTES_IN_ATTACHMENT, "false");
        props.put(WSHandlerConstants.EXPAND_XOP_INCLUDE, "false");
        
        return props;
    }

    /**
     * Installs outbound interceptors: payload-free diagnostics and WS-Security signing/encryption.
     */
    protected void configureOutInterceptor(Client client) {
        if (getConfig().isLoggingRequired()) {
            client.getEndpoint().getOutInterceptors().add(DownloadInInterceptor.outbound());
        }
        client.getEndpoint().getOutInterceptors().add(newWSSOutInterceptor());
    }

    WSS4JOutInterceptor newWSSOutInterceptor() {
        WSS4JOutInterceptor interceptor = new WSS4JOutInterceptor(newWSSOutInterceptorConfiguration()) {
            @Override
            protected Crypto loadCryptoFromPropertiesFile(String filename, RequestData request)
                    throws WSSecurityException {
                ClassLoader loader = getClassLoader();
                SoapMessage message = (SoapMessage) request.getMsgContext();
                Properties properties = resolveSignatureProperties(message, filename, loader);
                try {
                    return CryptoFactory.getInstance(properties, loader, getPasswordEncryptor(request));
                } catch (WSSecurityException failure) {
                    if (failure.getCause() instanceof PlaintextCryptoPasswordEncryptor.EncryptedPasswordException refusal) {
                        // CXF turns ordinary WSSecurityExceptions into a generic SOAP fault.
                        throw new SoapFault(refusal.getMessage(), refusal, message.getVersion().getSender());
                    }
                    throw failure;
                }
            }
        };
        // Keep the standard CXF ID so other interceptors can order themselves after signing.
        interceptor.setId(WSS4JOutInterceptor.class.getName());
        return interceptor;
    }

    private static Properties resolveSignatureProperties(SoapMessage message, String filename, ClassLoader loader)
            throws WSSecurityException {
        Properties properties = null;
        try {
            properties = WSS4JUtils.getProps(filename, SecurityUtils.loadResource(message, filename));
        } catch (IllegalArgumentException ignored) {
            // WSS4J also accepts filesystem paths that CXF cannot parse as a URI.
        }
        // Keep both resource lookups. CXF's built-in fallback also retries Crypto creation with a null encryptor.
        return properties != null ? properties : CryptoFactory.getProperties(filename, loader);
    }

    /**
     * Builds the property map for the outbound WS-Security interceptor.
     */
    protected Map<String, Object> newWSSOutInterceptorConfiguration() {
        Map<String, Object> props = new HashMap<>();
        props.put(WSHandlerConstants.MUST_UNDERSTAND, "1");
        props.put(WSHandlerConstants.ACTION, getCxfOutHandlerDirectives());
        props.put(WSHandlerConstants.USER, getConfig().getKeystoreUser());
        props.put(WSHandlerConstants.PASSWORD_TYPE, WSConstants.PW_TEXT);
        props.put(WSHandlerConstants.PW_CALLBACK_REF, newCallback());
        props.put(WSHandlerConstants.PASSWORD_ENCRYPTOR_INSTANCE, PlaintextCryptoPasswordEncryptor.INSTANCE);
        props.put(WSHandlerConstants.SIGNATURE_PARTS, SIGNED_MESSAGE_ELEMENTS);
        props.put(WSHandlerConstants.SIG_PROP_FILE, clientKeystore);
        props.put(WSHandlerConstants.SIG_KEY_ID, "DirectReference");
        props.put(WSHandlerConstants.STORE_BYTES_IN_ATTACHMENT, "0");
        props.put(WSHandlerConstants.EXPAND_XOP_INCLUDE, "0");
        return props;
    }

    protected String getCxfInHandlerDirectives() {
        return WSHandlerConstants.TIMESTAMP + " "
             + WSHandlerConstants.SIGNATURE + " "
             + WSHandlerConstants.ENCRYPTION;  // This means "decrypt incoming encrypted content"
    }

    /**
     * @return WS-Security directives for username token, timestamp, and signature
     */
    protected String getCxfOutHandlerDirectives() {
        return WSHandlerConstants.USERNAME_TOKEN + " "
             + WSHandlerConstants.TIMESTAMP     + " "
             + WSHandlerConstants.SIGNATURE;
    }

    /**
     * @return callback for retrieving passwords during WS-Security processing
     */
    protected ClientPasswordCallback newCallback() {
        return new ClientPasswordCallback(
            getConfig().getUserNameTokenUser(),
            getConfig().getUserNameTokenPassword(),
            getConfig().getKeystoreUser(),
            getConfig().getKeystorePassword()
        );
    }

    /**
     * Creates an IDP header object for the given user MUID.
     */
    public static IdpHeader createIdpHeader(String userMuid) {
        IdpHeader header = new IdpHeader();
        header.setServiceUserMUID(userMuid);
        return header;
    }

    /**
     * Configures SSL/TLS parameters on the HTTPConduit using the JVM default
     * trust store (cacerts). This trusts certificates signed by standard public
     * CAs. If EDT/MCEDT endpoints use a private CA, import its certificate into
     * the JVM trust store or configure a custom trust store via system properties
     * (javax.net.ssl.trustStore / javax.net.ssl.trustStorePassword).
     */
    public static void configureSsl(HTTPConduit conduit) {
        try {
            TLSClientParameters tls = conduit.getTlsClientParameters();
            if (tls == null) {
                tls = new TLSClientParameters();
            }
            TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            tmf.init((KeyStore) null);
            tls.setTrustManagers(tmf.getTrustManagers());
            tls.setSecureSocketProtocol("TLS");
            conduit.setTlsClientParameters(tls);
        } catch (Exception e) {
            throw new RuntimeException("Failed to configure SSL trust for EDT client", e);
        }
    }

    /**
     * Allows overriding the client keystore filename for this EDT client builder instance.
     * This method sets the keystore path used for client certificate authentication in EDT
     * service connections. Each EdtClientBuilder instance maintains its own keystore path
     * to prevent race conditions when multiple EDT services (MCEDT, HCV) are used concurrently.
     *
     * @param filename String the client keystore filename or URL path (e.g., "file:/path/to/keystore.properties")
     * @since 2026-01-29
     */
    public void setClientKeystoreFilename(String filename) {
        this.clientKeystore = filename;
    }


    /**
     * Registers the attachment resolver and transform for custom MTOM handling.
     * Ensures registration only happens once.
     */
    private static void registerAttachmentResolver() {
        if (isInitialized.compareAndSet(false, true)) {
            ResourceResolver.register(new AttachmentResolverSpi(), true);
            try {
                Transform.register(
                    TransformAttachmentCiphertext.TRANSFORM_ATTACHMENT_CIPHERTEXT,
                    TransformAttachmentCiphertext.class
                );
            } catch (AlgorithmAlreadyRegisteredException | InvalidTransformException e) {
                // ignore if already registered or invalid transform
            }
        }
    }

    // FindSecBugs PATH_TRAVERSAL_IN: path derived from trusted configuration/constant/DB value, not user-controllable input
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path derived from trusted configuration/constant/DB value, not user-controllable input")
    private Properties loadKeystoreProperties() {
        Properties props = new Properties();

        // Normalize path if it starts with "file:" to strip that prefix
        String normalizedPath = clientKeystore;
        if (normalizedPath != null && normalizedPath.startsWith("file:")) {
            normalizedPath = normalizedPath.substring("file:".length());
        }

        // First try as classpath resource
        try (InputStream is = getClass().getClassLoader().getResourceAsStream(clientKeystore)) {
            if (is != null) {
                props.load(is);
                return props;
            }
        } catch (Exception e) {
            // Log or ignore this because we will try filesystem next
        }

        // If classpath resource not found, try filesystem
        try (InputStream is = new FileInputStream(PathValidationUtils.resolveTrustedPath(new File(normalizedPath)))) {
            props.load(is);
            return props;
        } catch (Exception e) {
            throw new RuntimeException("Failed to load keystore properties from either classpath or file system: " + clientKeystore, e);
        }
    }
}
