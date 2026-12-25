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
 * Immutable, fail-closed validated request specification for all 8 OLIS HL7 v2.5.1 ({@code R01.32})
 * query profiles ({@code Z01}, {@code Z02}, {@code Z04}, {@code Z05}, {@code Z06}, {@code Z07},
 * {@code Z08}, {@code Z50}), including HL7-native inline consent override parameters on
 * {@code Z01}/{@code Z02}.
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
    private final String placerGroupNumber;
    private final String practitionerLicenseNumber;
    private final String practitionerLicenseType;
    private final String destinationLabLicense;
    private final String facilityId;
    private final String requestingProviderNo;
    private final String specimenCollectionCenter;
    private final String specialQueryCategory;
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
        this.placerGroupNumber = trimToNull(b.placerGroupNumber);
        this.practitionerLicenseNumber = trimToNull(b.practitionerLicenseNumber);
        this.practitionerLicenseType = normalizeUpper(b.practitionerLicenseType);
        this.destinationLabLicense = trimToNull(b.destinationLabLicense);
        this.facilityId = trimToNull(b.facilityId);
        this.requestingProviderNo = trimToNull(b.requestingProviderNo);
        this.specimenCollectionCenter = trimToNull(b.specimenCollectionCenter);
        this.specialQueryCategory = trimToNull(b.specialQueryCategory);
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

        validateByProfile();
    }

    /**
     * Creates a new builder for a specific OLIS HL7 v2.5.1 query profile.
     *
     * @param profile OlisHl7QueryProfile target query profile
     * @return Builder fluent builder
     */
    public static Builder builder(OlisHl7QueryProfile profile) {
        return new Builder(profile);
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
            if (overridingPractitionerLicense == null) {
                throw new OlisValidationException(
                        "Overriding practitioner license is required when inline consent override is active");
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
                    throw new OlisValidationException("Z06 query requires facility HIC / license identifier");
                }
                break;
            case Z07:
                if (specimenCollectionCenter == null) {
                    throw new OlisValidationException("Z07 query requires specimen/collection center identifier");
                }
                break;
            case Z08:
                if (specialQueryCategory == null) {
                    throw new OlisValidationException("Z08 query requires special/public health query category");
                }
                break;
            case Z50:
                if (patientHin == null && (patientLastName == null || patientDob == null)) {
                    throw new OlisValidationException(
                            "Z50 query requires Ontario HIN or patient surname plus date of birth");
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

    public String getPlacerGroupNumber() {
        return placerGroupNumber;
    }

    public String getPractitionerLicenseNumber() {
        return practitionerLicenseNumber;
    }

    public String getPractitionerLicenseType() {
        return practitionerLicenseType;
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
        if (requestingProviderNo != null) {
            return requestingProviderNo;
        }
        return practitionerLicenseNumber != null
                ? practitionerLicenseType + ":" + practitionerLicenseNumber : facilityId;
    }

    public String getSpecimenCollectionCenter() {
        return specimenCollectionCenter;
    }

    public String getSpecialQueryCategory() {
        return specialQueryCategory;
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
        private String placerGroupNumber;
        private String practitionerLicenseNumber;
        private String practitionerLicenseType;
        private String destinationLabLicense;
        private String facilityId;
        private String requestingProviderNo;
        private String specimenCollectionCenter;
        private String specialQueryCategory;
        private Instant startTimestamp;
        private Instant endTimestamp;
        private List<String> requestCodes = List.of();
        private List<String> resultCodes = List.of();
        private String continuationPointer;
        private int maxQuantity = 100;
        private boolean consentOverrideActive;
        private String overridingPractitionerLicense;
        private String overridingPractitionerLicenseType = "MDL";
        private String consentBlockIndicator = "Z";
        private PcoiConsentCodes.ConsentBasis consentBasis;
        private String consentOverrideReason;

        private Builder(OlisHl7QueryProfile profile) {
            this.profile = Objects.requireNonNull(profile, "profile");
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

        public Builder placerGroupNumber(String placerGroupNumber) {
            this.placerGroupNumber = placerGroupNumber;
            return this;
        }

        public Builder practitioner(String licenseNumber, String licenseType) {
            this.practitionerLicenseNumber = licenseNumber;
            this.practitionerLicenseType = licenseType;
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

        /**
         * Names the practitioner for whom CARLOS asks, for the transaction log.
         *
         * @param requestingProviderNo String provider number (nullable)
         * @return Builder this builder
         */
        public Builder requestingProviderNo(String requestingProviderNo) {
            this.requestingProviderNo = requestingProviderNo;
            return this;
        }

        public Builder specimenCollectionCenter(String specimenCollectionCenter) {
            this.specimenCollectionCenter = specimenCollectionCenter;
            return this;
        }

        public Builder specialQueryCategory(String specialQueryCategory) {
            this.specialQueryCategory = specialQueryCategory;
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
         * @param blockIndicator          String OLIS consent block override indicator (e.g. {@code Z})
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
            this.overridingPractitionerLicenseType = practitionerLicenseType != null ? practitionerLicenseType : "MDL";
            this.consentBlockIndicator = blockIndicator != null ? blockIndicator : "Z";
            this.consentBasis = consentBasis;
            this.consentOverrideReason = reason;
            return this;
        }

        public OlisHl7QueryRequest build() {
            return new OlisHl7QueryRequest(this);
        }
    }
}
