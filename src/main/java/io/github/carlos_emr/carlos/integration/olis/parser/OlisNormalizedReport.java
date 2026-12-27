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
package io.github.carlos_emr.carlos.integration.olis.parser;

import com.fasterxml.jackson.annotation.JsonIgnore;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * Immutable canonical normalized OLIS laboratory report model produced uniformly from either
 * Transport A (Ontario Health OLIS FHIR R4 {@code Bundle}) or Transport B (Ontario Health OLIS
 * HL7 v2.3.1 {@code ERP^Znn}, or the {@code ORU^R01} copy that CARLOS stores).
 *
 * @param placerGroupNumber     String Placer Group Number ({@code ORC-4} / {@code DiagnosticReport.identifier})
 * @param fillerOrderNumber     String Filler Order Number ({@code OBR-3})
 * @param accessionNumber       String report accession / order grouping key
 * @param reportStatus          ReportStatus canonical report lifecycle status
 * @param issuedTimestamp       String report issued timestamp (normalized string, nullable)
 * @param lastUpdatedTimestamp  String last-updated timestamp (normalized string, nullable)
 * @param sourceTransport       SourceTransport originating transport ({@code FHIR_R4} or {@code HL7_SOAP})
 * @param discipline            String laboratory discipline / category
 * @param patient               PatientSnapshot normalized patient snapshot
 * @param orderingProvider      PractitionerInfo ordering practitioner (nullable)
 * @param attendingProvider     PractitionerInfo attending practitioner (nullable)
 * @param admittingProvider     PractitionerInfo admitting practitioner (nullable)
 * @param copiedToProviders     List&lt;PractitionerInfo&gt; copied-to practitioners
 * @param reportingLab          OrganizationInfo reporting laboratory organization (nullable)
 * @param performingLab         OrganizationInfo performing laboratory organization (nullable)
 * @param collectingLab         OrganizationInfo specimen collecting laboratory organization (nullable)
 * @param destinationLab        OrganizationInfo destination laboratory organization (nullable)
 * @param orderingFacility      OrganizationInfo ordering facility organization (nullable)
 * @param testRequests          List&lt;TestRequestRecord&gt; ordered test requests ({@code OBR}/{@code ServiceRequest})
 * @param consentWarnings       List&lt;ConsentWarning&gt; OLIS consent / diagnostic warnings ({@code 320}/{@code 920})
 * @param containsBlockedData   boolean {@code true} if patient, test-request, or observation data is blocked
 * @param overrideApplied       boolean {@code true} if an audited consent override authorized access
 * @param rawHl7Message         String optional canonical HL7 v2.5.1 ER7 message text (nullable, never JSON-serialized)
 * @param placerGroupAssigner   String organization that assigned the placer group number, which is unique only there:
 *                              its universal ID as in {@code ORC-4.3}, empty when the source does not say (nullable)
 * @since 2026-12-20
 */
public record OlisNormalizedReport(
        String placerGroupNumber,
        String fillerOrderNumber,
        String accessionNumber,
        ReportStatus reportStatus,
        String issuedTimestamp,
        String lastUpdatedTimestamp,
        SourceTransport sourceTransport,
        String discipline,
        PatientSnapshot patient,
        PractitionerInfo orderingProvider,
        PractitionerInfo attendingProvider,
        PractitionerInfo admittingProvider,
        List<PractitionerInfo> copiedToProviders,
        OrganizationInfo reportingLab,
        OrganizationInfo performingLab,
        OrganizationInfo collectingLab,
        OrganizationInfo destinationLab,
        OrganizationInfo orderingFacility,
        List<TestRequestRecord> testRequests,
        List<ConsentWarning> consentWarnings,
        boolean containsBlockedData,
        boolean overrideApplied,
        @JsonIgnore String rawHl7Message,
        String placerGroupAssigner) {

    /** Standard placeholder displayed for observations blocked by patient consent without override. */
    public static final String BLOCKED_RESULT_PLACEHOLDER = "[BLOCKED - Patient Consent Required]";

    /**
     * Note shown with a readable result that the patient has blocked in OLIS. OLIS releases such a
     * result to the practitioners named on the order, so it is marked and not withheld.
     */
    public static final String CONSENT_BLOCK_MARK =
            "SENSITIVE: the patient has blocked access to this information in OLIS. "
                    + "Do not disclose it without the patient's explicit consent.";

    /** Originating OLIS transport channel. */
    public enum SourceTransport {
        /** Transport A: Ontario Health OLIS FHIR R4 Provider Query. */
        FHIR_R4,
        /** Transport B: Ontario Health OLIS HL7 v2.3.1 over SOAP, signed with PKCS#7. */
        HL7_SOAP
    }

    /** Canonical laboratory report lifecycle status across FHIR R4 and HL7 v2. */
    public enum ReportStatus {
        /** Registered / order received without results. */
        REGISTERED("I", false, false),
        /** Preliminary results available. */
        PRELIMINARY("P", false, false),
        /** Partial results available. */
        PARTIAL("P", false, false),
        /** Final report. */
        FINAL("F", true, false),
        /** Amended report superseding an earlier version. */
        AMENDED("C", true, true),
        /** Corrected report superseding an earlier version. */
        CORRECTED("C", true, true),
        /** Cancelled / entered-in-error report. */
        CANCELLED("X", false, true);

        private final String hl7Code;
        private final boolean finalOrCorrected;
        private final boolean amendmentOrCancellation;

        ReportStatus(String hl7Code, boolean finalOrCorrected, boolean amendmentOrCancellation) {
            this.hl7Code = hl7Code;
            this.finalOrCorrected = finalOrCorrected;
            this.amendmentOrCancellation = amendmentOrCancellation;
        }

        /**
         * Returns the HL7 v2 single-letter status code ({@code F}, {@code P}, {@code C}, {@code X}, {@code I}).
         *
         * @return String HL7 status code
         */
        public String toHl7Code() {
            return hl7Code;
        }

        /**
         * Returns {@code true} only for final, amended, or corrected statuses (never preliminary or cancelled).
         *
         * @return boolean {@code true} if final/amended/corrected
         */
        public boolean isFinal() {
            return finalOrCorrected;
        }

        /**
         * Returns {@code true} if this status represents an amendment, correction, or cancellation
         * that must resurface in clinician inboxes.
         *
         * @return boolean {@code true} for amended, corrected, or cancelled
         */
        public boolean isAmendmentOrCancellation() {
            return amendmentOrCancellation;
        }

        /**
         * Maps a FHIR R4 {@code DiagnosticReport.status} code to {@link ReportStatus}.
         *
         * @param code String FHIR status code (nullable)
         * @return ReportStatus canonical status
         */
        public static ReportStatus fromFhirStatus(String code) {
            if (code == null || code.isBlank()) {
                return PARTIAL;
            }
            return switch (code.trim().toLowerCase(Locale.ROOT)) {
                case "registered" -> REGISTERED;
                case "preliminary" -> PRELIMINARY;
                case "partial" -> PARTIAL;
                case "final" -> FINAL;
                case "amended", "appended" -> AMENDED;
                case "corrected" -> CORRECTED;
                case "cancelled", "entered-in-error" -> CANCELLED;
                default -> PARTIAL;
            };
        }

        /**
         * Maps an HL7 v2 {@code OBR-25} or {@code OBX-11} status code to {@link ReportStatus}.
         *
         * @param code String HL7 status code (nullable)
         * @return ReportStatus canonical status
         */
        public static ReportStatus fromHl7Status(String code) {
            if (code == null || code.isBlank()) {
                return PARTIAL;
            }
            return switch (code.trim().toUpperCase(Locale.ROOT)) {
                case "F" -> FINAL;
                case "C" -> CORRECTED;
                // Some, but not all, results available
                case "A" -> PARTIAL;
                case "X", "D", "W" -> CANCELLED;
                case "P", "S", "R" -> PRELIMINARY;
                case "I", "O" -> REGISTERED;
                default -> PARTIAL;
            };
        }
    }

    /**
     * Normalized patient demographic snapshot carried on an OLIS report.
     *
     * @param hin                   String 10-digit health card number (nullable)
     * @param hinVersion            String 2-letter Ontario health card version code (nullable)
     * @param mrn                   String facility medical record number (nullable)
     * @param mrnAssigningAuthority String assigning authority for MRN (nullable)
     * @param lastName              String family name (nullable)
     * @param firstName             String given name (nullable)
     * @param middleName            String middle name or initial (nullable)
     * @param dob                   String date of birth normalized as {@code YYYY-MM-DD} or partial date (nullable)
     * @param sex                   String sex code ({@code M}, {@code F}, {@code O}, {@code U})
     * @param patientLevelBlocked   boolean {@code true} if patient-level OLIS consent block ({@code 920}/{@code ZPD}) applies
     * @param patientNotes          List&lt;String&gt; patient-level {@code NTE} comments
     * @param hinProvince           String two-letter code of the province that issued the health number, empty when
     *                              the source does not say (nullable)
     */
    public record PatientSnapshot(
            String hin,
            String hinVersion,
            String mrn,
            String mrnAssigningAuthority,
            String lastName,
            String firstName,
            String middleName,
            String dob,
            String sex,
            boolean patientLevelBlocked,
            List<String> patientNotes,
            String hinProvince) {

        /** Empty fallback patient snapshot. */
        public static final PatientSnapshot EMPTY =
                new PatientSnapshot("", "", "", "", "", "", "", "", "", false, List.of());

        /** Use one spelling when combining repeated identifiers and comparing them with a chart. */
        @SuppressFBWarnings(value = "IMPROPER_UNICODE",
                justification = "Locale.ROOT folding of the ASCII letters some provinces use in a health number")
        public static String canonicalHin(String raw) {
            return nonNull(raw).replaceAll("[\\s-]+", "").toUpperCase(Locale.ROOT);
        }

        /** Compact constructor enforcing non-null strings and immutable note list. */
        public PatientSnapshot {
            hin = nonNull(hin);
            hinVersion = nonNull(hinVersion);
            mrn = nonNull(mrn);
            mrnAssigningAuthority = nonNull(mrnAssigningAuthority);
            lastName = nonNull(lastName);
            firstName = nonNull(firstName);
            middleName = nonNull(middleName);
            dob = nonNull(dob);
            sex = nonNull(sex);
            patientNotes = patientNotes == null ? List.of() : List.copyOf(patientNotes);
            hinProvince = nonNull(hinProvince);
        }

        /** A patient whose health number came without the province that issued it. */
        public PatientSnapshot(
                String hin,
                String hinVersion,
                String mrn,
                String mrnAssigningAuthority,
                String lastName,
                String firstName,
                String middleName,
                String dob,
                String sex,
                boolean patientLevelBlocked,
                List<String> patientNotes) {
            this(hin, hinVersion, mrn, mrnAssigningAuthority, lastName, firstName, middleName, dob, sex,
                    patientLevelBlocked, patientNotes, "");
        }

        /**
         * Returns the formatted patient full name ({@code "First Last"}) never returning {@code null}.
         *
         * @return String patient display name
         */
        public String formattedFullName() {
            StringBuilder sb = new StringBuilder();
            if (!firstName.isEmpty()) {
                sb.append(firstName);
            }
            if (!lastName.isEmpty()) {
                if (!sb.isEmpty()) {
                    sb.append(' ');
                }
                sb.append(lastName);
            }
            return sb.toString();
        }

        /**
         * Returns a PHI-redacted summary safe for accidental logging or debugging.
         *
         * @return String non-PHI diagnostic representation
         */
        @Override
        public String toString() {
            return "PatientSnapshot[hin=REDACTED, name=REDACTED, dob=REDACTED, patientLevelBlocked="
                    + patientLevelBlocked + "]";
        }
    }

    /**
     * Normalized practitioner metadata (ordering, attending, admitting, or copied-to provider).
     *
     * @param identifier     String licence / CPSO / billing / practitioner identifier
     * @param identifierType String licence type as OLIS names it (e.g. {@code MDL} for a physician, {@code NPL} for
     *                       a nurse practitioner), or what the source says instead; empty when it says nothing
     * @param lastName       String family name
     * @param firstName      String given name
     * @param middleName     String middle name or initial
     * @param prefix         String name prefix (e.g. {@code Dr.})
     * @param suffix         String name suffix
     * @param degree         String academic/professional degree
     * @param displayName    String optional pre-formatted display name
     * @param jurisdiction   String province or state of the licence, for example {@code ON}; empty when not stated
     */
    public record PractitionerInfo(
            String identifier,
            String identifierType,
            String lastName,
            String firstName,
            String middleName,
            String prefix,
            String suffix,
            String degree,
            String displayName,
            String jurisdiction) {

        /** Compact constructor enforcing non-null fields. */
        public PractitionerInfo {
            identifier = nonNull(identifier);
            identifierType = nonNull(identifierType);
            lastName = nonNull(lastName);
            firstName = nonNull(firstName);
            middleName = nonNull(middleName);
            prefix = nonNull(prefix);
            suffix = nonNull(suffix);
            degree = nonNull(degree);
            displayName = nonNull(displayName);
            jurisdiction = nonNull(jurisdiction);
        }

        /**
         * Formats the practitioner name per {@link MessageHandler#getDocName()} contract:
         * {@code PREFIX GIVEN MIDDLE FAMILY SUFFIX DEGREE}.
         *
         * @return String formatted practitioner display name, never {@code null}
         */
        public String formattedName() {
            List<String> parts = new ArrayList<>();
            addIfNotEmpty(parts, prefix);
            addIfNotEmpty(parts, firstName);
            addIfNotEmpty(parts, middleName);
            addIfNotEmpty(parts, lastName);
            addIfNotEmpty(parts, suffix);
            addIfNotEmpty(parts, degree);
            if (!parts.isEmpty()) {
                return String.join(" ", parts);
            }
            return displayName;
        }
    }

    /**
     * Normalized laboratory or healthcare organization metadata.
     *
     * @param identifier String Ontario Health lab/facility identifier or OID
     * @param name       String human-readable laboratory or facility name
     * @param role       String role tag ({@code REPORTING}, {@code PERFORMING}, {@code COLLECTING},
     *                   {@code DESTINATION}, {@code ORDERING_FACILITY})
     */
    public record OrganizationInfo(String identifier, String name, String role) {

        /** Compact constructor enforcing non-null fields. */
        public OrganizationInfo {
            identifier = nonNull(identifier);
            name = nonNull(name);
            role = nonNull(role);
        }

        /**
         * Returns the preferred display label (name if present, otherwise identifier).
         *
         * @return String display label, never {@code null}
         */
        public String displayLabel() {
            return !name.isEmpty() ? name : identifier;
        }
    }

    /**
     * Normalized OLIS consent or diagnostic warning (e.g. {@code 320}, {@code 920}).
     *
     * @param code            String non-PHI warning code
     * @param canonicalNotice String canonical Ontario Health clinician notice text
     */
    public record ConsentWarning(String code, String canonicalNotice) {

        /** Compact constructor enforcing non-null fields. */
        public ConsentWarning {
            code = nonNull(code);
            canonicalNotice = nonNull(canonicalNotice);
        }
    }

    /**
     * Normalized laboratory observation ({@code OBX} / FHIR {@code Observation}), supporting
     * nested microbiology organism &rarr; antimicrobial susceptibility child observations.
     *
     * @param observationCode      String LOINC or local observation code
     * @param observationName      String observation display name (nomenclature-enriched when available)
     * @param codingSystem         String coding system identifier (e.g. {@code LN}, {@code LOINC})
     * @param subId                String HL7 {@code OBX-4} sub-identifier for grouping hierarchies
     * @param valueType            String HL7 value type ({@code NM}, {@code ST}, {@code TX}, {@code FT},
     *                             {@code CE}, {@code CWE}, {@code SN}, {@code ED})
     * @param value                String observation result value
     * @param units                String unit of measure
     * @param referenceRange       String reference range text
     * @param abnormalFlag         String abnormal/critical flag ({@code N}, {@code A}, {@code AA},
     *                             {@code H}, {@code HH}, {@code L}, {@code LL}, {@code AB}, {@code CR}, {@code *})
     * @param resultStatus         String HL7 result status ({@code P}, {@code F}, {@code C}, {@code X},
     *                             {@code I}, {@code R}, {@code W})
     * @param observationTimestamp String observation date/time string
     * @param performingLabName    String performing laboratory name
     * @param blocked              boolean {@code true} if blocked by patient consent directive
     * @param sensitiveOverride    boolean {@code true} if released via audited consent override
     * @param childObservations    List&lt;ObservationRecord&gt; microbiology child observations
     * @param observationNotes     List&lt;String&gt; observation-level {@code NTE} comments
     */
    public record ObservationRecord(
            String observationCode,
            String observationName,
            String codingSystem,
            String subId,
            String valueType,
            String value,
            String units,
            String referenceRange,
            String abnormalFlag,
            String resultStatus,
            String observationTimestamp,
            String performingLabName,
            boolean blocked,
            boolean sensitiveOverride,
            List<ObservationRecord> childObservations,
            List<String> observationNotes) {

        /** Compact constructor enforcing non-null fields and immutable collections. */
        public ObservationRecord {
            observationCode = nonNull(observationCode);
            observationName = nonNull(observationName);
            codingSystem = nonNull(codingSystem);
            subId = nonNull(subId);
            valueType = nonNull(valueType).isEmpty() ? "ST" : valueType.trim().toUpperCase(Locale.ROOT);
            value = nonNull(value);
            units = nonNull(units);
            referenceRange = nonNull(referenceRange);
            abnormalFlag = nonNull(abnormalFlag);
            resultStatus = nonNull(resultStatus);
            observationTimestamp = nonNull(observationTimestamp);
            performingLabName = nonNull(performingLabName);
            childObservations = childObservations == null ? List.of() : List.copyOf(childObservations);
            observationNotes = observationNotes == null ? List.of() : List.copyOf(observationNotes);
        }

        /**
         * Returns {@code true} if this observation carries an abnormal or critical flag.
         *
         * @return boolean {@code true} if abnormal or critical
         */
        public boolean isAbnormal() {
            return isAbnormalCode(abnormalFlag);
        }

        /**
         * Returns {@code true} if this observation carries a critical flag ({@code CR}, {@code AA},
         * {@code HH}, {@code LL}).
         *
         * @return boolean {@code true} if critical
         */
        public boolean isCritical() {
            return isCriticalCode(abnormalFlag);
        }

        /**
         * Returns {@code true} if this observation is final or amended/corrected ({@code F} or {@code C}).
         *
         * @return boolean {@code true} if final or corrected
         */
        public boolean isFinalOrCorrected() {
            String status = resultStatus.trim().toUpperCase(Locale.ROOT);
            return "F".equals(status) || "C".equals(status);
        }

        /**
         * Returns {@code true} if this observation was cancelled or entered in error ({@code X} or {@code W}).
         *
         * @return boolean {@code true} if cancelled
         */
        public boolean isCancelled() {
            String status = resultStatus.trim().toUpperCase(Locale.ROOT);
            return "X".equals(status) || "W".equals(status) || "D".equals(status);
        }

        /**
         * Tells whether the value is a coded term. OLIS wants every microorganism as one, so a result in
         * plain text, for example a colony count, does not name the organism of a sensitivity panel.
         *
         * @return boolean {@code true} for a coded term
         */
        boolean hasCodedValue() {
            return "CE".equals(valueType) || "CWE".equals(valueType);
        }

        /**
         * Returns the display-safe result text, redacting raw values when blocked without override.
         *
         * @return String visible result text
         */
        public String displayValue() {
            if (blocked && !sensitiveOverride) {
                return BLOCKED_RESULT_PLACEHOLDER;
            }
            return value;
        }

        /**
         * Returns a PHI-redacted summary safe for accidental logging or debugging.
         *
         * @return String non-PHI diagnostic representation
         */
        @Override
        public String toString() {
            return "ObservationRecord[code=" + observationCode
                    + ", subId=" + subId
                    + ", status=" + resultStatus
                    + ", blocked=" + blocked
                    + ", sensitiveOverride=" + sensitiveOverride
                    + ", value=REDACTED, children=" + childObservations.size() + "]";
        }
    }

    /**
     * Labels the collector's comment ({@code OBR-39}, FHIR {@code Specimen.note}) for the request comments.
     *
     * @param comment String comment text (nullable)
     * @return List the labelled comment, empty when there is none
     */
    static List<String> collectorComment(String comment) {
        return labelled("Collector's comment: ", comment);
    }

    /**
     * Labels the observation method ({@code OBX-17}, FHIR {@code Observation.method}) for the result comments.
     *
     * @param method String method text (nullable)
     * @return List the labelled method, empty when there is none
     */
    static List<String> observationMethod(String method) {
        return labelled("Method: ", method);
    }

    /**
     * Labels the conclusion of a whole report (FHIR {@code DiagnosticReport.conclusion}) for the comments of a
     * test request. OLIS uses it to say whether a COVID-19 result is positive or negative.
     *
     * @param text String conclusion text (nullable)
     * @return List the labelled conclusion, empty when there is none
     */
    static List<String> conclusion(String text) {
        return labelled("Conclusion of the report: ", text);
    }

    private static List<String> labelled(String label, String text) {
        return text == null || text.isBlank() ? List.of() : List.of(label + text.trim());
    }

    /**
     * The result of another request that a test request was ordered on ({@code OBR-26} and
     * {@code OBR-29}, FHIR {@code ServiceRequest.reasonReference}): for a sensitivity panel, the
     * organism its culture found.
     *
     * @param placerOrderNumber String placer order number of the request the result belongs to
     * @param fillerOrderNumber String filler order number of the request the result belongs to
     * @param resultCode        String observation code of the result
     * @param resultCodeName    String name of that code
     * @param resultCodeSystem  String coding system of that code
     * @param resultSubId       String sub-identifier of the result; several results can share a code
     * @param value             String the organism, blank when the link does not lead to one; only the
     *                          placeholder is kept when it is blocked without override
     * @param blocked           boolean {@code true} if the result is blocked by patient consent directive
     * @param sensitiveOverride boolean {@code true} if released via audited consent override
     */
    public record ParentResult(
            String placerOrderNumber,
            String fillerOrderNumber,
            String resultCode,
            String resultCodeName,
            String resultCodeSystem,
            String resultSubId,
            String value,
            boolean blocked,
            boolean sensitiveOverride) {

        /** Compact constructor enforcing consent, non-null fields and a value that fits on one heading line. */
        public ParentResult {
            placerOrderNumber = nonNull(placerOrderNumber);
            fillerOrderNumber = nonNull(fillerOrderNumber);
            resultCode = nonNull(resultCode);
            resultCodeName = nonNull(resultCodeName);
            resultCodeSystem = nonNull(resultCodeSystem);
            resultSubId = nonNull(resultSubId);
            value = blocked && !sensitiveOverride ? BLOCKED_RESULT_PLACEHOLDER
                    : nonNull(value).replaceAll("(?i)<br\\s*/?>|\\s+", " ").trim();
        }

        private ParentResult withOverride(boolean applied) {
            return new ParentResult(placerOrderNumber, fillerOrderNumber, resultCode, resultCodeName,
                    resultCodeSystem, resultSubId, value, blocked, blocked && applied);
        }

        /**
         * Returns a PHI-redacted summary safe for accidental logging or debugging.
         *
         * @return String non-PHI diagnostic representation
         */
        @Override
        public String toString() {
            return "ParentResult[code=" + resultCode + ", subId=" + resultSubId
                    + ", blocked=" + blocked + ", value=REDACTED]";
        }
    }

    /**
     * Normalized ordered test request ({@code OBR} / FHIR {@code ServiceRequest}) and specimen metadata.
     *
     * @param requestCode        String OLIS {@code TR*} or LOINC test request code
     * @param requestName        String test request display name (nomenclature-enriched when available)
     * @param codingSystem       String coding system identifier
     * @param fillerOrderNumber  String order-specific Filler Order Number ({@code OBR-3})
     * @param placerOrderNumber  String order-specific Placer Order Number ({@code OBR-2})
     * @param specimenCollectedAt String specimen collection timestamp ({@code OBR-7})
     * @param specimenReceivedAt  String specimen received timestamp ({@code OBR-14})
     * @param specimenType       String specimen type description
     * @param specimenSourceSite String anatomical collection site
     * @param resultStatus       String HL7 {@code OBR-25} status code ({@code A} = some results, more expected)
     * @param priority           String HL7 priority code
     * @param testRequestBlocked boolean {@code true} if test-request-level block ({@code 320}) applies
     * @param performingLabName  String performing laboratory name for this request
     * @param collectingLabName  String collecting laboratory name for this request
     * @param observations       List&lt;ObservationRecord&gt; top-level observations under this request
     * @param requestNotes       List&lt;String&gt; request-level {@code NTE} comments
     * @param sensitivityMarked  boolean {@code true} if the patient blocked this request in OLIS and
     *                           OLIS released it all the same: readable, but to be shown as blocked
     * @param parentResult       ParentResult the result this request was ordered on, {@code null} if none
     */
    public record TestRequestRecord(
            String requestCode,
            String requestName,
            String codingSystem,
            String fillerOrderNumber,
            String placerOrderNumber,
            String specimenCollectedAt,
            String specimenReceivedAt,
            String specimenType,
            String specimenSourceSite,
            String resultStatus,
            String priority,
            boolean testRequestBlocked,
            String performingLabName,
            String collectingLabName,
            List<ObservationRecord> observations,
            List<String> requestNotes,
            boolean sensitivityMarked,
            ParentResult parentResult) {

        private static final String UNKNOWN_ORGANISM =
                " (organism unknown: the report does not link this test to a named organism)";

        /** Compact constructor enforcing non-null fields and immutable lists. */
        public TestRequestRecord {
            requestCode = nonNull(requestCode);
            requestName = nonNull(requestName);
            codingSystem = nonNull(codingSystem);
            fillerOrderNumber = nonNull(fillerOrderNumber);
            placerOrderNumber = nonNull(placerOrderNumber);
            specimenCollectedAt = nonNull(specimenCollectedAt);
            specimenReceivedAt = nonNull(specimenReceivedAt);
            specimenType = nonNull(specimenType);
            specimenSourceSite = nonNull(specimenSourceSite);
            resultStatus = nonNull(resultStatus);
            priority = nonNull(priority);
            performingLabName = nonNull(performingLabName);
            collectingLabName = nonNull(collectingLabName);
            observations = observations == null ? List.of() : List.copyOf(observations);
            requestNotes = requestNotes == null ? List.of() : List.copyOf(requestNotes);
        }

        /** Creates a request that carries no consent mark and no link to another result. */
        public TestRequestRecord(
                String requestCode, String requestName, String codingSystem,
                String fillerOrderNumber, String placerOrderNumber,
                String specimenCollectedAt, String specimenReceivedAt,
                String specimenType, String specimenSourceSite,
                String resultStatus, String priority, boolean testRequestBlocked,
                String performingLabName, String collectingLabName,
                List<ObservationRecord> observations, List<String> requestNotes) {
            this(requestCode, requestName, codingSystem, fillerOrderNumber, placerOrderNumber,
                    specimenCollectedAt, specimenReceivedAt, specimenType, specimenSourceSite,
                    resultStatus, priority, testRequestBlocked, performingLabName, collectingLabName,
                    observations, requestNotes, false, null);
        }

        /**
         * Returns this request linked to the result it was ordered on.
         *
         * @param parent ParentResult the linked result
         * @return TestRequestRecord updated request copy
         */
        public TestRequestRecord withParentResult(ParentResult parent) {
            return new TestRequestRecord(requestCode, requestName, codingSystem, fillerOrderNumber,
                    placerOrderNumber, specimenCollectedAt, specimenReceivedAt, specimenType,
                    specimenSourceSite, resultStatus, priority, testRequestBlocked, performingLabName,
                    collectingLabName, observations, requestNotes, sensitivityMarked, parent);
        }

        /**
         * Returns this request with notes about the whole report before its own.
         *
         * @param reportNotes List&lt;String&gt; the notes to put first
         * @return TestRequestRecord a copy of this request
         */
        TestRequestRecord withReportNotes(List<String> reportNotes) {
            List<String> notes = new ArrayList<>(reportNotes);
            notes.addAll(requestNotes);
            return new TestRequestRecord(requestCode, requestName, codingSystem, fillerOrderNumber,
                    placerOrderNumber, specimenCollectedAt, specimenReceivedAt, specimenType,
                    specimenSourceSite, resultStatus, priority, testRequestBlocked, performingLabName,
                    collectingLabName, observations, notes, sensitivityMarked, parentResult);
        }

        /**
         * Returns this request as a stored copy gives it. Every copy has {@code P} for a request with only some
         * of its results, so {@code A} is stored and compared as {@code P}: a report is found again whichever
         * build stored it.
         *
         * @return TestRequestRecord this request, or a copy of it with the stored status
         */
        TestRequestRecord asStored() {
            if (!"A".equals(resultStatus)) {
                return this;
            }
            return new TestRequestRecord(requestCode, requestName, codingSystem, fillerOrderNumber,
                    placerOrderNumber, specimenCollectedAt, specimenReceivedAt, specimenType,
                    specimenSourceSite, ReportStatus.PARTIAL.toHl7Code(), priority, testRequestBlocked,
                    performingLabName, collectingLabName, observations, requestNotes, sensitivityMarked, parentResult);
        }

        /**
         * Returns the heading of this request: its name or else its code, and for a sensitivity panel
         * the organism it was done on. A link that leads nowhere is said to, because two panels with
         * the same name would otherwise look alike.
         *
         * @return String heading, never {@code null}
         */
        public String heading() {
            String name = requestName.isEmpty() ? requestCode : requestName;
            if (parentResult == null) {
                return name;
            }
            String organism = parentResult.value();
            return organism.isEmpty() ? name + UNKNOWN_ORGANISM : name + " - " + organism;
        }

        /**
         * Returns the comments to show with this request, headed by {@link #CONSENT_BLOCK_MARK} when
         * the patient has blocked it in OLIS.
         *
         * @return List&lt;String&gt; comments in display order
         */
        public List<String> displayNotes() {
            if (!sensitivityMarked) {
                return requestNotes;
            }
            List<String> notes = new ArrayList<>(requestNotes.size() + 1);
            notes.add(CONSENT_BLOCK_MARK);
            notes.addAll(requestNotes);
            return List.copyOf(notes);
        }
    }

    /** Compact constructor enforcing defensive copies and non-null defaults. */
    public OlisNormalizedReport {
        placerGroupNumber = nonNull(placerGroupNumber);
        fillerOrderNumber = nonNull(fillerOrderNumber);
        accessionNumber = nonNull(accessionNumber);
        reportStatus = reportStatus == null ? ReportStatus.PARTIAL : reportStatus;
        issuedTimestamp = nonNull(issuedTimestamp);
        lastUpdatedTimestamp = nonNull(lastUpdatedTimestamp);
        sourceTransport = Objects.requireNonNull(sourceTransport, "sourceTransport");
        discipline = nonNull(discipline);
        patient = patient == null ? PatientSnapshot.EMPTY : patient;
        copiedToProviders = copiedToProviders == null ? List.of() : List.copyOf(copiedToProviders);
        testRequests = testRequests == null ? List.of() : List.copyOf(testRequests);
        consentWarnings = consentWarnings == null ? List.of() : List.copyOf(consentWarnings);
        rawHl7Message = rawHl7Message == null ? "" : rawHl7Message;
        placerGroupAssigner = nonNull(placerGroupAssigner);
    }

    /** A report whose placer group number came without the organization that assigned it. */
    public OlisNormalizedReport(
            String placerGroupNumber,
            String fillerOrderNumber,
            String accessionNumber,
            ReportStatus reportStatus,
            String issuedTimestamp,
            String lastUpdatedTimestamp,
            SourceTransport sourceTransport,
            String discipline,
            PatientSnapshot patient,
            PractitionerInfo orderingProvider,
            PractitionerInfo attendingProvider,
            PractitionerInfo admittingProvider,
            List<PractitionerInfo> copiedToProviders,
            OrganizationInfo reportingLab,
            OrganizationInfo performingLab,
            OrganizationInfo collectingLab,
            OrganizationInfo destinationLab,
            OrganizationInfo orderingFacility,
            List<TestRequestRecord> testRequests,
            List<ConsentWarning> consentWarnings,
            boolean containsBlockedData,
            boolean overrideApplied,
            String rawHl7Message) {
        this(placerGroupNumber, fillerOrderNumber, accessionNumber, reportStatus, issuedTimestamp,
                lastUpdatedTimestamp, sourceTransport, discipline, patient, orderingProvider, attendingProvider,
                admittingProvider, copiedToProviders, reportingLab, performingLab, collectingLab, destinationLab,
                orderingFacility, testRequests, consentWarnings, containsBlockedData, overrideApplied, rawHl7Message,
                "");
    }

    /**
     * Returns a copy of this report tagged with updated {@code overrideApplied} metadata.
     *
     * @param applied boolean whether an audited clinician consent override authorized release
     * @return OlisNormalizedReport updated report copy
     */
    public OlisNormalizedReport withOverrideApplied(boolean applied) {
        if (this.overrideApplied == applied && (applied || !containsBlockedData)) {
            return this;
        }
        List<TestRequestRecord> updatedRequests = new ArrayList<>(testRequests.size());
        for (TestRequestRecord req : testRequests) {
            boolean reqOrPatientBlocked = req.testRequestBlocked() || patient.patientLevelBlocked();
            updatedRequests.add(new TestRequestRecord(
                    req.requestCode(), req.requestName(), req.codingSystem(),
                    req.fillerOrderNumber(), req.placerOrderNumber(),
                    req.specimenCollectedAt(), req.specimenReceivedAt(),
                    req.specimenType(), req.specimenSourceSite(),
                    req.resultStatus(), req.priority(), req.testRequestBlocked(),
                    req.performingLabName(), req.collectingLabName(),
                    markObservationsOverride(req.observations(), reqOrPatientBlocked, applied),
                    req.requestNotes(), req.sensitivityMarked(),
                    req.parentResult() == null ? null : req.parentResult().withOverride(applied)));
        }
        String safeRawHl7 = (!applied && containsBlockedData) ? "" : rawHl7Message;
        return new OlisNormalizedReport(
                placerGroupNumber, fillerOrderNumber, accessionNumber, reportStatus,
                issuedTimestamp, lastUpdatedTimestamp, sourceTransport, discipline,
                patient, orderingProvider, attendingProvider, admittingProvider,
                copiedToProviders, reportingLab, performingLab, collectingLab,
                destinationLab, orderingFacility, updatedRequests, consentWarnings,
                containsBlockedData, applied, safeRawHl7, placerGroupAssigner);
    }

    /**
     * Returns a copy of this report with the canonical HL7 v2.5.1 ER7 message attached.
     *
     * @param er7 String HL7 v2.5.1 ER7 message
     * @return OlisNormalizedReport updated report copy
     */
    public OlisNormalizedReport withRawHl7Message(String er7) {
        return new OlisNormalizedReport(
                placerGroupNumber, fillerOrderNumber, accessionNumber, reportStatus,
                issuedTimestamp, lastUpdatedTimestamp, sourceTransport, discipline,
                patient, orderingProvider, attendingProvider, admittingProvider,
                copiedToProviders, reportingLab, performingLab, collectingLab,
                destinationLab, orderingFacility, testRequests, consentWarnings,
                containsBlockedData, overrideApplied, er7 == null ? "" : er7, placerGroupAssigner);
    }

    /**
     * Returns {@code true} if any active (non-cancelled) observation or nested child observation
     * carries an abnormal or critical flag.
     *
     * @return boolean {@code true} when at least one abnormal observation exists
     */
    public boolean hasAbnormalObservation() {
        for (TestRequestRecord request : testRequests) {
            if (hasAbnormalInList(request.observations())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns {@code true} if any active (non-cancelled) observation or nested child observation
     * carries a critical flag ({@code CR}, {@code AA}, {@code HH}, {@code LL}).
     *
     * @return boolean {@code true} when at least one critical observation exists
     */
    public boolean hasCriticalObservation() {
        for (TestRequestRecord request : testRequests) {
            if (hasCriticalInList(request.observations())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Whether this report has results and every one of them, nested ones included, was cancelled or
     * entered in error. A report can say so and still be partial, while other requests wait.
     *
     * @return boolean {@code true} when no result of this report stands
     */
    public boolean hasOnlyCancelledResults() {
        boolean anyResult = false;
        for (TestRequestRecord request : testRequests) {
            anyResult = anyResult || !request.observations().isEmpty();
            if (hasStandingResult(request.observations())) {
                return false;
            }
        }
        return anyResult;
    }

    /**
     * Counts all final or amended/corrected observations (including nested microbiology children),
     * excluding preliminary ({@code P}), pending ({@code I}), and cancelled ({@code X}) results.
     *
     * @return int count of final/corrected observations
     */
    public int finalObservationCount() {
        int count = 0;
        for (TestRequestRecord request : testRequests) {
            count += countFinalInList(request.observations());
        }
        return count;
    }

    /**
     * Order copies consistently for display, filing and delivery to a provider.
     *
     * @param versions lab numbers of the OLIS copies
     * @param releaseDate release time of a copy, or null when unavailable
     * @return oldest release first, using lab number to break ties. If any release time
     *         is unavailable, use delivery order for the entire history.
     */
    public static List<Integer> orderedOlisVersions(List<Integer> versions, Function<Integer, Date> releaseDate) {
        if (versions.size() < 2) return versions;
        List<Integer> deliveries = versions.stream().sorted().toList();
        var releases = new HashMap<Integer, Date>();
        for (int id : deliveries) {
            Date released = releaseDate.apply(id);
            if (released == null) return deliveries;
            releases.put(id, released);
        }
        // The stable sort keeps the delivery order for equal release times.
        return deliveries.stream().sorted(Comparator.comparing(releases::get)).toList();
    }

    /**
     * Resolves the order across reports routed to one patient. A shared chart can omit
     * the card issuer. When different provinces issued the cards, an unidentified copy
     * cannot establish a link between them. Apply the same rule to the assigning laboratory
     * within the remaining reports.
     *
     * @param candidates stored reports of the same patient, keyed by lab number
     * @return the matching lab numbers in their original order
     */
    public List<Integer> matchingOrderVersions(Map<Integer, OlisNormalizedReport> candidates) {
        return matchingOrderVersions(candidates, Set.of());
    }

    /** Other charts may disambiguate a card, but cannot contribute a laboratory or a report version. */
    public List<Integer> matchingOrderVersions(Map<Integer, OlisNormalizedReport> candidates, Set<Integer> issuerOnly) {
        if (placerGroupNumber.isEmpty()) return List.of();
        var sameNumber = candidates.entrySet().stream()
                .filter(entry -> placerGroupNumber.equals(entry.getValue().placerGroupNumber())).toList();
        boolean conflictingProvinces = Stream.concat(Stream.of(patient.hinProvince()),
                        sameNumber.stream().map(entry -> entry.getValue().patient().hinProvince()))
                .filter(province -> !province.isEmpty()).distinct().limit(2).count() > 1;
        sameNumber = sameNumber.stream()
                .filter(entry -> !issuerOnly.contains(entry.getKey()))
                .filter(entry -> !conflictingProvinces || patient.hinProvince().equals(entry.getValue().patient().hinProvince()))
                .toList();
        boolean ambiguous = Stream.concat(Stream.of(placerGroupAssigner),
                        sameNumber.stream().map(entry -> entry.getValue().placerGroupAssigner()))
                .filter(assigner -> !assigner.isEmpty()).distinct().limit(2).count() > 1;
        return sameNumber.stream()
                .filter(entry -> !ambiguous || placerGroupAssigner.equals(entry.getValue().placerGroupAssigner()))
                .map(Map.Entry::getKey).toList();
    }

    /** Keep the issuer distinct while collecting search results, before any chart has been checked. */
    public String searchResultKey() {
        return patient.hinProvince() + "|" + contentFingerprint();
    }

    /**
     * Computes a deterministic SHA-256 content fingerprint over the canonical clinical report
     * identity, status, requests, observations, and notes to guarantee idempotent deduplication
     * across repeated OLIS polls or clinician FHIR imports.
     *
     * @return String lowercase 64-character SHA-256 hex digest
     */
    public String contentFingerprint() {
        StringBuilder canonical = new StringBuilder(512);
        canonical.append("v1|")
                .append(placerGroupNumber).append('|')
                .append(fillerOrderNumber).append('|')
                .append(accessionNumber).append('|')
                .append(reportStatus.name()).append('|')
                .append(patient.hin()).append('|')
                .append(patient.mrn()).append('|')
                .append(containsBlockedData).append('|')
                .append(overrideApplied).append('\n');
        for (TestRequestRecord req : testRequests) {
            canonical.append("REQ|")
                    .append(req.requestCode()).append('|')
                    .append(req.fillerOrderNumber()).append('|')
                    .append(req.specimenCollectedAt()).append('|')
                    .append(req.asStored().resultStatus()).append('|')
                    .append(req.testRequestBlocked()).append('\n');
            // Written only when set, so that other reports keep the fingerprint they were stored with.
            if (req.sensitivityMarked()) {
                canonical.append("MARK\n");
            }
            if (req.parentResult() != null) {
                canonical.append("PARENT|").append(req.parentResult().value()).append('\n');
            }
            appendObservationsFingerprint(canonical, req.observations());
            for (String note : req.requestNotes()) {
                canonical.append("RNTE|").append(note).append('\n');
            }
        }
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(canonical.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    /**
     * Recognizes OLIS and CARLOS abnormal/critical flags ({@code A}, {@code AA}, {@code H},
     * {@code HH}, {@code L}, {@code LL}, {@code AB}, {@code CR}, {@code *}, {@code >}, {@code <},
     * {@code C}) including tilde-delimited multi-flags.
     *
     * @param flag String raw abnormal flag value (nullable)
     * @return boolean {@code true} if abnormal or critical
     */
    public static boolean isAbnormalCode(String flag) {
        if (flag == null || flag.isBlank()) {
            return false;
        }
        String[] parts = flag.split("~");
        for (String part : parts) {
            String normalized = part.trim().toUpperCase(Locale.ROOT);
            if (normalized.isEmpty() || "N".equals(normalized) || "NORMAL".equals(normalized)) {
                continue;
            }
            if (MessageHandler.isAbnormalFlag(normalized)) {
                return true;
            }
            switch (normalized) {
                case "AB", "CR", "*", "HI", "LO", "HIGH", "LOW", "POS", "POSITIVE", "U", "D", "R", "S" -> {
                    if (!"S".equals(normalized)) {
                        return true;
                    }
                }
                default -> {
                    // Other flags (e.g., S = susceptible, I = intermediate) are not abnormal alerts
                }
            }
        }
        return false;
    }

    /**
     * Recognizes OLIS critical abnormality flags ({@code CR}, {@code AA}, {@code HH}, {@code LL}).
     *
     * @param flag String raw abnormal flag value (nullable)
     * @return boolean {@code true} if critical
     */
    public static boolean isCriticalCode(String flag) {
        if (flag == null || flag.isBlank()) {
            return false;
        }
        for (String part : flag.split("~")) {
            String normalized = part.trim().toUpperCase(Locale.ROOT);
            if ("CR".equals(normalized) || "AA".equals(normalized)
                    || "HH".equals(normalized) || "LL".equals(normalized)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns a PHI-redacted summary safe for accidental logging or debugging.
     *
     * @return String non-PHI diagnostic representation
     */
    @Override
    public String toString() {
        return "OlisNormalizedReport[placerGroupNumber=" + placerGroupNumber
                + ", fillerOrderNumber=" + fillerOrderNumber
                + ", accessionNumber=" + accessionNumber
                + ", reportStatus=" + reportStatus
                + ", sourceTransport=" + sourceTransport
                + ", requests=" + testRequests.size()
                + ", containsBlockedData=" + containsBlockedData
                + ", overrideApplied=" + overrideApplied + "]";
    }

    private static List<ObservationRecord> markObservationsOverride(
            List<ObservationRecord> obsList, boolean inheritedBlocked, boolean applied) {
        List<ObservationRecord> updated = new ArrayList<>(obsList.size());
        for (ObservationRecord obs : obsList) {
            boolean effBlocked = inheritedBlocked || obs.blocked();
            boolean effOverride = applied;
            boolean redacted = effBlocked && !effOverride;
            updated.add(new ObservationRecord(
                    obs.observationCode(), obs.observationName(), obs.codingSystem(),
                    obs.subId(), obs.valueType(),
                    redacted ? BLOCKED_RESULT_PLACEHOLDER : obs.value(),
                    redacted ? "" : obs.units(),
                    redacted ? "" : obs.referenceRange(),
                    redacted ? "" : obs.abnormalFlag(),
                    obs.resultStatus(),
                    obs.observationTimestamp(), obs.performingLabName(),
                    effBlocked, effOverride,
                    markObservationsOverride(obs.childObservations(), effBlocked, applied),
                    redacted ? List.of() : obs.observationNotes()));
        }
        return updated;
    }

    private static void appendObservationsFingerprint(StringBuilder sb, List<ObservationRecord> obsList) {
        for (ObservationRecord obs : obsList) {
            sb.append("OBS|")
                    .append(obs.observationCode()).append('|')
                    .append(obs.subId()).append('|')
                    .append(obs.valueType()).append('|')
                    .append(obs.displayValue()).append('|')
                    .append(obs.units()).append('|')
                    .append(obs.referenceRange()).append('|')
                    .append(obs.abnormalFlag()).append('|')
                    .append(obs.resultStatus()).append('|')
                    .append(obs.blocked()).append('|')
                    .append(obs.sensitiveOverride()).append('\n');
            for (String note : obs.observationNotes()) {
                sb.append("ONTE|").append(note).append('\n');
            }
            appendObservationsFingerprint(sb, obs.childObservations());
        }
    }

    private static boolean hasAbnormalInList(List<ObservationRecord> obsList) {
        for (ObservationRecord obs : obsList) {
            if (!obs.isCancelled() && obs.isAbnormal()) {
                return true;
            }
            if (hasAbnormalInList(obs.childObservations())) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasCriticalInList(List<ObservationRecord> obsList) {
        for (ObservationRecord obs : obsList) {
            if (!obs.isCancelled() && obs.isCritical()) {
                return true;
            }
            if (hasCriticalInList(obs.childObservations())) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasStandingResult(List<ObservationRecord> obsList) {
        for (ObservationRecord obs : obsList) {
            if (!obs.isCancelled() || hasStandingResult(obs.childObservations())) {
                return true;
            }
        }
        return false;
    }

    private static int countFinalInList(List<ObservationRecord> obsList) {
        int count = 0;
        for (ObservationRecord obs : obsList) {
            if (obs.isFinalOrCorrected()) {
                count++;
            }
            count += countFinalInList(obs.childObservations());
        }
        return count;
    }

    private static void addIfNotEmpty(List<String> target, String value) {
        if (value != null && !value.isBlank()) {
            target.add(value.trim());
        }
    }

    private static String nonNull(String value) {
        return value == null ? "" : value.trim();
    }
}
