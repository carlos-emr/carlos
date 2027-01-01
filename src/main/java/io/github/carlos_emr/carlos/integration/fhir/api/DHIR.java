package io.github.carlos_emr.carlos.integration.fhir.api;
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

import java.util.HashSet;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.util.RawValue;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.integration.fhir.builder.AbstractFhirMessageBuilder;
import io.github.carlos_emr.carlos.integration.fhir.utils.FhirJsonCompatibility;
import io.github.carlos_emr.carlos.integration.fhir.model.Patient;
import io.github.carlos_emr.carlos.integration.fhir.model.SubmittingPractitioner;
import org.hl7.fhir.dstu3.model.Bundle;
import org.hl7.fhir.dstu3.model.MessageHeader;
import org.hl7.fhir.dstu3.model.Reference;
import org.hl7.fhir.dstu3.model.Resource;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.integration.fhir.builder.FhirBundleBuilder;
import io.github.carlos_emr.carlos.integration.fhir.manager.OscarFhirConfigurationManager;
import io.github.carlos_emr.carlos.integration.fhir.manager.OscarFhirResourceManager;
import io.github.carlos_emr.carlos.integration.fhir.model.AbstractOscarFhirResource;
import io.github.carlos_emr.carlos.integration.fhir.resources.Settings;
import io.github.carlos_emr.carlos.integration.fhir.resources.constants.FhirDestination;
import io.github.carlos_emr.carlos.integration.fhir.resources.constants.Region;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;


public class DHIR {
    private static final Object BUILDER_LOCK = new Object();


    /**
     * Encodes the DHIR gateway envelope with the legacy FHIR blank-value contract.
     * The body is trusted encoder output, embedded without reparsing clinical decimals
     * as doubles or changing their scale. Envelope strings remain JSON-escaped.
     *
     * @throws IllegalStateException if FHIR JSON normalization fails; no payload is returned
     */
    public static String encodeSubmission(Bundle bundle, String destinationUrl, String clientRequestId) {
        String body = FhirJsonCompatibility.encode(AbstractFhirMessageBuilder.getFhirContext(), bundle);
        ObjectNode envelope = JsonNodeFactory.instance.objectNode();
        envelope.put("url", destinationUrl);
        envelope.put("service", "DHIR");
        envelope.putRawValue("body", new RawValue(body));
        envelope.put("client-request-id", clientRequestId);
        envelope.put("client-app-desc", "EMR");
        return envelope.toString();
    }

    /**
     * Get the FhirBundleBuilder Object for all immunizations
     * Useful for adding additional resources or adjusting the message structure.
     * @param resourceManager OscarFhirResourceManager FHIR resource lookup service
     * @param clinicDao ClinicDAO DAO used to populate sender clinic metadata
     */
    public static FhirBundleBuilder getFhirBundleBuilder(LoggedInInfo loggedInInfo, int demographicNo,
            OscarFhirResourceManager resourceManager, ClinicDAO clinicDao) {
        synchronized (BUILDER_LOCK) {
            Settings settings = new Settings(FhirDestination.DHIR, Region.ON);
            OscarFhirConfigurationManager configurationManager = new OscarFhirConfigurationManager(loggedInInfo, settings, clinicDao);
            HashSet<AbstractOscarFhirResource<?, ?>> resourceList = new HashSet<AbstractOscarFhirResource<?, ?>>();
            Patient patient = resourceManager.getPatientByDemographicNumber(configurationManager, demographicNo);

            // The patient is the focus resource for this type of bundle. A reference link will be inserted into the MessageHeader.focus
            patient.setFocusResource(Boolean.TRUE);

            org.hl7.fhir.dstu3.model.Organization publicHealthUnit = resourceManager.getPublicHealthUnit(configurationManager, demographicNo);

            resourceManager.getImmunizationResourceBundle(configurationManager, patient, resourceList);
            FhirBundleBuilder fhirBundleBuilder = new FhirBundleBuilder(configurationManager);

            if (publicHealthUnit != null) {
                Reference reference = new Reference();
                reference.setReference(String.format("%s/%s", ((Resource) publicHealthUnit).getResourceType(), publicHealthUnit.getId()));
                reference.setResource(publicHealthUnit);
                fhirBundleBuilder.setMessageHeaderResponsible(reference);
                fhirBundleBuilder.addResource(publicHealthUnit);
            } else {
                MiscUtils.getLogger().warn("Patient and Clinic default PHU ID is missing. Check Oscar properties file for Default PHU setting.");
            }

            fhirBundleBuilder.addResources(resourceList);

            return fhirBundleBuilder;
        }
    }

    /**
     * Get the FhirBundleBuilder Object for a specific immunization
     * Useful for adding additional resources or adjusting the message structure.
     * @param resourceManager OscarFhirResourceManager FHIR resource lookup service
     * @param clinicDao ClinicDAO DAO used to populate sender clinic metadata
     */
    public static FhirBundleBuilder getFhirBundleBuilder(LoggedInInfo loggedInInfo, int demographicNo, int preventionId,
            OscarFhirResourceManager resourceManager, ClinicDAO clinicDao) {
        synchronized (BUILDER_LOCK) {

            //TODO this will be set in a properties file later. The default is false anyway.
            Settings settings = new Settings(FhirDestination.DHIR, Region.ON);
            settings.setIncludeSenderEndpoint(Boolean.TRUE);

            OscarFhirConfigurationManager configurationManager = new OscarFhirConfigurationManager(loggedInInfo, settings, clinicDao);
            HashSet<AbstractOscarFhirResource<?, ?>> resourceList = new HashSet<AbstractOscarFhirResource<?, ?>>();
            Patient patient = resourceManager.getPatientByDemographicNumber(configurationManager, demographicNo);
            SubmittingPractitioner submittingPractitioner = new SubmittingPractitioner(configurationManager.getLoggedInInfo().getLoggedInProvider(), configurationManager);
            FhirBundleBuilder fhirBundleBuilder = new FhirBundleBuilder(configurationManager);

            // Public Health Unit requirement for Ontario submissions.
            org.hl7.fhir.dstu3.model.Organization publicHealthUnit = resourceManager.getPublicHealthUnit(configurationManager, demographicNo);

            // the patient is the focus resource for this type of bundle. A reference link will be inserted into the MessageHeader.focus
            patient.setFocusResource(Boolean.TRUE);

            // set the immunizations into the resource list
            resourceManager.getImmunizationResourceBundle(configurationManager, patient, preventionId, resourceList);

            if (publicHealthUnit != null) {
                Reference reference = new Reference();
                reference.setReference(String.format("%s/%s", ((Resource) publicHealthUnit).getResourceType(), publicHealthUnit.getId()));
                reference.setResource(publicHealthUnit);
                fhirBundleBuilder.setMessageHeaderResponsible(reference);
                fhirBundleBuilder.addResource(publicHealthUnit);
            } else {
                MiscUtils.getLogger().warn("Patient and Clinic default PHU ID is missing. Check Oscar properties file for Default PHU setting.");
            }

            resourceList.add(submittingPractitioner);
            fhirBundleBuilder.addResources(resourceList);

            return fhirBundleBuilder;
        }
    }


    /**
     * Get the FHIR Resource Bundle.
     * Useful if needing to extract and send specific resources separately from the bundle.
     * ie: send the MessageHeader as a reference back to this bundle resource.
     * @param resourceManager OscarFhirResourceManager FHIR resource lookup service
     * @param clinicDao ClinicDAO DAO used to populate sender clinic metadata
     */
    public static Bundle getBundleResource(LoggedInInfo loggedInInfo, int demographicNo, int preventionId,
            OscarFhirResourceManager resourceManager, ClinicDAO clinicDao) {
        return DHIR.getFhirBundleBuilder(loggedInInfo, demographicNo, preventionId, resourceManager, clinicDao).getBundle();
    }

    /**
     * Get the raw JSON string of the entire Bundle message.
     * For a single transmission payload.
     *
     * @param resourceManager OscarFhirResourceManager FHIR resource lookup service
     * @param clinicDao ClinicDAO DAO used to populate sender clinic metadata
     */
    public static String getMessageJSON(LoggedInInfo loggedInInfo, int demographicNo, int preventionId,
            OscarFhirResourceManager resourceManager, ClinicDAO clinicDao) {
        return DHIR.getFhirBundleBuilder(loggedInInfo, demographicNo, preventionId, resourceManager, clinicDao).getMessageJson();
    }

    /**
     * The Message Header from this bundle message.
     * This is useful for retrieving the destination endpoint, etc...
     *
     * @param resourceManager OscarFhirResourceManager FHIR resource lookup service
     * @param clinicDao ClinicDAO DAO used to populate sender clinic metadata
     */
    public static MessageHeader getMessageHeader(LoggedInInfo loggedInInfo, int demographicNo, int preventionId,
            OscarFhirResourceManager resourceManager, ClinicDAO clinicDao) {
        return DHIR.getFhirBundleBuilder(loggedInInfo, demographicNo, preventionId, resourceManager, clinicDao).getMessageHeader();
    }

}
