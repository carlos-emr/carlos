package io.github.carlos_emr.carlos.integration.fhir.manager;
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
 * Modifications made by CARLOS Contributors in 2026: enforce CDS maintenance and disclosure compatibility.
 */

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;

import io.github.carlos_emr.carlos.commn.dao.CVCImmunizationDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.integration.fhir.model.Patient;
import org.hl7.fhir.dstu3.model.Identifier;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicExt;
import io.github.carlos_emr.carlos.commn.model.LookupList;
import io.github.carlos_emr.carlos.commn.model.LookupListItem;
import io.github.carlos_emr.carlos.commn.model.Prevention;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.integration.fhir.model.Immunization;
import io.github.carlos_emr.carlos.integration.fhir.model.AbstractOscarFhirResource;
import io.github.carlos_emr.carlos.integration.fhir.model.PerformingPractitioner;
import io.github.carlos_emr.carlos.integration.fhir.model.Practitioner;
import io.github.carlos_emr.carlos.integration.fhir.resources.types.PublicHealthUnitType;
import io.github.carlos_emr.carlos.commn.model.CdsLegacyProjectionException;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsLegacyProjectionService;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.LookupListManager;
import io.github.carlos_emr.carlos.managers.PreventionManager;
import io.github.carlos_emr.carlos.managers.ProviderManager2;
import io.github.carlos_emr.carlos.prevention.PreventionDateService;
import io.github.carlos_emr.carlos.prevention.dto.PreventionDatePrecisionException;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.springframework.stereotype.Service;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.log.LogAction;

@Service
public class OscarFhirResourceManager {

    private final PreventionManager preventionManager;
    private final DemographicManager demographicManager;
    private final DemographicExtDao demographicExtDao;
    private final ProviderManager2 providerManager2;
    private final LookupListManager lookupListManager;
    private final CVCImmunizationDao cvcImmunizationDao;
    private final CdsLegacyProjectionService cdsLegacyProjectionService;
    private final PreventionDateService preventionDateService;

    /**
     * Creates the FHIR resource manager with its required Spring collaborators.
     *
     * @param preventionManager PreventionManager immunization and prevention manager
     * @param demographicManager DemographicManager patient demographic manager
     * @param demographicExtDao DemographicExtDao patient extension DAO
     * @param providerManager2 ProviderManager2 provider lookup manager
     * @param lookupListManager LookupListManager lookup-list manager for PHU resolution
     * @param cvcImmunizationDao CVCImmunizationDao optional CVC immunization DAO
     * @param cdsLegacyProjectionService CdsLegacyProjectionService CDS compatibility guard
     * @param preventionDateService PreventionDateService prevention date precision service
     */
    @SuppressWarnings("java:S107")
    public OscarFhirResourceManager(
            PreventionManager preventionManager,
            DemographicManager demographicManager,
            DemographicExtDao demographicExtDao,
            ProviderManager2 providerManager2,
            LookupListManager lookupListManager,
            CVCImmunizationDao cvcImmunizationDao,
            CdsLegacyProjectionService cdsLegacyProjectionService,
            PreventionDateService preventionDateService) {
        this.preventionManager = preventionManager;
        this.demographicManager = demographicManager;
        this.demographicExtDao = demographicExtDao;
        this.providerManager2 = providerManager2;
        this.lookupListManager = lookupListManager;
        this.cvcImmunizationDao = cvcImmunizationDao;
        this.cdsLegacyProjectionService = cdsLegacyProjectionService;
        this.preventionDateService = preventionDateService;
    }

    /**
     * Gets immunizations for a patient by demographic number.
     *
     * @param configurationManager the FHIR configuration manager
     * @param demographicNo the patient's demographic ID
     * @return list of immunization records for the patient
     */
    public List<Immunization<Prevention>> getImmunizationsByDemographicNo(OscarFhirConfigurationManager configurationManager, int demographicNo) {
        //TODO what kind of sec check goes here?

        List<Immunization<Prevention>> immunizations = null;
        List<Prevention> preventions = preventionManager.getPreventionsByDemographicNo(configurationManager.getLoggedInInfo(), demographicNo);

        requireStructuredProjectionSupported(demographicNo, "Immunizations");
        if (preventions != null) {
            for (Prevention prevention : preventions) {
                requireExactImmunizationDate(prevention);
            }
            LogAction.addLogSynchronous(configurationManager.getLoggedInInfo(), "OscarFhirResourceManager.getImmunizationsByDemographicNo", "Retrieved Immunization list for FHIR transport ");

            for (Prevention prevention : preventions) {

                //TODO there needs to be a better method to identify an ISPA Immunization.  This "isImmunization" method can be changed
                if (prevention.isImmunization()) {

                    if (immunizations == null) {
                        immunizations = new ArrayList<Immunization<Prevention>>();
                    }
                    Immunization<Prevention> immunization = new Immunization<Prevention>(
                            prevention, configurationManager, cvcImmunizationDao);
                    immunizations.add(immunization);
                }
            }
        }

        return immunizations;
    }

    /**
     * @param configurationManager
     * @param preventionId
     * @return io.github.carlos_emr.carlos.integration.fhir.model.Immunization<Prevention>
     */
    public Immunization<Prevention> getImmunizationById(OscarFhirConfigurationManager configurationManager, int preventionId) {
        Prevention prevention = preventionManager.getPrevention(configurationManager.getLoggedInInfo(), preventionId);

        Immunization<Prevention> immunization = null;

        if (prevention != null) {
            requireStructuredProjectionSupported(prevention.getDemographicId(), "Immunizations");
            // PreventionManager requests a detail fetch, so the date
            // precision and lot/route/dose/site extensions are already present here.
            requireExactImmunizationDate(prevention);
            LogAction.addLogSynchronous(configurationManager.getLoggedInInfo(), "OscarFhirResourceManager.getImmunizationsByDemographicNo", "Retrieved Immunization list for FHIR transport ");
            immunization = new Immunization<Prevention>(
                    prevention, configurationManager, cvcImmunizationDao);
        }

        return immunization;
    }

    private void requireStructuredProjectionSupported(int demographicNo, String category) {
        try {
            cdsLegacyProjectionService.requireSupported(demographicNo, java.util.Set.of(category));
        } catch (CdsLegacyProjectionException unsupported) {
            throw new ca.uhn.fhir.rest.server.exceptions.UnprocessableEntityException(unsupported.getMessage());
        }
    }

    private void requireExactImmunizationDate(Prevention prevention) {
        if (!prevention.isCdsImported()) return;
        try {
            preventionDateService.getDate(prevention).requireExact();
        } catch (PreventionDatePrecisionException review) {
            throw new ca.uhn.fhir.rest.server.exceptions.UnprocessableEntityException(
                    "Prevention timing requires a precision-aware representation before FHIR transport");
        }
    }

    /**
     * @param configurationManager
     * @param demographic_no
     * @return io.github.carlos_emr.carlos.integration.fhir.model.Patient
     */
    public Patient getPatientByDemographicNumber(OscarFhirConfigurationManager configurationManager, int demographic_no) {
        Demographic demographic = demographicManager.getDemographic(configurationManager.getLoggedInInfo(), demographic_no);
        Patient patient = null;

        if (demographic != null) {
            requireStructuredProjectionSupported(demographic_no, "Demographics");
            patient = new Patient(demographic, configurationManager).applyPhoneExtras(
                        demographicExtDao.getAllValuesForDemo(demographic.getDemographicNo()));
            LogAction.addLogSynchronous(configurationManager.getLoggedInInfo(), "OscarFhirResourceManager.getPatientByDemographicNumber", "Retrieved demographic " + demographic_no);
        }

        return patient;
    }

    /**
     * Gets patients by personal health number (PHN).
     *
     * @param configurationManager the FHIR configuration manager
     * @param hcn the health card number
     * @param hcnType the type of health card
     * @return list of patients matching the health card number
     */
    public List<Patient> getPatientsByPHN(OscarFhirConfigurationManager configurationManager, String hcn, String hcnType) {
        List<Demographic> demographicList = demographicManager.getActiveDemosByHealthCardNo(configurationManager.getLoggedInInfo(), hcn, hcnType);
        List<Patient> patientList = null;

        if (demographicList != null) {
            for (Demographic demographic : demographicList) {
                requireStructuredProjectionSupported(demographic.getDemographicNo(), "Demographics");
            }
            LogAction.addLogSynchronous(configurationManager.getLoggedInInfo(), "OscarFhirResourceManager.getPatientsByPHN", "Retrieved " + demographicList.size() + " demographics by health number");

            for (Demographic demographic : demographicList) {

                if (patientList == null) {
                    patientList = new ArrayList<Patient>();
                }
                Patient patient = new Patient(demographic, configurationManager).applyPhoneExtras(
                        demographicExtDao.getAllValuesForDemo(demographic.getDemographicNo()));
                patientList.add(patient);
            }
        }

        return patientList;
    }

    public Practitioner getDemographicMostResponsiblePractitioner(OscarFhirConfigurationManager configurationManager, int demographic_no) {
        Demographic demographic = demographicManager.getDemographic(configurationManager.getLoggedInInfo(), demographic_no);
        Provider mrp = demographic.getProvider();
        List<Provider> providerList = Collections.emptyList();
        Practitioner practitioner = null;

        if (mrp == null) {
            providerList = demographicManager.getDemographicMostResponsibleProviders(configurationManager.getLoggedInInfo(), demographic_no);
        }

        if (!providerList.isEmpty()) {
            mrp = providerList.get(0);
        }

        if (mrp != null) {
            practitioner = new Practitioner(mrp, configurationManager);
        }

        return practitioner;
    }

    /**
     * @param configurationManager
     * @param providerNo
     * @return io.github.carlos_emr.carlos.integration.fhir.model.PerformingPractitioner
     */
    public PerformingPractitioner getPerformingPractitionerByProviderNumber(OscarFhirConfigurationManager configurationManager, String providerNo) {
        Provider provider = providerManager2.getProvider(configurationManager.getLoggedInInfo(), providerNo);
        PerformingPractitioner practitioner = null;

        if (provider != null) {
            practitioner = new PerformingPractitioner(provider, configurationManager);
            LogAction.addLogSynchronous(configurationManager.getLoggedInInfo(), "OscarFhirResourceManager.getProviderByProviderNumber", "Retrieved providers " + providerNo + " " + provider.toString());
        }

        return practitioner;
    }

    /**
     * @param configurationManager
     * @param providerNo
     * @return io.github.carlos_emr.carlos.integration.fhir.model.Practitioner
     */
    public Practitioner getPractitionerByProviderNumber(OscarFhirConfigurationManager configurationManager, String providerNo) {
        Provider provider = providerManager2.getProvider(configurationManager.getLoggedInInfo(), providerNo);
        Practitioner practitioner = null;

        if (provider != null) {
            practitioner = new Practitioner(provider, configurationManager);
            LogAction.addLogSynchronous(configurationManager.getLoggedInInfo(), "OscarFhirResourceManager.getProviderByProviderNumber", "Retrieved providers " + providerNo + " " + provider.toString());
        }

        return practitioner;
    }

    /**
     * Builds a list of linked resources of Immunization data by patient for insertion into a message Bundle
     * The returned HashSet contains:
     * - Immunizations
     * - Patient
     * - SubmittingPractitioner
     * - PerformingPractitioner
     */
    public HashSet<AbstractOscarFhirResource<?, ?>> getImmunizationResourceBundle(OscarFhirConfigurationManager configurationManager, Patient patient, HashSet<AbstractOscarFhirResource<?, ?>> resourceList) {

        List<Immunization<Prevention>> immunizations = getImmunizationsByDemographicNo(configurationManager, patient.getOscarResource().getDemographicNo());
        if (immunizations != null) {
            linkPerformingPractitionerAndPatient(configurationManager, immunizations, patient, resourceList);
        }

        return resourceList;
    }

    /**
     * Builds a list of linked resources of Immunization data by patient for insertion into a message Bundle
     * The returned HashSet contains:
     * - Immunizations
     * - Patient
     * - SubmittingPractitioner
     * - PerformingPractitioner
     */
    public HashSet<AbstractOscarFhirResource<?, ?>> getImmunizationResourceBundle(OscarFhirConfigurationManager configurationManager, Patient patient, int preventionId, HashSet<AbstractOscarFhirResource<?, ?>> resourceList) {

        Immunization<Prevention> immunization = getImmunizationById(configurationManager, preventionId);
        if (immunization != null) {
            linkPerformingPractitionerAndPatient(configurationManager, immunization, patient, resourceList);
        } else {
            MiscUtils.getLogger().warn("Requested Immunization id " + preventionId + " was not found.");
        }
        return resourceList;
    }

    /**
     * @param configurationManager
     * @param demographicNo
     * @return org.hl7.fhir.dstu3.model.Organization
     */
    public org.hl7.fhir.dstu3.model.Organization getPublicHealthUnit(OscarFhirConfigurationManager configurationManager, int demographicNo) {

        DemographicExt demographicExt = demographicManager.getDemographicExt(configurationManager.getLoggedInInfo(), demographicNo, DemographicExt.DemographicProperty.PHU);
        String phuId = null;
        org.hl7.fhir.dstu3.model.Organization organization = null;

        if (demographicExt != null) {
            phuId = demographicExt.getValue();
        }

        PublicHealthUnitType publicHealthUnitType = getPublicHealthUnitType(configurationManager, phuId);

        if (publicHealthUnitType != null) {
            organization = new org.hl7.fhir.dstu3.model.Organization();
            organization.setId(UUID.randomUUID().toString());
            Identifier identifier = new Identifier();
            identifier.setSystem(publicHealthUnitType.getSystemURI()).setValue(publicHealthUnitType.getId());
            organization.addIdentifier(identifier);
            organization.setName(publicHealthUnitType.getName());
        }

        return organization;
    }


    /******* PRIVATE HELPER METHODS BELOW THIS LINE *******/


    /**
     * Helper method intended for use from inside the class.
     *
     * @param configurationManager
     * @param immunization
     * @param patient
     * @param resourceList
     * @return HashSet<OscarFhirResource < ?, ?>>
     */
    private HashSet<AbstractOscarFhirResource<?, ?>> linkPerformingPractitionerAndPatient(
        OscarFhirConfigurationManager configurationManager,
        Immunization<Prevention> immunization,
        Patient patient, HashSet<AbstractOscarFhirResource<?, ?>> resourceList) {

        String performingProviderNo = immunization.getOscarResource().getProviderNo();
        if (performingProviderNo != null && !"-1".equals(performingProviderNo)) {
            PerformingPractitioner performingPractitioner = getPerformingPractitionerByProviderNumber(configurationManager, performingProviderNo);
            if (performingPractitioner != null) {
                immunization.addPerformingPractitioner(performingPractitioner.getReference());
                resourceList.add(performingPractitioner);
            }
        } else if (performingProviderNo != null && "-1".equals(performingProviderNo)) {
            Provider provider = new Provider();
            provider.setProviderNo(UUID.randomUUID().toString().substring(0, 8));
            PerformingPractitioner performingPractitioner = new PerformingPractitioner(provider, configurationManager);
            immunization.addPerformingPractitioner(performingPractitioner.getReference());
            resourceList.add(performingPractitioner);
        }

        immunization.setPatientReference(patient.getReference());
        resourceList.add(patient);
        resourceList.add(immunization);

        return resourceList;
    }

    /**
     * Helper method. Intended for use inside the class.
     *
     * @param configurationManager
     * @param immunizations
     * @param patient
     * @param resourceList
     * @return HashSet<OscarFhirResource < ?, ?>>
     */
    private HashSet<AbstractOscarFhirResource<?, ?>> linkPerformingPractitionerAndPatient(
        OscarFhirConfigurationManager configurationManager,
        List<Immunization<Prevention>> immunizations,
        Patient patient, HashSet<AbstractOscarFhirResource<?, ?>> resourceList) {

        if (immunizations != null && !immunizations.isEmpty()) {
            for (Immunization<Prevention> immunization : immunizations) {
                linkPerformingPractitionerAndPatient(configurationManager, immunization, patient, resourceList);
            }
        }

        return resourceList;
    }

    /**
     * Helper method. For use inside the class.
     *
     * @param configurationManager
     * @param phuId
     * @return
     */
    private PublicHealthUnitType getPublicHealthUnitType(OscarFhirConfigurationManager configurationManager, String phuId) {

        PublicHealthUnitType publicHealthUnitType = null;
        LookupListItem lookupListItem = null;

        if (phuId == null || phuId.isEmpty()) {
            phuId = CarlosProperties.getInstance().getProperty(PublicHealthUnitType.PhuKey.default_phu.name(), null);
        }

        LookupList lookupList = lookupListManager.findLookupListByName(configurationManager.getLoggedInInfo(), PublicHealthUnitType.PhuKey.phu.name());

        if (lookupList != null) {
            lookupListItem = lookupListManager.findLookupListItemByLookupListIdAndValue(configurationManager.getLoggedInInfo(), lookupList.getId(), phuId);
        }

        if (lookupListItem != null) {
            publicHealthUnitType = new PublicHealthUnitType(lookupListItem.getValue(), lookupListItem.getLabel());

            // TODO inject the system URI from the configuration manager.

            publicHealthUnitType.setSystemURI("https://ehealthontario.ca/API/FHIR/NamingSystem/ca-on-panorama-phu-id");
        }

        return publicHealthUnitType;
    }

}
