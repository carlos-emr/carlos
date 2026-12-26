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
package io.github.carlos_emr.carlos.integration.mchcv;

import io.github.carlos_emr.carlos.utility.LogSafe;

import ca.ontario.health.ebs.EbsFault;
import ca.ontario.health.hcv.Faultexception;
import ca.ontario.health.hcv.HCValidation;
import ca.ontario.health.hcv.HcvRequest;
import ca.ontario.health.hcv.HcvResults;
import ca.ontario.health.hcv.Requests;

import java.io.File;
import java.net.MalformedURLException;
import java.nio.file.Files;
import java.nio.file.Path;

import jakarta.xml.soap.SOAPFault;
import jakarta.xml.ws.WebServiceException;
import jakarta.xml.ws.soap.SOAPFaultException;

import org.apache.cxf.endpoint.Client;
import org.apache.cxf.frontend.ClientProxy;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.integration.ebs.client.ng.EdtClientBuilder;
import io.github.carlos_emr.carlos.integration.ebs.client.ng.EdtClientBuilderConfig;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import io.github.carlos_emr.CarlosProperties;

public class OnlineHCValidator implements HCValidator {
    private static Logger logger = MiscUtils.getLogger();

    private final EdtClientBuilder builder;

    public OnlineHCValidator() {
        CarlosProperties properties = CarlosProperties.getInstance();
        EdtClientBuilderConfig config = new EdtClientBuilderConfig();
        config.setLoggingRequired(!Boolean.valueOf(properties.getProperty("hcv.logging.skip")));
        config.setKeystoreUser(properties.getProperty("hcv.keystore.user"));
        config.setKeystorePassword(properties.getProperty("hcv.keystore.pass"));
        config.setUserNameTokenUser(properties.getProperty("hcv.service.user"));
        config.setUserNameTokenPassword(properties.getProperty("hcv.service.pass"));
        config.setServiceUrl(properties.getProperty("hcv.service.url"));
        config.setConformanceKey(properties.getProperty("hcv.service.conformanceKey"));
        config.setServiceId(properties.getProperty("hcv.service.id"));

        builder = new EdtClientBuilder(config);
        setExternalClientKeystoreFilename(builder, properties.getProperty("hcv.service.clientKeystore.properties"));
    }

    @Override
    public HCValidationResult validate(String healthCardNumber, String versionCode) {
        return validate(healthCardNumber, versionCode, null);
    }

    @Override
    public HCValidationResult validate(String healthCardNumber, String versionCode, String serviceCode) {
        Requests requests = new Requests();
        HcvRequest request = new HcvRequest();
        request.setHealthNumber(healthCardNumber);
        request.setVersionCode(versionCode);
        if (serviceCode != null && !serviceCode.isEmpty()) {
            request.getFeeServiceCodes().add(serviceCode);
        }
        requests.getHcvRequest().add(request);
        // Without a response code: the card was not checked. A fault is about the connection or the clinic's login,
        // and code 05 would say that the number of the card is wrong.
        HCValidationResult notChecked = new HCValidationResult();
        try {
            HcvResults results = validate(requests, "en");
            if (results != null && !results.getResults().isEmpty()) {
                return HCValidator.createSingleResult(results, 0);
            }
            logger.error("The health card validation service answered without a result");
        } catch (Faultexception e) {
            notChecked.setEbsFault(e.getFaultInfo());
            logger.error("The health card validation service answered with a fault: {} {}",
                    LogSafe.sanitize(notChecked.getEbsFaultCode()), LogSafe.sanitize(notChecked.getEbsFaultDescription()));
        } catch (WebServiceException e) {
            // A plain HTTP error carries no fault.
            logger.error("The health card validation service gave no answer: {}", LogSafe.exceptionTrace(e));
        }
        return notChecked;
    }

    @Override
    public HcvResults validate(Requests requests, String local) throws Faultexception {
        HCValidation validation = builder.build(HCValidation.class);
        Client client = ClientProxy.getClient(validation);
        try {
            return validation.validate(requests, local);
        } catch (SOAPFaultException sfx) {
            SOAPFault soapFault = sfx.getFault();
            EbsFault ebsFault = new EbsFault();
            ebsFault.setCode(soapFault.getFaultCode());
            ebsFault.setMessage(soapFault.getFaultString());
            throw new Faultexception("", ebsFault);
        } finally {
            client.destroy();
        }
    }

    public EdtClientBuilder getBuilder() {
        return builder;
    }

    /**
     * Set an external client keystore properties file for the EDT client builder.
     * This method configures a custom keystore properties file path for HCV service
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
