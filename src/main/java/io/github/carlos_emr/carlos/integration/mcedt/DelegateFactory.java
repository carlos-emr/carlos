/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.integration.ebs.client.ng.EdtClientBuilder;
import io.github.carlos_emr.carlos.integration.ebs.client.ng.EdtClientBuilderConfig;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import io.github.carlos_emr.CarlosProperties;
import ca.ontario.health.edt.EDTDelegate;

import java.io.File;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicReference;
import io.github.carlos_emr.carlos.utility.EncryptionUtils;
import org.springframework.stereotype.Service;

@Service
public class DelegateFactory {

    private static Logger logger = MiscUtils.getLogger();
    private final UserPropertyDAO userPropertyDAO;
    private final AtomicReference<ConcurrentMap<String, EDTDelegate>> delegates =
            new AtomicReference<>(new ConcurrentHashMap<>());

    /**
     * Creates a delegate factory backed by the supplied user-property DAO.
     *
     * @param userPropertyDAO UserPropertyDAO DAO for reading the encrypted MCEDT account password
     */
    public DelegateFactory(UserPropertyDAO userPropertyDAO) {
        this.userPropertyDAO = userPropertyDAO;
    }

    /**
     * Returns a cached or newly created EDT delegate for the supplied service ID, or the
     * configured {@code mcedt.service.id} when blank.
     *
     * @param serviceId String optional MCEDT service ID
     * @return EDTDelegate delegate instance for the effective service ID
     */
    public EDTDelegate getEDTDelegateInstance(String serviceId) {
        String effective = serviceId == null || serviceId.isBlank()
                ? CarlosProperties.getInstance().getProperty("mcedt.service.id") : serviceId;
        if (effective == null || effective.isBlank()) throw new McedtNoticeException("MCEDT service ID is missing");
        while (true) {
            var generation = delegates.get();
            EDTDelegate delegate = generation.computeIfAbsent(effective, this::newDelegate);
            // If the account changed during construction, retry against the new cache.
            if (delegates.get() == generation) return delegate;
        }
    }

    /**
     * Returns a cached or newly created EDT delegate for the default configured service ID.
     *
     * @return EDTDelegate delegate instance for {@code mcedt.service.id}
     */
    public EDTDelegate getEDTDelegateInstance() {
        return getEDTDelegateInstance(null);
    }

    static String accountPassword(UserProperty property, CarlosProperties properties) {
        String stored = property == null ? null : property.getValue();
        if (stored == null || stored.isBlank()) return properties.getProperty("mcedt.service.pass");
        // The historic column accepted arbitrary text, including a literal {ENC} prefix.
        if (!stored.startsWith(UserProperty.MCEDT_PASSWORD_PREFIX)) return stored;
        String ciphertext = stored.substring(UserProperty.MCEDT_PASSWORD_PREFIX.length());
        if (ciphertext.isBlank() || !EncryptionUtils.isEncrypted(ciphertext)) {
            throw new McedtNoticeException("Invalid MCEDT account encoding");
        }
        try {
            return EncryptionUtils.decrypt(ciphertext);
        } catch (Exception failure) {
            // The page shows the text of a notice and nothing logs it, so its cause is logged here.
            logger.error("The MCEDT account password could not be decrypted{}", LogSafe.exceptionTrace(failure));
            throw new McedtNoticeException("MCEDT account password could not be decrypted");
        }
    }

    private EDTDelegate newDelegate(String serviceId) {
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
    public void refreshDelegates() {
        // An in-flight creation can only populate its original map. Rebuild lazily
        // on first use, including service IDs absent from the configured defaults.
        delegates.set(new ConcurrentHashMap<>());
    }

    /**
     * Returns the user-property DAO used to load the MCEDT account password.
     *
     * @return UserPropertyDAO injected user-property DAO
     */
    public UserPropertyDAO getUserPropertyDAO() {
        return userPropertyDAO;
    }

    /**
     * Set an external client keystore properties file for the EDT client builder.
     * This method configures a custom keystore properties file path for MCEDT service
     * client certificate authentication. If a non-blank path is configured, it is
     * passed to the builder verbatim so missing files fail closed at signing time.
     *
     * @param builder EdtClientBuilder the EDT client builder instance to configure
     * @param clientKeystorePropertiesPath String the absolute path to the client keystore properties file
     * @since 2026-01-29
     */
    // FindSecBugs PATH_TRAVERSAL_IN: path derived from trusted configuration/constant/DB value, not user-controllable input
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path derived from trusted configuration/constant/DB value, not user-controllable input")
    private static void setExternalClientKeystoreFilename(EdtClientBuilder builder, String clientKeystorePropertiesPath) {
        if (clientKeystorePropertiesPath == null || clientKeystorePropertiesPath.trim().isEmpty()) {
            return;
        }
        File signatureFile = PathValidationUtils.resolveTrustedPath(new File(clientKeystorePropertiesPath));
        builder.setClientKeystoreFilename(signatureFile.toURI().toString());
    }

}
