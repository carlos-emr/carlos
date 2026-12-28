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
package io.github.carlos_emr.carlos.integration.olis.hl7;

import io.github.carlos_emr.carlos.integration.olis.config.OlisValidationException;
import io.github.carlos_emr.carlos.integration.pcoi.PcoiConsentCodes;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * What an OLIS HL7 query asks for, for the query types of {@link OlisHl7QueryProfile}, with the consent override
 * that {@code Z01} and {@code Z02} can state. Who asks is given to {@link OlisHl7QueryBuilder} beside it.
 *
 * <p>{@link #toString()} strictly omits patient identifiers, names, DOBs, and override free text.</p>
 *
 * @since 2026-12-20
 */
public final class OlisHl7QueryRequest {

    private final OlisHl7QueryProfile profile;
    private final Integer demographicNo;
    private final String patientHin;
    private final String patientMrn;
    private final String patientMrnAssigningAuthority;
    private final LocalDate patientDob;
    private final String patientSex;
    private final String patientLastName;
    private final String patientFirstName;
    private final String patientSecondName;
    private final String placerGroupNumber;
    private final String placerGroupAuthority;
    private final String practitionerLicenseNumber;
    private final String practitionerLicenseType;
    private final String providerNo;
    private final String destinationLabLicense;
    private final String facilityId;
    private final Instant startTimestamp;
    private final Instant endTimestamp;
    private final List<String> requestCodes;
    private final List<String> resultCodes;
    private final String continuationPointer;
    private final int maxQuantity;
    private final boolean consentOverrideActive;
    private final String overridingPractitionerLicense;
    private final String overridingPractitionerLicenseType;
    private final String consentBlockIndicator;
    private final PcoiConsentCodes.ConsentBasis consentBasis;
    private final String consentOverrideReason;
    private final String substituteFirstName;
    private final String substituteLastName;
    private final boolean consentOverrideWithdrawn;

    private OlisHl7QueryRequest(Builder b) {
        this.profile = Objects.requireNonNull(b.profile, "profile");
        this.demographicNo = b.demographicNo;
        this.patientHin = trimToNull(b.patientHin);
        this.patientMrn = trimToNull(b.patientMrn);
        this.patientMrnAssigningAuthority = trimToNull(b.patientMrnAssigningAuthority);
        this.patientDob = b.patientDob;
        this.patientSex = normalizeSex(b.patientSex);
        this.patientLastName = trimToNull(b.patientLastName);
        this.patientFirstName = trimToNull(b.patientFirstName);
        this.patientSecondName = trimToNull(b.patientSecondName);
        this.placerGroupNumber = trimToNull(b.placerGroupNumber);
        this.placerGroupAuthority = trimToNull(b.placerGroupAuthority);
        this.practitionerLicenseNumber = trimToNull(b.practitionerLicenseNumber);
        this.practitionerLicenseType = normalizeUpper(b.practitionerLicenseType);
        this.providerNo = trimToNull(b.providerNo);
        this.destinationLabLicense = trimToNull(b.destinationLabLicense);
        this.facilityId = trimToNull(b.facilityId);
        this.startTimestamp = b.startTimestamp;
        this.endTimestamp = b.endTimestamp;
        this.requestCodes = b.requestCodes == null ? List.of() : Collections.unmodifiableList(List.copyOf(b.requestCodes));
        this.resultCodes = b.resultCodes == null ? List.of() : Collections.unmodifiableList(List.copyOf(b.resultCodes));
        this.continuationPointer = trimToNull(b.continuationPointer);
        this.maxQuantity = b.maxQuantity <= 0 ? 100 : Math.min(b.maxQuantity, 500);
        this.consentOverrideActive = b.consentOverrideActive;
        this.overridingPractitionerLicense = trimToNull(b.overridingPractitionerLicense);
        this.overridingPractitionerLicenseType = normalizeUpper(b.overridingPractitionerLicenseType);
        this.consentBlockIndicator = normalizeUpper(b.consentBlockIndicator);
        this.consentBasis = b.consentBasis;
        this.consentOverrideReason = trimToNull(b.consentOverrideReason);
        this.substituteFirstName = trimToNull(b.substituteFirstName);
        this.substituteLastName = trimToNull(b.substituteLastName);
        this.consentOverrideWithdrawn = b.consentOverrideWithdrawn;

        validateByProfile();
    }

    /**
     * Creates a new builder for a specific OLIS HL7 query profile.
     *
     * @param profile OlisHl7QueryProfile target query profile
     * @return Builder fluent builder
     */
    public static Builder builder(OlisHl7QueryProfile profile) {
        return new Builder(profile);
    }

    /**
     * Asks for the next part of an answer: OLIS wants the original query with all its parameters again.
     *
     * @param pointer String pointer that OLIS sent with the part before
     * @return OlisHl7QueryRequest the same query with the pointer
     */
    public OlisHl7QueryRequest continuedAt(String pointer) {
        return new Builder(this).continuationPointer(pointer).build();
    }

    private void validateByProfile() {
        if (startTimestamp != null && endTimestamp != null && endTimestamp.isBefore(startTimestamp)) {
            throw new OlisValidationException("HL7 query end timestamp must not precede start timestamp");
        }
        if (consentOverrideActive) {
            if (!profile.supportsInlineConsentOverride()) {
                throw new OlisValidationException(
                        "Inline HL7 consent override is supported only on Z01 and Z02 queries");
            }
            if (overridingPractitionerLicense == null || overridingPractitionerLicenseType == null) {
                throw new OlisValidationException(
                        "Overriding practitioner license and its type are required when inline consent override is active");
            }
            if (consentBasis == null) {
                throw new OlisValidationException(
                        "Consent basis is required when inline consent override is active");
            }
            if (consentOverrideReason == null || consentOverrideReason.length() > 500) {
                throw new OlisValidationException(
                        "Consent override justification reason is required (1..500 characters)");
            }
        }
        if (consentOverrideWithdrawn && (consentOverrideActive || !profile.supportsInlineConsentOverride())) {
            throw new OlisValidationException(
                    "A consent override is withdrawn with a Z01 or Z02 query that does not override consent again");
        }
        switch (profile) {
            case Z01:
                requirePatientIdentity();
                if (patientDob == null) {
                    throw new OlisValidationException("Z01 query requires patient date of birth");
                }
                break;
            case Z02:
                requirePatientIdentity();
                if (placerGroupNumber == null) {
                    throw new OlisValidationException("Z02 query requires Placer Group Number (ORC-4)");
                }
                break;
            case Z04:
                if (practitionerLicenseNumber == null) {
                    throw new OlisValidationException("Z04 query requires practitioner license number");
                }
                if (practitionerLicenseType == null) {
                    throw new OlisValidationException("Z04 query requires practitioner license type (e.g. MDL, NPL)");
                }
                break;
            case Z05:
                if (destinationLabLicense == null) {
                    throw new OlisValidationException("Z05 query requires destination laboratory license");
                }
                break;
            case Z06:
                if (facilityId == null) {
                    throw new OlisValidationException("Z06 query requires the identifier of the ordering facility");
                }
                break;
            case Z07:
            case Z08:
                // Table 60 of the specification gives these two only a period and a quantity limit.
                break;
            case Z50:
                if (patientLastName == null || patientDob == null || patientSex == null) {
                    throw new OlisValidationException("Z50 query requires patient last name, sex and date of birth");
                }
                break;
            default:
                throw new OlisValidationException("Unsupported OLIS HL7 query profile");
        }
    }

    private void requirePatientIdentity() {
        if (patientHin == null && patientMrn == null) {
            throw new OlisValidationException(profile.getCode() + " query requires patient HIN or MRN");
        }
    }

    public OlisHl7QueryProfile getProfile() {
        return profile;
    }

    public Integer getDemographicNo() {
        return demographicNo;
    }

    public String getPatientHin() {
        return patientHin;
    }

    public String getPatientMrn() {
        return patientMrn;
    }

    public String getPatientMrnAssigningAuthority() {
        return patientMrnAssigningAuthority;
    }

    public LocalDate getPatientDob() {
        return patientDob;
    }

    public String getPatientSex() {
        return patientSex;
    }

    public String getPatientLastName() {
        return patientLastName;
    }

    public String getPatientFirstName() {
        return patientFirstName;
    }

    public String getPatientSecondName() {
        return patientSecondName;
    }

    public String getPlacerGroupNumber() {
        return placerGroupNumber;
    }

    /** Returns the organization ({@code OID:instance}) that gave the placer group number. */
    public String getPlacerGroupAuthority() {
        return placerGroupAuthority;
    }

    public String getPractitionerLicenseNumber() {
        return practitionerLicenseNumber;
    }

    public String getPractitionerLicenseType() {
        return practitionerLicenseType;
    }

    /** Returns the CARLOS provider for whom an automatic query asks. */
    public String getProviderNo() {
        return providerNo;
    }

    public String getDestinationLabLicense() {
        return destinationLabLicense;
    }

    public String getFacilityId() {
        return facilityId;
    }

    /**
     * For whom OLIS is asked, for the transaction log. It is not part of the message.
     *
     * @return String the provider number of the practitioner or, when none was given, the practitioner's licence
     *         ({@code MDL:12345}) or the facility of the message; {@code null} when the message names neither
     */
    public String getRequestingPractitioner() {
        if (providerNo != null) {
            return providerNo;
        }
        return practitionerLicenseNumber != null
                ? practitionerLicenseType + ":" + practitionerLicenseNumber : facilityId;
    }

    public Instant getStartTimestamp() {
        return startTimestamp;
    }

    public Instant getEndTimestamp() {
        return endTimestamp;
    }

    public List<String> getRequestCodes() {
        return requestCodes;
    }

    public List<String> getResultCodes() {
        return resultCodes;
    }

    public String getContinuationPointer() {
        return continuationPointer;
    }

    public int getMaxQuantity() {
        return maxQuantity;
    }

    public boolean isConsentOverrideActive() {
        return consentOverrideActive;
    }

    public String getOverridingPractitionerLicense() {
        return overridingPractitionerLicense;
    }

    public String getOverridingPractitionerLicenseType() {
        return overridingPractitionerLicenseType;
    }

    public String getConsentBlockIndicator() {
        return consentBlockIndicator;
    }

    public PcoiConsentCodes.ConsentBasis getConsentBasis() {
        return consentBasis;
    }

    public String getConsentOverrideReason() {
        return consentOverrideReason;
    }

    public String getSubstituteFirstName() {
        return substituteFirstName;
    }

    public String getSubstituteLastName() {
        return substituteLastName;
    }

    public boolean isConsentOverrideWithdrawn() {
        return consentOverrideWithdrawn;
    }

    @Override
    public String toString() {
        return "OlisHl7QueryRequest{"
                + "profile=" + profile
                + ", consentOverrideActive=" + consentOverrideActive
                + ", hasContinuationPointer=" + (continuationPointer != null)
                + '}';
    }

    private static String normalizeSex(String raw) {
        String upper = normalizeUpper(raw);
        if (upper == null) {
            return null;
        }
        return switch (upper) {
            case "M", "MALE" -> "M";
            case "F", "FEMALE" -> "F";
            case "O", "OTHER", "T", "X", "TRANSGENDER", "NON_BINARY", "NON-BINARY" -> "O";
            case "U", "UNKNOWN", "N", "UNDIFFERENTIATED" -> "U";
            default -> throw new OlisValidationException("Unsupported HL7 patient sex code");
        };
    }

    private static String normalizeUpper(String raw) {
        String trimmed = trimToNull(raw);
        return trimmed == null ? null : trimmed.toUpperCase(Locale.ROOT);
    }

    private static String trimToNull(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /** Fluent builder for {@link OlisHl7QueryRequest}. */
    public static final class Builder {
        private final OlisHl7QueryProfile profile;
        private Integer demographicNo;
        private String patientHin;
        private String patientMrn;
        private String patientMrnAssigningAuthority;
        private LocalDate patientDob;
        private String patientSex;
        private String patientLastName;
        private String patientFirstName;
        private String patientSecondName;
        private String placerGroupNumber;
        private String placerGroupAuthority;
        private String practitionerLicenseNumber;
        private String practitionerLicenseType;
        private String providerNo;
        private String destinationLabLicense;
        private String facilityId;
        private Instant startTimestamp;
        private Instant endTimestamp;
        private List<String> requestCodes = List.of();
        private List<String> resultCodes = List.of();
        private String continuationPointer;
        private int maxQuantity = 100;
        private boolean consentOverrideActive;
        private String overridingPractitionerLicense;
        private String overridingPractitionerLicenseType;
        private String consentBlockIndicator;
        private PcoiConsentCodes.ConsentBasis consentBasis;
        private String consentOverrideReason;
        private String substituteFirstName;
        private String substituteLastName;
        private boolean consentOverrideWithdrawn;

        private Builder(OlisHl7QueryProfile profile) {
            this.profile = Objects.requireNonNull(profile, "profile");
        }

        private Builder(OlisHl7QueryRequest original) {
            this.profile = original.profile;
            this.demographicNo = original.demographicNo;
            this.patientHin = original.patientHin;
            this.patientMrn = original.patientMrn;
            this.patientMrnAssigningAuthority = original.patientMrnAssigningAuthority;
            this.patientDob = original.patientDob;
            this.patientSex = original.patientSex;
            this.patientLastName = original.patientLastName;
            this.patientFirstName = original.patientFirstName;
            this.patientSecondName = original.patientSecondName;
            this.placerGroupNumber = original.placerGroupNumber;
            this.placerGroupAuthority = original.placerGroupAuthority;
            this.practitionerLicenseNumber = original.practitionerLicenseNumber;
            this.practitionerLicenseType = original.practitionerLicenseType;
            this.providerNo = original.providerNo;
            this.destinationLabLicense = original.destinationLabLicense;
            this.facilityId = original.facilityId;
            this.startTimestamp = original.startTimestamp;
            this.endTimestamp = original.endTimestamp;
            this.requestCodes = original.requestCodes;
            this.resultCodes = original.resultCodes;
            this.maxQuantity = original.maxQuantity;
            this.consentOverrideActive = original.consentOverrideActive;
            this.overridingPractitionerLicense = original.overridingPractitionerLicense;
            this.overridingPractitionerLicenseType = original.overridingPractitionerLicenseType;
            this.consentBlockIndicator = original.consentBlockIndicator;
            this.consentBasis = original.consentBasis;
            this.consentOverrideReason = original.consentOverrideReason;
            this.substituteFirstName = original.substituteFirstName;
            this.substituteLastName = original.substituteLastName;
            this.consentOverrideWithdrawn = original.consentOverrideWithdrawn;
        }

        public Builder demographicNo(Integer demographicNo) {
            this.demographicNo = demographicNo;
            return this;
        }

        public Builder patientHin(String patientHin) {
            this.patientHin = patientHin;
            return this;
        }

        public Builder patientMrn(String patientMrn, String assigningAuthority) {
            this.patientMrn = patientMrn;
            this.patientMrnAssigningAuthority = assigningAuthority;
            return this;
        }

        public Builder patientDob(LocalDate patientDob) {
            this.patientDob = patientDob;
            return this;
        }

        public Builder patientSex(String patientSex) {
            this.patientSex = patientSex;
            return this;
        }

        public Builder patientName(String lastName, String firstName) {
            this.patientLastName = lastName;
            this.patientFirstName = firstName;
            return this;
        }

        public Builder patientSecondName(String secondName) {
            this.patientSecondName = secondName;
            return this;
        }

        public Builder placerGroupNumber(String placerGroupNumber) {
            this.placerGroupNumber = placerGroupNumber;
            return this;
        }

        /**
         * Names the organization that gave the placer group number; OLIS needs both to find an order.
         *
         * @param assigningAuthority String identifier in the form {@code OID:instance}
         * @return Builder this builder
         */
        public Builder placerGroupAuthority(String assigningAuthority) {
            this.placerGroupAuthority = assigningAuthority;
            return this;
        }

        public Builder practitioner(String licenseNumber, String licenseType) {
            this.practitionerLicenseNumber = licenseNumber;
            this.practitionerLicenseType = licenseType;
            return this;
        }

        /**
         * Names the CARLOS provider for whom an automatic query asks, so that OLIS gets that person's name.
         *
         * @param providerNo String provider number
         * @return Builder this builder
         */
        public Builder forProvider(String providerNo) {
            this.providerNo = providerNo;
            return this;
        }

        public Builder destinationLabLicense(String destinationLabLicense) {
            this.destinationLabLicense = destinationLabLicense;
            return this;
        }

        public Builder facilityId(String facilityId) {
            this.facilityId = facilityId;
            return this;
        }

        public Builder startTimestamp(Instant startTimestamp) {
            this.startTimestamp = startTimestamp;
            return this;
        }

        public Builder endTimestamp(Instant endTimestamp) {
            this.endTimestamp = endTimestamp;
            return this;
        }

        public Builder requestCodes(List<String> requestCodes) {
            this.requestCodes = requestCodes == null ? List.of() : List.copyOf(requestCodes);
            return this;
        }

        public Builder resultCodes(List<String> resultCodes) {
            this.resultCodes = resultCodes == null ? List.of() : List.copyOf(resultCodes);
            return this;
        }

        public Builder continuationPointer(String continuationPointer) {
            this.continuationPointer = continuationPointer;
            return this;
        }

        public Builder maxQuantity(int maxQuantity) {
            this.maxQuantity = maxQuantity;
            return this;
        }

        /**
         * Enables HL7-native inline consent override on {@code Z01}/{@code Z02} queries.
         *
         * @param practitionerLicense     String overriding practitioner license number
         * @param practitionerLicenseType String license type (e.g. {@code MDL}, {@code NPL})
         * @param blockIndicator          String who is at risk in an emergency: {@code R} the patient, {@code Q}
         *                                another person; the other bases need no indicator
         * @param consentBasis            PcoiConsentCodes.ConsentBasis PHIPA override basis
         * @param reason                  String clinician justification (1..500 chars)
         * @return Builder this builder
         */
        public Builder inlineConsentOverride(
                String practitionerLicense,
                String practitionerLicenseType,
                String blockIndicator,
                PcoiConsentCodes.ConsentBasis consentBasis,
                String reason) {
            this.consentOverrideActive = true;
            this.overridingPractitionerLicense = practitionerLicense;
            this.overridingPractitionerLicenseType = practitionerLicenseType;
            this.consentBlockIndicator = blockIndicator;
            this.consentBasis = consentBasis;
            this.consentOverrideReason = reason;
            return this;
        }

        /**
         * Names the substitute decision maker who gave consent; OLIS records the name with the override.
         *
         * @param firstName String given names
         * @param lastName  String last name
         * @return Builder this builder
         */
        public Builder substituteDecisionMaker(String firstName, String lastName) {
            this.substituteFirstName = firstName;
            this.substituteLastName = lastName;
            return this;
        }

        /**
         * Takes back an override that this practitioner gave for the patient before; OLIS then holds blocked results
         * back again. It goes with a {@code Z01} or {@code Z02} query and not together with a new override.
         *
         * @return Builder this builder
         */
        public Builder withdrawConsentOverride() {
            this.consentOverrideWithdrawn = true;
            return this;
        }

        public OlisHl7QueryRequest build() {
            return new OlisHl7QueryRequest(this);
        }
    }
}
