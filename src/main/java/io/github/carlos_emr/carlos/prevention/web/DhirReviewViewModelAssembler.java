/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.prevention.web;

import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.apache.commons.lang3.StringUtils;
import org.hl7.fhir.dstu3.model.Bundle;
import org.hl7.fhir.dstu3.model.Bundle.BundleEntryComponent;
import org.hl7.fhir.dstu3.model.CodeableConcept;
import org.hl7.fhir.dstu3.model.Coding;
import org.hl7.fhir.dstu3.model.ContactPoint;
import org.hl7.fhir.dstu3.model.HumanName;
import org.hl7.fhir.dstu3.model.Identifier;
import org.hl7.fhir.dstu3.model.Immunization;
import org.hl7.fhir.dstu3.model.MessageHeader;
import org.hl7.fhir.dstu3.model.Organization;
import org.hl7.fhir.dstu3.model.Patient;
import org.hl7.fhir.dstu3.model.Practitioner;
import org.hl7.fhir.dstu3.model.Practitioner.PractitionerQualificationComponent;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.commn.model.CVCImmunization;
import io.github.carlos_emr.carlos.managers.CanadianVaccineCatalogueManager;
import io.github.carlos_emr.carlos.prevention.DhirReviewDates;
import io.github.carlos_emr.carlos.prevention.web.DhirReviewViewModel.ImmunizationRow;
import io.github.carlos_emr.carlos.prevention.web.DhirReviewViewModel.OrganizationInfo;
import io.github.carlos_emr.carlos.prevention.web.DhirReviewViewModel.PatientInfo;
import io.github.carlos_emr.carlos.prevention.web.DhirReviewViewModel.SourceInfo;
import io.github.carlos_emr.carlos.prevention.web.DhirReviewViewModel.SubmitterInfo;
import io.github.carlos_emr.carlos.utility.DoseText;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Builds the {@link DhirReviewViewModel} from a prepared FHIR DSTU3 DHIR submission bundle.
 */
@Service
public class DhirReviewViewModelAssembler {

    private static final String NOT_AVAILABLE = "N/A";
    private static final String ONE_ID_SYSTEM = "https://ehealthontario.ca/API/FHIR/NamingSystem/ca-on-provider-oneid";
    private static final String HCN_SYSTEM = "https://ehealthontario.ca/API/FHIR/NamingSystem/ca-on-patient-hcn";
    private static final String DESIGNATION_SYSTEM =
            "https://ehealthontario.ca/API/FHIR/NamingSystem/ca-on-immunizations-practitioner-designation";
    private static final String NURSE_LICENSE_SYSTEM = "https://ehealthontario.ca/API/FHIR/NamingSystem/ca-on-license-nurse";
    private static final String PHYSICIAN_LICENSE_SYSTEM =
            "https://ehealthontario.ca/API/FHIR/NamingSystem/ca-on-license-physician";
    private static final String PHARMACIST_LICENSE_SYSTEM =
            "https://ehealthontario.ca/API/FHIR/NamingSystem/ca-on-license-pharmacist";

    private final CanadianVaccineCatalogueManager cvcManager;

    /**
     * Creates the assembler with the vaccine catalogue manager.
     *
     * @param cvcManager CanadianVaccineCatalogueManager used to determine ISPA status
     */
    public DhirReviewViewModelAssembler(CanadianVaccineCatalogueManager cvcManager) {
        this.cvcManager = cvcManager;
    }

    /**
     * Assembles the DHIR review view model from the bundle and request context.
     *
     * @param user          LoggedInInfo current authenticated user
     * @param bundle        Bundle prepared FHIR DSTU3 submission bundle
     * @param preventionId  Integer stored prevention identifier
     * @param demographicNo String patient demographic number
     * @param hasOneIdEmail whether the clinician session holds a ONE ID email
     * @return DhirReviewViewModel ready for rendering
     */
    public DhirReviewViewModel assemble(LoggedInInfo user, Bundle bundle, Integer preventionId,
            String demographicNo, boolean hasOneIdEmail) {
        String editPreventionUrl = LocalAddress.of("/prevention/ViewAddPreventionData")
                .with("id", preventionId)
                .with("demographic_no", demographicNo)
                .toString();

        String submittingProviderNo = null;
        String sender = null;
        String sourceName = null;
        String sourceSoftware = null;
        String sourceVersion = null;
        String sourceEndpoint = null;
        String phu = null;
        String phuName = null;
        Date timestamp = null;

        Practitioner submittingPractitioner = null;
        Map<String, Practitioner> performingPractitioners = new LinkedHashMap<>();
        Patient patient = null;
        Map<String, Immunization> immunizations = new LinkedHashMap<>();

        if (bundle != null) {
            for (BundleEntryComponent bec : bundle.getEntry()) {
                if (bec.getResource() == null) {
                    continue;
                }
                String fhirType = bec.getResource().fhirType();
                if ("MessageHeader".equals(fhirType)) {
                    MessageHeader mh = (MessageHeader) bec.getResource();
                    if (mh.getAuthor() != null && mh.getAuthor().getReference() != null) {
                        String[] parts = mh.getAuthor().getReference().split("/");
                        if (parts.length > 1) {
                            submittingProviderNo = parts[1];
                        }
                    }
                    if (mh.getSender() != null) {
                        sender = mh.getSender().getDisplay();
                    }
                    if (mh.getSource() != null) {
                        sourceName = mh.getSource().getName();
                        sourceSoftware = mh.getSource().getSoftware();
                        sourceVersion = mh.getSource().getVersion();
                        sourceEndpoint = mh.getSource().getEndpoint();
                    }
                    timestamp = mh.getTimestamp();
                } else if ("Organization".equals(fhirType)) {
                    Organization organization = (Organization) bec.getResource();
                    if (organization.getIdentifier() != null && !organization.getIdentifier().isEmpty()) {
                        phu = organization.getIdentifier().get(0).getValue();
                    }
                    phuName = organization.getName();
                } else if ("Practitioner".equals(fhirType)) {
                    Practitioner practitioner = (Practitioner) bec.getResource();
                    if (submittingProviderNo != null && submittingProviderNo.equals(practitioner.getId())) {
                        submittingPractitioner = practitioner;
                    } else {
                        performingPractitioners.put(practitioner.getId(), practitioner);
                    }
                } else if ("Patient".equals(fhirType)) {
                    patient = (Patient) bec.getResource();
                } else if ("Immunization".equals(fhirType)) {
                    Immunization immunization = (Immunization) bec.getResource();
                    immunizations.put(immunization.getId(), immunization);
                }
            }
        }

        List<String> validationErrors = new ArrayList<>();
        if (submittingPractitioner == null) {
            validationErrors.add("Missing Submitting Practitioner resource");
        }
        String submitterName = getPractitionerName(submittingPractitioner);
        String submitterUsername = getOneId(submittingPractitioner);
        String submitterPhone = getPractitionerPhone(submittingPractitioner);

        if (submitterName == null) {
            validationErrors.add("Submitter name is not set");
        }
        if (submitterUsername == null) {
            validationErrors.add("Submitter OneID is not set");
        }
        if (submitterPhone == null) {
            validationErrors.add("Submitter phone is missing. Please set your work phone # in provider record");
        }
        if (StringUtils.isEmpty(sender)) {
            validationErrors.add("Sender is not set. Please set clinic information in Administration");
        }
        if (StringUtils.isEmpty(sourceVersion)) {
            validationErrors.add("OSCAR version is not set. Please set build information in properties file");
        }
        if (StringUtils.isEmpty(phu) || StringUtils.isEmpty(phuName)) {
            validationErrors.add("No PHU found. Please set clinic wide PHU in properties file or set in patient master record");
        }

        String patientId = null;
        String patientName = null;
        String patientHin = null;
        String patientPhone = null;
        String patientGender = null;
        String patientDob = null;
        String patientAddress = null;
        String patientCity = null;
        String patientState = null;
        String patientPostal = null;

        if (patient != null) {
            patientId = patient.getId();
            patientName = getPatientName(patient);
            patientHin = getHin(patient);
            patientPhone = getPatientPhone(patient);
            patientGender = patient.getGender() == null ? null : patient.getGender().toString();
            patientDob = patient.getBirthDate() == null ? null : patient.getBirthDate().toString();
            if (patient.getAddress() != null && !patient.getAddress().isEmpty()) {
                var address = patient.getAddress().get(0);
                if (address.getLine() != null && !address.getLine().isEmpty()) {
                    patientAddress = address.getLine().get(0).asStringValue();
                }
                patientCity = address.getCity();
                patientState = address.getState();
                patientPostal = address.getPostalCode();
                if (patientCity == null) {
                    validationErrors.add("Patient city is required");
                }
                if (patientState == null) {
                    validationErrors.add("Patient province is required");
                }
                if (patientPostal == null) {
                    validationErrors.add("Patient postal code is required");
                }
            }
        } else {
            validationErrors.add("Missing Patient resource");
        }

        if (StringUtils.isEmpty(patientName)) {
            validationErrors.add("Patient name is required");
        }
        if (StringUtils.isEmpty(patientHin)) {
            validationErrors.add("Patient health card # is required");
        }
        if (StringUtils.isEmpty(patientGender)) {
            validationErrors.add("Patient gender is required");
        }
        if (StringUtils.isEmpty(patientDob)) {
            validationErrors.add("Patient birth date is required");
        }

        List<ImmunizationRow> rows = new ArrayList<>();
        for (Immunization immunization : immunizations.values()) {
            Practitioner performer = findPerformer(immunization, performingPractitioners);
            if (immunization == null) {
                validationErrors.add("Missing Immunization");
                continue;
            }
            CVCImmunization cvcImm = cvcManager.getBrandNameImmunizationBySnomedCode(
                    user, getVaccineCode(immunization, 0));
            boolean ispa = cvcImm != null && cvcImm.isIspa();
            boolean external = !immunization.getPrimarySource();

            if (getVaccineCode(immunization) == null) {
                validationErrors.add("Missing required immunization SNOMED identifier");
            }
            Date administered = immunization.getDate();
            if (administered == null) {
                validationErrors.add("Missing required immunization date");
            }
            boolean historical = DhirReviewDates.isHistorical(administered, timestamp);

            if (!immunization.getPrimarySource() && immunization.getReportOrigin() == null) {
                validationErrors.add("Missing required report origin. This is requied when primary source is false");
            }
            if (ispa && !historical && !external && StringUtils.isEmpty(immunization.getLotNumber())) {
                validationErrors.add("Lot# is required for current ISPA immunizations");
            }
            if (ispa && !historical && !external && immunization.getExpirationDate() == null) {
                validationErrors.add("Expiration Date is required for current ISPA immunizations");
            }
            if (ispa && !historical && !external && getRoute(immunization) == null) {
                validationErrors.add("Route is required for current ISPA immunizations");
            }
            if (ispa && !historical && !external
                    && (immunization.getDoseQuantity() == null
                    || immunization.getDoseQuantity().getValue() == null
                    || immunization.getDoseQuantity().getUnit() == null)) {
                validationErrors.add("Dose is required for current ISPA immunizations");
            }
            if (ispa && !historical && !external && immunization.getExplanation() == null) {
                validationErrors.add("Explanation is required for current ISPA immunizations");
            }

            if (performer == null) {
                validationErrors.add("Missing Performing Practitioner for immunization");
            } else if (ispa && !historical && !external) {
                if (getPractitionerCollegeIdType(performer) == null || getPractitionerCollegeId(performer) == null) {
                    validationErrors.add("Set college ID and Type for performing practitioner");
                }
                if (getPractitionerName(performer) == null) {
                    validationErrors.add("Name required for performing practitioner");
                }
                if (getPractitionerQualification(performer) == null) {
                    validationErrors.add("Missing qualifications for performing practitioner");
                }
            }

            rows.add(new ImmunizationRow(
                    Objects.toString(getVaccineCode(immunization, 0), ""),
                    Objects.toString(getVaccineCodeDisplay(immunization, 0), ""),
                    Objects.toString(immunization.getDate(), ""),
                    String.valueOf(immunization.getPrimarySource()),
                    !immunization.getPrimarySource(),
                    Objects.toString(getReportOrigin(immunization), ""),
                    orNa(immunization.getLotNumber()),
                    orNa(immunization.getExpirationDate()),
                    orNa(getSite(immunization)),
                    orNa(getRoute(immunization)),
                    orNa(getDoseQuantity(immunization)),
                    orNa(getDoseUnit(immunization)),
                    orNa(getReason(immunization)),
                    performer == null ? "" : Objects.toString(performer.getId(), ""),
                    orNa(getPractitionerName(performer)),
                    orNa(getPractitionerCollegeIdType(performer)),
                    orNa(getPractitionerCollegeId(performer)),
                    orNa(getPractitionerQualification(performer))));
        }

        return new DhirReviewViewModel(
                !hasOneIdEmail,
                bundle == null ? "" : Objects.toString(bundle.getId(), ""),
                editPreventionUrl,
                new SubmitterInfo(orNa(submitterName), orNa(submitterUsername), orNa(submitterPhone)),
                new SourceInfo(
                        Objects.toString(sourceName, ""),
                        Objects.toString(sourceSoftware, ""),
                        orNa(sourceVersion),
                        orNa(sourceEndpoint)),
                orNa(sender),
                new OrganizationInfo(orNa(phu), orNa(phuName)),
                new PatientInfo(
                        Objects.toString(patientId, ""),
                        orNa(patientName),
                        orNa(patientHin),
                        orNa(patientPhone),
                        orNa(patientGender),
                        orNa(patientDob),
                        StringUtils.trimToEmpty(patientAddress),
                        StringUtils.trimToEmpty(patientCity),
                        StringUtils.trimToEmpty(patientState),
                        StringUtils.trimToEmpty(patientPostal)),
                rows,
                validationErrors,
                !validationErrors.isEmpty());
    }

    private static String orNa(Object value) {
        return value != null ? String.valueOf(value) : NOT_AVAILABLE;
    }

    private static Practitioner findPerformer(Immunization immunization,
            Map<String, Practitioner> performingPractitioners) {
        if (immunization == null || immunization.getPractitioner() == null
                || immunization.getPractitioner().isEmpty()) {
            return null;
        }
        var actor = immunization.getPractitioner().get(0).getActor();
        if (actor == null || actor.getReference() == null) {
            return null;
        }
        String[] parts = actor.getReference().split("/");
        return parts.length > 1 ? performingPractitioners.get(parts[1]) : null;
    }

    private static String getPractitionerName(Practitioner p) {
        if (p == null || p.getName() == null || p.getName().isEmpty()) {
            return null;
        }
        HumanName name = p.getName().get(0);
        if (name.getGiven() == null || name.getGiven().isEmpty()) {
            return null;
        }
        return name.getFamily() + ", " + name.getGiven().get(0).asStringValue();
    }

    private static String getOneId(Practitioner p) {
        if (p == null || p.getIdentifier() == null) {
            return null;
        }
        for (Identifier id : p.getIdentifier()) {
            if (ONE_ID_SYSTEM.equals(id.getSystem())) {
                return id.getValue();
            }
        }
        return null;
    }

    private static String getPractitionerPhone(Practitioner p) {
        if (p == null || p.getTelecom() == null) {
            return null;
        }
        for (ContactPoint cp : p.getTelecom()) {
            if (cp.getSystem() != null && cp.getUse() != null
                    && "PHONE".equals(cp.getSystem().toString())
                    && "WORK".equals(cp.getUse().toString())) {
                return cp.getValue();
            }
        }
        return null;
    }

    private static String getPatientName(Patient p) {
        if (p == null || p.getName() == null || p.getName().isEmpty()) {
            return null;
        }
        HumanName name = p.getName().get(0);
        if (name.getGiven() == null || name.getGiven().isEmpty()) {
            return null;
        }
        return name.getFamily() + ", " + name.getGiven().get(0).asStringValue();
    }

    private static String getHin(Patient p) {
        if (p == null || p.getIdentifier() == null) {
            return null;
        }
        for (Identifier id : p.getIdentifier()) {
            if (HCN_SYSTEM.equals(id.getSystem())) {
                return id.getValue();
            }
        }
        return null;
    }

    private static String getPatientPhone(Patient p) {
        if (p == null || p.getTelecom() == null) {
            return null;
        }
        for (ContactPoint cp : p.getTelecom()) {
            if (cp.getSystem() != null && cp.getUse() != null
                    && "PHONE".equals(cp.getSystem().toString())
                    && "HOME".equals(cp.getUse().toString())) {
                return cp.getValue();
            }
        }
        return null;
    }

    private static String getPractitionerCollegeId(Practitioner p) {
        if (p == null || p.getIdentifier() == null || p.getIdentifier().isEmpty()) {
            return null;
        }
        return p.getIdentifier().get(0).getValue();
    }

    private static String getPractitionerQualification(Practitioner p) {
        if (p == null || p.getQualification() == null || p.getQualification().isEmpty()) {
            return null;
        }
        PractitionerQualificationComponent pqc = p.getQualification().get(0);
        CodeableConcept cc = pqc.getCode();
        if (cc != null && cc.getCoding() != null && !cc.getCoding().isEmpty()) {
            Coding c = cc.getCoding().get(0);
            if (DESIGNATION_SYSTEM.equals(c.getSystem()) && c.getCode() != null && c.getDisplay() != null) {
                return c.getCode();
            }
        }
        return null;
    }

    private static String getPractitionerCollegeIdType(Practitioner p) {
        if (p == null || p.getIdentifier() == null || p.getIdentifier().isEmpty()) {
            return null;
        }
        Identifier id = p.getIdentifier().get(0);
        if (NURSE_LICENSE_SYSTEM.equals(id.getSystem())) {
            return "CNO";
        }
        if (PHYSICIAN_LICENSE_SYSTEM.equals(id.getSystem())) {
            return "CPSO";
        }
        if (PHARMACIST_LICENSE_SYSTEM.equals(id.getSystem())) {
            return "OCP";
        }
        return null;
    }

    private static String getVaccineCode(Immunization i, int index) {
        if (i != null && i.getVaccineCode() != null && i.getVaccineCode().getCoding() != null
                && i.getVaccineCode().getCoding().size() > index) {
            return i.getVaccineCode().getCoding().get(index).getCode();
        }
        return null;
    }

    private static String getVaccineCode(Immunization i) {
        return getVaccineCode(i, 0);
    }

    private static String getVaccineCodeDisplay(Immunization i, int index) {
        if (i != null && i.getVaccineCode() != null && i.getVaccineCode().getCoding() != null
                && i.getVaccineCode().getCoding().size() > index) {
            return i.getVaccineCode().getCoding().get(index).getDisplay();
        }
        return null;
    }

    private static String getReportOrigin(Immunization i) {
        if (i != null && i.getReportOrigin() != null && i.getReportOrigin().getCoding() != null
                && !i.getReportOrigin().getCoding().isEmpty()) {
            return i.getReportOrigin().getCoding().get(0).getDisplay();
        }
        return null;
    }

    private static String getSite(Immunization immunization) {
        return immunization != null && immunization.getSite() != null ? immunization.getSite().getText() : null;
    }

    private static String getRoute(Immunization immunization) {
        if (immunization != null && immunization.getRoute() != null && immunization.getRoute().getCoding() != null
                && !immunization.getRoute().getCoding().isEmpty()) {
            return immunization.getRoute().getCoding().get(0).getDisplay();
        }
        return null;
    }

    private static String getDoseQuantity(Immunization i) {
        if (i != null && i.getDoseQuantity() != null && i.getDoseQuantity().getValue() != null) {
            // The dose is a decimal built from a double, so its own text is "1.0" for a dose of 1 and
            // "1.0E+7" for ten million; a trailing zero is read as ten times the dose (#6185).
            return DoseText.of(i.getDoseQuantity().getValue());
        }
        return null;
    }

    private static String getDoseUnit(Immunization i) {
        return i != null && i.getDoseQuantity() != null ? i.getDoseQuantity().getUnit() : null;
    }

    private static String getReason(Immunization i) {
        if (i != null && i.getExplanation() != null && i.getExplanation().getReason() != null
                && !i.getExplanation().getReason().isEmpty()
                && i.getExplanation().getReason().get(0).getCoding() != null
                && !i.getExplanation().getReason().get(0).getCoding().isEmpty()) {
            return i.getExplanation().getReason().get(0).getCoding().get(0).getDisplay();
        }
        return null;
    }
}
