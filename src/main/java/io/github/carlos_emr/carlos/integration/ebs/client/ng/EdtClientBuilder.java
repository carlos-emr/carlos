/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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

import ca.ontario.health.ebs.idp.IdpHeader;
import ca.ontario.health.edt.EDTDelegate;
import ca.ontario.health.edt.EDTService;
import ca.ontario.health.hcv.HCValidation;
import ca.ontario.health.hcv.HCValidationService;
import com.google.common.base.Suppliers;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import jakarta.xml.ws.WebServiceException;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.util.Arrays;
import java.util.Properties;
import java.util.function.Supplier;
import javax.net.ssl.KeyManager;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.xml.namespace.QName;
import org.apache.wss4j.common.crypto.Crypto;
import org.apache.wss4j.common.crypto.CryptoFactory;
import org.apache.wss4j.common.ext.WSSecurityException;
import org.springframework.core.io.ClassPathResource;

/**
 * Creates SOAP clients for the two Ontario services. WSDL addresses are reference metadata
 * only. The request always goes to the configured service URL with its own transport settings.
 */
public class EdtClientBuilder {
    private String clientKeystore;
    protected EdtClientBuilderConfig config;

    public EdtClientBuilder() { }

    public EdtClientBuilder(EdtClientBuilderConfig config) {
        this.config = config;
    }

    public EdtClientBuilderConfig getConfig() {
        return config;
    }

    public void setConfig(EdtClientBuilderConfig config) {
        this.config = config;
    }

    public void setClientKeystoreFilename(String filename) {
        clientKeystore = filename;
    }

    public <T> T build(Class<T> contract) {
        if (contract == HCValidation.class) return build(contract, HCValidationService.HCValidationPort0);
        if (contract == EDTDelegate.class) return build(contract, EDTService.EDTPort);
        throw new IllegalArgumentException("Unknown Ontario service interface");
    }

    <T> T build(Class<T> contract, QName port) {
        boolean edt = contract == EDTDelegate.class;
        String resource = edt ? "edt/EDTService_2021-11-05.wsdl" : "hcv/HCValidationService_2021-11-05.wsdl";
        var wsdl = EdtClientBuilder.class.getResource("/META-INF/ontario/" + resource);
        if (wsdl == null) throw new WebServiceException("Missing packaged Ontario WSDL: " + resource);
        try {
            SSLContext tls = SSLContext.getInstance("TLSv1.3");
            tls.init(clientKeyManagers(), null, null);
            if (edt && EDTService.EDTPort.equals(port)) {
                return contract.cast(new EdtPort(config, crypto(), tls.getSocketFactory()));
            }
            if (contract == HCValidation.class && (HCValidationService.HCValidationPort0.equals(port)
                    || HCValidationService.HCValidationPort1.equals(port))) {
                return contract.cast(new HcvPort(config, crypto(), tls.getSocketFactory()));
            }
            throw new WebServiceException("Unknown Ontario SOAP port");
        } catch (GeneralSecurityException failure) {
            throw new WebServiceException("Unable to initialize EBS TLS", failure);
        }
    }

    /** A fresh TLS context needs the deployment's client identity separately from SOAP signing keys. */
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "Administrator-provisioned JVM key store")
    private static KeyManager[] clientKeyManagers() {
        String location = System.getProperty("javax.net.ssl.keyStore");
        boolean optional = location == null;
        if (optional) {
            // CXF also searched the runtime account's default keystore when no path was set.
            String home = System.getProperty("user.home", "");
            if (home.isBlank()) return null;
            File fallback = new File(home, ".keystore");
            if (!fallback.isFile()) return null;
            location = fallback.getPath();
        } else if (location.isBlank()) {
            return null;
        }
        String password = System.getProperty("javax.net.ssl.keyStorePassword");
        String privateKeyPassword = System.getProperty("javax.net.ssl.keyPassword", password);
        char[] storePassword = password == null ? null : password.toCharArray();
        char[] keyPassword = privateKeyPassword == null ? null : privateKeyPassword.toCharArray();
        File file = PathValidationUtils.resolveTrustedPath(new File(location));
        // An external Tomcat classpath may supply a configured store by resource name.
        try (InputStream input = file.exists() ? new FileInputStream(file)
                : new ClassPathResource(location).getInputStream()) {
            var keys = KeyStore.getInstance(System.getProperty("javax.net.ssl.keyStoreType", "JKS"));
            keys.load(input, storePassword);
            var factory = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
            factory.init(keys, keyPassword);
            return factory.getKeyManagers();
        } catch (GeneralSecurityException | IOException failure) {
            if (optional) return null;
            // Keep provider diagnostics and the deployment path out of service errors.
            throw new WebServiceException("Unable to initialize EBS client identity");
        } finally {
            if (storePassword != null) Arrays.fill(storePassword, '\0');
            if (keyPassword != null) Arrays.fill(keyPassword, '\0');
        }
    }

    /** Capture the selected file per client and load once at first signing. */
    Supplier<Crypto> crypto() {
        String source = clientKeystore;
        return Suppliers.memoize(() -> loadCrypto(source));
    }

    private static Crypto loadCrypto(String source) {
        try {
            return CryptoFactory.getInstance(loadKeystoreProperties(source), EdtClientBuilder.class.getClassLoader(),
                    PlaintextCryptoPasswordEncryptor.INSTANCE);
        } catch (WSSecurityException failure) {
            if (failure.getCause() instanceof PlaintextCryptoPasswordEncryptor.EncryptedPasswordException refusal) {
                throw new WebServiceException(refusal.getMessage(), refusal);
            }
            throw new WebServiceException("Could not initialize EBS client keystore", failure);
        }
    }

    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "Administrator-provisioned Crypto properties")
    private static Properties loadKeystoreProperties(String source) {
        if (source == null || source.isBlank()) {
            throw new WebServiceException("EBS client keystore properties are not configured");
        }
        Properties properties = new Properties();
        try (InputStream resource = EdtClientBuilder.class.getClassLoader().getResourceAsStream(source)) {
            if (resource != null) {
                properties.load(resource);
            } else {
                File path = source.startsWith("file:") ? new File(URI.create(source)) : new File(source);
                try (var file = new FileInputStream(PathValidationUtils.resolveTrustedPath(path))) {
                    properties.load(file);
                }
            }
        } catch (java.io.IOException failure) {
            throw new WebServiceException("Failed to load EBS keystore properties", failure);
        }
        return properties;
    }

    public static IdpHeader createIdpHeader(String userMuid) {
        IdpHeader header = new IdpHeader();
        header.setServiceUserMUID(userMuid);
        return header;
    }

}
