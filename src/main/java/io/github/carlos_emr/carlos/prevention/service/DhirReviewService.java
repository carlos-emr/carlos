/*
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
package io.github.carlos_emr.carlos.prevention.service;

import java.util.Optional;

import org.hl7.fhir.dstu3.model.Bundle;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.dao.CVCImmunizationDao;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.ConsentDao;
import io.github.carlos_emr.carlos.commn.model.CVCImmunization;
import io.github.carlos_emr.carlos.commn.model.Consent;
import io.github.carlos_emr.carlos.integration.fhir.api.DHIR;
import io.github.carlos_emr.carlos.integration.fhir.manager.OscarFhirResourceManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** Prepares what a clinician reviews before an immunization is sent to the Digital Health Immunization Repository. */
@Service
public class DhirReviewService {

    private final CVCImmunizationDao immunizations;
    private final ConsentDao consents;
    private final OscarFhirResourceManager resourceManager;
    private final ClinicDAO clinicDao;

    /**
     * Creates the DHIR review preparation service with its required collaborators.
     *
     * @param immunizations CVCImmunizationDao immunization catalogue DAO
     * @param consents ConsentDao patient consent DAO
     * @param resourceManager OscarFhirResourceManager FHIR resource lookup service
     * @param clinicDao ClinicDAO clinic metadata DAO
     */
    public DhirReviewService(CVCImmunizationDao immunizations, ConsentDao consents,
            OscarFhirResourceManager resourceManager, ClinicDAO clinicDao) {
        this.immunizations = immunizations;
        this.consents = consents;
        this.resourceManager = resourceManager;
        this.clinicDao = clinicDao;
    }

    /**
     * The message for a stored immunization.
     *
     * @param number the stored record
     * @return empty if nothing was given, or if the patient has not agreed to share immunizations of this kind
     */
    public Optional<Bundle> prepare(LoggedInInfo user, PreventionCommand command, Integer number) {
        boolean given = PreventionCommand.GIVEN.equals(command.given())
                || PreventionCommand.GIVEN_ELSEWHERE.equals(command.given());
        int patient = Integer.parseInt(command.patient());
        if (!given || !hasConsent(patient, command.snomedId())) {
            return Optional.empty();
        }
        return Optional.of(DHIR.getFhirBundleBuilder(user, patient, number, resourceManager, clinicDao).getBundle());
    }

    /** Immunizations under the Immunization of School Pupils Act have a consent of their own. */
    private boolean hasConsent(int patient, String vaccine) {
        CVCImmunization immunization = immunizations.findBySnomedConceptId(vaccine);
        boolean ispa = immunization != null && immunization.isIspa();
        Consent consent = consents.findByDemographicAndConsentType(patient, ispa ? "dhir_ispa_consent" : "dhir_non_ispa_consent");
        return consent != null && !consent.isOptout();
    }
}
