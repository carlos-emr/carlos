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
package io.github.carlos_emr.carlos.integration.fhir.r4;

import org.hl7.fhir.r4.model.Coding;
import org.hl7.fhir.r4.model.StringType;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.commn.model.Provider;
import java.util.Locale;
import java.util.Optional;
import org.hl7.fhir.r4.model.Address;
import org.hl7.fhir.r4.model.CodeableConcept;
import org.hl7.fhir.r4.model.DocumentReference;
import org.hl7.fhir.r4.model.Enumerations;
import org.hl7.fhir.r4.model.Identifier;
import org.hl7.fhir.r4.model.Location;
import org.hl7.fhir.r4.model.Organization;
import org.hl7.fhir.r4.model.Patient;
import org.hl7.fhir.r4.model.Practitioner;
import org.hl7.fhir.r4.model.PractitionerRole;
import org.hl7.fhir.r4.model.Reference;

/** Projections backed by the common clinic and patient tables. */
@SuppressFBWarnings(
        value = "IMPROPER_UNICODE",
        justification = "ASCII demographic sex code normalization using Locale.ROOT")
public final class ClinicalResourceMapper {

    private ClinicalResourceMapper() {
    }

    /** Canonical FHIR Organization id for the local CARLOS clinic. */
    public static final String LOCAL_ORGANIZATION_ID = "org-carlos-clinic";

    /** Canonical FHIR Location id for the local CARLOS clinic. */
    public static final String LOCAL_LOCATION_ID = "loc-carlos-clinic";

    /**
     * Projects a CARLOS {@link Demographic} row into a FHIR R4 {@link Patient} using the explicit
     * Canadian health card issuer system recorded on the patient record.
     *
     * @param demo Demographic CARLOS patient entity
     * @return Patient FHIR R4 Patient resource
     */
    public static Patient toFhirPatient(Demographic demo) {
        Patient patient = new Patient();
        patient.setId(String.valueOf(demo.getDemographicNo()));
        String hin = demo.getHin() == null ? "" : demo.getHin().replaceAll("[^0-9A-Za-z]", "");
        if (!hin.isEmpty()) {
            // An unknown issuer leaves system unset. The chart still owns the recorded number.
            var system = CanadianIdentifierSystems.forHealthCardType(demo.getHcType());
            Identifier number = new Identifier().setValue(hin);
            system.ifPresent(number::setSystem);
            number.setType(new CodeableConcept().addCoding(new Coding()
                    .setSystem("http://terminology.hl7.org/CodeSystem/v2-0203").setCode("JHN"))
                    .setText("Health card number"));
            if (system.isPresent() && system.equals(CanadianIdentifierSystems.forHealthCardType("ON"))
                    && demo.getVer() != null && !demo.getVer().isBlank()) {
                number.addExtension("http://ehealthontario.ca/fhir/StructureDefinition/ext-id-health-card-version-code",
                        new StringType(demo.getVer().trim()));
            }
            patient.addIdentifier(number);
        }
        var name = patient.addName();
        if (demo.getLastName() != null && !demo.getLastName().isBlank()) {
            name.setFamily(demo.getLastName().trim());
        }
        if (demo.getFirstName() != null && !demo.getFirstName().isBlank()) {
            name.addGiven(demo.getFirstName().trim());
        }
        if (demo.getSex() != null) {
            String sex = demo.getSex().trim().toUpperCase(Locale.ROOT);
            switch (sex) {
                case "M" -> patient.setGender(Enumerations.AdministrativeGender.MALE);
                case "F" -> patient.setGender(Enumerations.AdministrativeGender.FEMALE);
                case "O", "X" -> patient.setGender(Enumerations.AdministrativeGender.OTHER);
                default -> patient.setGender(Enumerations.AdministrativeGender.UNKNOWN);
            }
        }
        parseStrictBirthDate(demo).ifPresent(dob -> patient.getBirthDateElement().setValueAsString(dob.toString()));
        return patient;
    }

    /**
     * Strictly parses a legacy {@link Demographic}'s string birth date components into an ISO
     * {@link java.time.LocalDate}, returning empty rather than throwing or leniently rolling over
     * malformed dates (such as {@code 0000-00-00} or month {@code 99}).
     *
     * @param demo Demographic CARLOS patient entity
     * @return Optional&lt;LocalDate&gt; validated calendar birth date
     */
    static Optional<java.time.LocalDate> parseStrictBirthDate(Demographic demo) {
        if (demo == null) {
            return Optional.empty();
        }
        String y = demo.getYearOfBirth();
        String m = demo.getMonthOfBirth();
        String d = demo.getDateOfBirth();
        if (y == null || m == null || d == null || y.isBlank() || m.isBlank() || d.isBlank()) {
            return Optional.empty();
        }
        try {
            int year = Integer.parseInt(y.trim());
            int month = Integer.parseInt(m.trim());
            int day = Integer.parseInt(d.trim());
            if (year < 1800 || year > 2200) {
                return Optional.empty();
            }
            return Optional.of(java.time.LocalDate.of(year, month, day));
        } catch (NumberFormatException | java.time.DateTimeException ignored) {
            return Optional.empty();
        }
    }

    /**
     * Projects a CARLOS {@link Provider} row into a FHIR R4 {@link Practitioner}, deriving
     * {@code active} from {@code provider.status} and mapping regulatory identifiers via
     * {@link CanadianIdentifierSystems#forPractitionerType(String, boolean)}.
     *
     * @param provider Provider CARLOS clinician entity
     * @param ontario  boolean {@code true} only for Ontario billing regions
     * @return Practitioner FHIR R4 Practitioner resource
     */
    public static Practitioner toFhirPractitioner(Provider provider, boolean ontario) {
        Practitioner p = new Practitioner();
        p.setId(provider.getProviderNo());
        p.setActive(isProviderActive(provider));
        Optional<String> systemOpt = CanadianIdentifierSystems.forPractitionerType(
                provider.getPractitionerNoType(), ontario);
        if (systemOpt.isPresent() && provider.getPractitionerNo() != null && !provider.getPractitionerNo().isBlank()) {
            p.addIdentifier(new Identifier()
                    .setSystem(systemOpt.get())
                    .setValue(provider.getPractitionerNo().trim()));
        }
        var name = p.addName();
        if (provider.getLastName() != null && !provider.getLastName().isBlank()) {
            name.setFamily(provider.getLastName().trim());
        }
        if (provider.getFirstName() != null && !provider.getFirstName().isBlank()) {
            name.addGiven(provider.getFirstName().trim());
        }
        return p;
    }

    /**
     * Projects a CARLOS {@link Provider} row into a FHIR R4 {@link PractitionerRole}, reflecting
     * {@code provider.status} in {@code PractitionerRole.active}.
     *
     * @param provider Provider CARLOS clinician entity
     * @return PractitionerRole FHIR R4 PractitionerRole resource
     */
    public static PractitionerRole toFhirPractitionerRole(Provider provider) {
        PractitionerRole role = new PractitionerRole();
        role.setId("pr-" + provider.getProviderNo());
        role.setActive(isProviderActive(provider));
        role.setPractitioner(new Reference("Practitioner/" + provider.getProviderNo()));
        if (provider.getProviderType() != null && !provider.getProviderType().isBlank()) {
            role.addCode(new CodeableConcept().setText(provider.getProviderType().trim()));
        }
        return role;
    }

    /**
     * Returns whether a CARLOS {@link Provider} is explicitly active ({@code status == "1"}),
     * failing closed when {@code status} is {@code null} or blank.
     *
     * @param provider Provider CARLOS clinician entity
     * @return boolean {@code true} only when status is {@code "1"}
     */
    public static boolean isProviderActive(Provider provider) {
        if (provider == null) {
            return false;
        }
        String status = provider.getStatus();
        return status != null && "1".equals(status.trim());
    }

    /**
     * Projects a CARLOS {@link Document} row into a metadata-only FHIR R4 {@link DocumentReference}.
     * Callers must enforce stored-document authorization before calling this mapper.
     *
     * @param doc           Document CARLOS stored document entity
     * @param demographicNo int authorized owning patient demographic number
     * @return DocumentReference FHIR R4 DocumentReference resource
     */
    public static DocumentReference toFhirDocumentReference(Document doc, int demographicNo) {
        DocumentReference dr = new DocumentReference();
        dr.setId(String.valueOf(doc.getDocumentNo()));
        dr.setStatus(Enumerations.DocumentReferenceStatus.CURRENT);
        dr.setSubject(new Reference("Patient/" + demographicNo));
        if (doc.getDoctype() != null && !doc.getDoctype().isBlank()) {
            dr.setType(new CodeableConcept().setText(doc.getDoctype()));
        }
        if (doc.getDocdesc() != null && !doc.getDocdesc().isBlank()) {
            dr.setDescription(doc.getDocdesc());
        }
        if (doc.getObservationdate() != null) {
            dr.setDate(doc.getObservationdate());
        }
        var content = dr.addContent();
        String contentType = doc.getContenttype();
        content.getAttachment().setContentType(
                (contentType != null && !contentType.isBlank()) ? contentType.trim() : "application/pdf");
        if (doc.getDocfilename() != null) {
            content.getAttachment().setTitle(doc.getDocfilename());
        }
        return dr;
    }

    /**
     * Projects the local CARLOS {@link Clinic} into a FHIR R4 {@link Organization}.
     *
     * @param clinic Clinic local clinic record (may be {@code null})
     * @return Organization FHIR R4 Organization resource
     */
    public static Organization toFhirOrganization(Clinic clinic) {
        Organization org = new Organization();
        org.setId(LOCAL_ORGANIZATION_ID);
        org.setActive(true);
        String name = (clinic != null && clinic.getClinicName() != null && !clinic.getClinicName().isBlank())
                ? clinic.getClinicName().trim()
                : "CARLOS EMR Clinic";
        org.setName(name);
        if (clinic != null) {
            Address addr = buildClinicAddress(clinic);
            if (addr != null) {
                org.addAddress(addr);
            }
        }
        return org;
    }

    /**
     * Projects the local CARLOS {@link Clinic} into a FHIR R4 {@link Location}.
     *
     * @param clinic Clinic local clinic record (may be {@code null})
     * @return Location FHIR R4 Location resource
     */
    public static Location toFhirLocation(Clinic clinic) {
        Location loc = new Location();
        loc.setId(LOCAL_LOCATION_ID);
        loc.setStatus(Location.LocationStatus.ACTIVE);
        String name = (clinic != null && clinic.getClinicName() != null && !clinic.getClinicName().isBlank())
                ? clinic.getClinicName().trim()
                : "CARLOS EMR Clinic";
        loc.setName(name);
        loc.setManagingOrganization(new Reference("Organization/" + LOCAL_ORGANIZATION_ID));
        if (clinic != null) {
            Address addr = buildClinicAddress(clinic);
            if (addr != null) {
                loc.setAddress(addr);
            }
        }
        return loc;
    }

    private static Address buildClinicAddress(Clinic clinic) {
        Address addr = new Address();
        boolean populated = false;
        if (clinic.getClinicAddress() != null && !clinic.getClinicAddress().isBlank()) {
            addr.addLine(clinic.getClinicAddress().trim());
            populated = true;
        }
        if (clinic.getClinicCity() != null && !clinic.getClinicCity().isBlank()) {
            addr.setCity(clinic.getClinicCity().trim());
            populated = true;
        }
        if (clinic.getClinicProvince() != null && !clinic.getClinicProvince().isBlank()) {
            addr.setState(clinic.getClinicProvince().trim());
            populated = true;
        }
        if (clinic.getClinicPostal() != null && !clinic.getClinicPostal().isBlank()) {
            addr.setPostalCode(clinic.getClinicPostal().trim());
            populated = true;
        }
        return populated ? addr : null;
    }
}
