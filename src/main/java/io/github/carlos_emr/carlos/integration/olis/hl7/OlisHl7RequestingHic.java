/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.olis.hl7;

import io.github.carlos_emr.carlos.integration.olis.config.OlisValidationException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * The health information custodian (HIC) on whose behalf OLIS is asked, as the Requesting HIC parameter
 * {@code @ZRP.1} of the OLIS Interface Specification states it: a licensed practitioner or an organization.
 *
 * @param identifier     String licence number, or {@code OID:instance} of an organization
 * @param identifierType String licence type of Table 90 of the specification, or {@code ISO} for an organization
 * @param lastName       String last name, or the name of the organization
 * @param firstName      String first name (empty for an organization)
 * @param secondName     String second name (empty when not known)
 * @since 2026-12-25
 */
public record OlisHl7RequestingHic(
        String identifier, String identifierType, String lastName, String firstName, String secondName) {

    private static final String ORGANIZATION_TYPE = "ISO";

    /** Table 90 of the specification: physician, dentist, nurse practitioner, midwife, naturopath, pharmacist. */
    private static final List<String> LICENCE_TYPES = List.of("MDL", "DDSL", "NPL", "ML", "NAT", "PHARM");

    /** The licence types that a CARLOS provider record keeps, as OLIS names them. */
    private static final Map<String, String> BY_PROVIDER_RECORD_TYPE =
            Map.of("CPSO", "MDL", "CNORNP", "NPL", "CMO", "ML", "OCP", "PHARM");

    /** The possessive "++" keeps the match from using a stack frame for every number of a long identifier. */
    private static final Pattern ORGANIZATION_IDENTIFIER = Pattern.compile("[0-9]+(?:\\.[0-9]+)++:[^\\s:]+");

    /** Trims every value. */
    public OlisHl7RequestingHic {
        identifier = trimmed(identifier);
        identifierType = trimmed(identifierType).toUpperCase(Locale.ROOT);
        lastName = trimmed(lastName);
        firstName = trimmed(firstName);
        secondName = trimmed(secondName);
        if (identifier.isEmpty() || lastName.isEmpty()) {
            throw new OlisValidationException(
                    "OLIS needs the licence number and last name, or the identifier and name, of the requesting custodian");
        }
        if (!ORGANIZATION_TYPE.equals(identifierType) && !LICENCE_TYPES.contains(identifierType)) {
            throw new OlisValidationException("OLIS does not define the licence type of the requesting practitioner");
        }
    }

    /**
     * Returns the custodian for a practitioner licensed in Ontario.
     *
     * @param licenceNumber String licence number
     * @param licenceType   String licence type, as OLIS or as a CARLOS provider record names it
     * @param lastName      String last name in the register of the college
     * @param firstName     String first name (nullable)
     * @param secondName    String second name (nullable)
     * @return OlisHl7RequestingHic the practitioner
     * @throws OlisValidationException when the number, a published type or the last name is missing
     */
    public static OlisHl7RequestingHic practitioner(
            String licenceNumber, String licenceType, String lastName, String firstName, String secondName) {
        return new OlisHl7RequestingHic(
                licenceNumber, publishedLicenceType(licenceType), lastName, firstName, secondName);
    }

    /**
     * Returns the custodian for a health care organization.
     *
     * @param identifier String identifier in the form {@code OID:instance}
     * @param name       String name of the organization
     * @return OlisHl7RequestingHic the organization
     * @throws OlisValidationException when the identifier has another form or the name is missing
     */
    public static OlisHl7RequestingHic organization(String identifier, String name) {
        if (!isOrganizationIdentifier(identifier)) {
            throw new OlisValidationException("The OLIS identifier of an organization has the form OID:instance");
        }
        return new OlisHl7RequestingHic(identifier, ORGANIZATION_TYPE, name, "", "");
    }

    /**
     * Returns whether a value has the published form {@code OID:instance} of an organization or facility.
     *
     * @param identifier String candidate (nullable)
     * @return boolean {@code true} for {@code 2.16.840.1.113883.3.59.1:4004} and the like
     */
    public static boolean isOrganizationIdentifier(String identifier) {
        return ORGANIZATION_IDENTIFIER.matcher(trimmed(identifier)).matches();
    }

    /**
     * Returns the licence type that OLIS defines for a type as OLIS or a CARLOS provider record names it.
     *
     * @param licenceType String for example {@code MDL} or {@code CPSO} (nullable)
     * @return String published type, or an empty string for a type that OLIS does not define
     */
    public static String publishedLicenceType(String licenceType) {
        String type = trimmed(licenceType).toUpperCase(Locale.ROOT);
        return LICENCE_TYPES.contains(type) ? type : BY_PROVIDER_RECORD_TYPE.getOrDefault(type, "");
    }

    /**
     * Returns whether the custodian is an organization and not a practitioner.
     *
     * @return boolean {@code true} for an organization
     */
    public boolean isOrganization() {
        return ORGANIZATION_TYPE.equals(identifierType);
    }

    private static String trimmed(String raw) {
        return raw == null ? "" : raw.trim();
    }
}
