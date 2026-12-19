/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.integration.mcedt;

import io.github.carlos_emr.carlos.utility.LogSafe;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.integration.ebs.client.ng.EdtClientBuilder;
import io.github.carlos_emr.carlos.integration.ebs.client.ng.EdtClientBuilderConfig;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import io.github.carlos_emr.CarlosProperties;
import ca.ontario.health.edt.EDTDelegate;

import java.io.File;
import java.net.MalformedURLException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicReference;
import io.github.carlos_emr.carlos.utility.EncryptionUtils;

public class DelegateFactory {

    private static Logger logger = MiscUtils.getLogger();
    private static final AtomicReference<UserPropertyDAO> USER_PROPERTIES =
            new AtomicReference<>(SpringUtils.getBean(UserPropertyDAO.class));
    private static final AtomicReference<ConcurrentMap<String, EDTDelegate>> DELEGATES =
            new AtomicReference<>(new ConcurrentHashMap<>());

    public static EDTDelegate getEDTDelegateInstance(String serviceId) {
        String effective = serviceId == null || serviceId.isBlank()
                ? CarlosProperties.getInstance().getProperty("mcedt.service.id") : serviceId;
        if (effective == null || effective.isBlank()) throw new IllegalStateException("MCEDT service ID is missing");
        while (true) {
            var generation = DELEGATES.get();
            EDTDelegate delegate = generation.computeIfAbsent(effective, DelegateFactory::newDelegate);
            // If the account changed during construction, retry against the new cache.
            if (DELEGATES.get() == generation) return delegate;
        }
    }

    public static EDTDelegate getEDTDelegateInstance() {
        return getEDTDelegateInstance(null);
    }

    static String accountPassword(UserProperty property, CarlosProperties properties) {
        String stored = property == null ? null : property.getValue();
        if (stored == null || stored.isBlank()) return properties.getProperty("mcedt.service.pass");
        // The historic column accepted arbitrary text, including a literal {ENC} prefix.
        if (!stored.startsWith(UserProperty.MCEDT_PASSWORD_PREFIX)) return stored;
        String ciphertext = stored.substring(UserProperty.MCEDT_PASSWORD_PREFIX.length());
        if (ciphertext.isBlank() || !EncryptionUtils.isEncrypted(ciphertext)) {
            throw new IllegalStateException("Invalid MCEDT account encoding");
        }
        try {
            return EncryptionUtils.decrypt(ciphertext);
        } catch (Exception failure) {
            throw new IllegalStateException("MCEDT account password could not be decrypted", failure);
        }
    }

    private static EDTDelegate newDelegate(String serviceId) {
        CarlosProperties props = CarlosProperties.getInstance();
        EdtClientBuilderConfig config = new EdtClientBuilderConfig();
        config.setLoggingRequired(!Boolean.valueOf(props.getProperty("mcedt.logging.skip")));
        config.setKeystoreUser(props.getProperty("mcedt.keystore.user"));
        config.setKeystorePassword(props.getProperty("mcedt.keystore.pass"));
        config.setUserNameTokenUser(props.getProperty("mcedt.service.user"));
        config.setUserNameTokenPassword(accountPassword(
                getUserPropertyDAO().getProp(UserProperty.MCEDT_ACCOUNT_PASSWORD), props));
        config.setServiceUrl(props.getProperty("mcedt.service.url"));
        config.setConformanceKey(props.getProperty("mcedt.service.conformanceKey"));
        config.setServiceId(serviceId);
        config.setMtomEnabled(true);
        EdtClientBuilder builder = new EdtClientBuilder(config);
        setExternalClientKeystoreFilename(builder, props.getProperty("mcedt.service.clientKeystore.properties"));
        EDTDelegate edtDelegate = builder.build(EDTDelegate.class);
        logger.info("Created new EDT delegate");
        return edtDelegate;
    }

    /**
     * Refreshes created delegates in the event that information has been updated
     */
    public static void refreshDelegates() {
        // An in-flight creation can only populate its original map. Rebuild lazily
        // on first use, including service IDs absent from the configured defaults.
        DELEGATES.set(new ConcurrentHashMap<>());
    }

    public static UserPropertyDAO getUserPropertyDAO() {
        return USER_PROPERTIES.get();
    }

    public static void setUserPropertyDAO(UserPropertyDAO userPropertyDAO) {
        USER_PROPERTIES.set(userPropertyDAO);
        refreshDelegates();
    }

    /**
     * Set an external client keystore properties file for the EDT client builder.
     * This method configures a custom keystore properties file path for MCEDT service
     * client certificate authentication. If the provided path is null or the file does
     * not exist, the default keystore at src/main/resources/clientKeystore.properties
     * will be used.
     *
     * @param builder EdtClientBuilder the EDT client builder instance to configure
     * @param clientKeystorePropertiesPath String the absolute path to the client keystore properties file, or null to use default
     * @since 2026-01-29
     */
    // FindSecBugs PATH_TRAVERSAL_IN: path derived from trusted configuration/constant/DB value, not user-controllable input
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path derived from trusted configuration/constant/DB value, not user-controllable input")
    private static void setExternalClientKeystoreFilename(EdtClientBuilder builder, String clientKeystorePropertiesPath) {
        if (clientKeystorePropertiesPath == null || clientKeystorePropertiesPath.trim().isEmpty()) {
            return;
        }
        File signatureFile = PathValidationUtils.resolveTrustedPath(new File(clientKeystorePropertiesPath));
        Path signaturePropFile = signatureFile.toPath();
        if (Files.exists(signaturePropFile)) {
            try {
                builder.setClientKeystoreFilename(signatureFile.toURI().toURL().toString());
            } catch (MalformedURLException e) {
                logger.error("Malformed client keystore configuration URL: {}", LogSafe.exceptionTrace(e));
            }
        }
    }

}
