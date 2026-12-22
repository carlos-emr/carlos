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
package io.github.carlos_emr.carlos.integration.olis.fhir;

import io.github.carlos_emr.carlos.integration.olis.config.OlisValidationException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Immutable, fail-closed validated query criteria for Ontario Health OLIS FHIR R4 Provider Query
 * ({@code v2.0.2} / {@code v2.0.1} {@code GET /DiagnosticReport}).
 *
 * <p>Enforces mandatory patient identifier (10-digit Ontario HCN or validated local MRN URI),
 * ISO-8601 birthdate, consistent single-axis start/end date filters ({@code issued} or
 * {@code specimen.collected}, never mixed), test result code cap ({@value #MAX_RESULT_CODES}),
 * test request code cap ({@value #MAX_REQUEST_CODES}), and zero-PHI {@link #toString()}.</p>
 *
 * @since 2026-12-20
 */
public final class OlisFhirQueryCriteria {

    /** Canonical Ontario Health DiagnosticReport profile URL. */
    public static final String PROFILE_URL =
            "http://ehealthontario.ca/StructureDefinition/ca-on-lab-profile-DiagnosticReport";

    /** Canonical Ontario Health Card Number (HCN) FHIR NamingSystem URI. */
    public static final String ONTARIO_HCN_SYSTEM =
            "https://fhir.infoway-inforoute.ca/NamingSystem/ca-on-patient-hcn";

    /** Hard cap on Test Result / Observation codes per OLIS FHIR query. */
    public static final int MAX_RESULT_CODES = 200;

    /** Hard cap on Test Request codes per OLIS FHIR query. */
    public static final int MAX_REQUEST_CODES = 100;

    /** Maximum allowed {@code _count} page size. */
    public static final int MAX_PAGE_SIZE = 200;

    private static final Pattern ONTARIO_HIN_PATTERN = Pattern.compile("^\\d{10}$");
    private static final Pattern CODE_TOKEN_PATTERN = Pattern.compile("^[A-Za-z0-9._:/|-]{1,64}$");
    private static final Set<String> VALID_GENDERS = Set.of("male", "female", "other", "unknown");
    private static final Set<String> VALID_STATUSES = Set.of(
            "registered", "preliminary", "final", "amended", "corrected", "cancelled");
    private static final Set<String> VALID_ABNORMAL_FLAGS = Set.of("AB", "CR");

    /** Allowed FHIR date search axes for OLIS queries. */
    public enum DateAxis {
        /** DiagnosticReport {@code issued} date parameter. */
        ISSUED("issued"),
        /** Specimen collection {@code specimen.collected} date parameter. */
        SPECIMEN_COLLECTED("specimen.collected");

        private final String paramName;

        DateAxis(String paramName) {
            this.paramName = paramName;
        }

        /**
         * Returns the FHIR query parameter name for this date axis.
         *
         * @return String FHIR parameter name
         */
        public String getParamName() {
            return paramName;
        }
    }

    private final Integer demographicNo;
    private final String patientIdentifierSystem;
    private final String patientIdentifierValue;
    private final LocalDate patientBirthDate;
    private final DateAxis dateAxis;
    private final Instant startDate;
    private final Instant endDate;
    private final String patientGender;
    private final String diagnosticReportIdentifier;
    private final List<String> resultCodes;
    private final List<String> requestCodes;
    private final String status;
    private final String abnormalFlag;
    private final Integer pageSize;
    private final boolean consentOverrideUsed;
    private final String resultCodeParamName;
    private final String requestCodeParamName;

    private OlisFhirQueryCriteria(Builder b) {
        if (b.demographicNo == null || b.demographicNo <= 0) {
            throw new OlisValidationException("demographicNo must be a positive chart identifier");
        }
        String sys = trimToNull(b.patientIdentifierSystem);
        if (sys == null) {
            sys = ONTARIO_HCN_SYSTEM;
        }
        String val = trimToNull(b.patientIdentifierValue);
        if (val == null) {
            throw new OlisValidationException("patient.identifier value is required");
        }
        if (ONTARIO_HCN_SYSTEM.equals(sys)) {
            String digitsOnly = val.replaceAll("[\\s-]", "");
            if (!ONTARIO_HIN_PATTERN.matcher(digitsOnly).matches()) {
                throw new OlisValidationException("Ontario Health Number must be exactly 10 digits");
            }
            val = digitsOnly;
        } else {
            validateAssigningAuthorityUri(sys);
            if (containsControlChars(val) || val.length() > 64) {
                throw new OlisValidationException("Local patient MRN identifier value is invalid");
            }
        }
        if (b.patientBirthDate == null) {
            throw new OlisValidationException("patient.birthdate is required");
        }
        if (b.dateAxis == null) {
            throw new OlisValidationException("Date filter axis (issued or specimen.collected) is required");
        }
        if (b.endDateAxis != null && b.endDateAxis != b.dateAxis) {
            throw new OlisValidationException(
                    "Start and end date filters must use the same parameter (issued or specimen.collected)");
        }
        if (b.startDate == null) {
            throw new OlisValidationException("Start date is required for OLIS FHIR R4 queries");
        }
        if (b.endDate != null && b.endDate.isBefore(b.startDate)) {
            throw new OlisValidationException("End date must not be earlier than start date");
        }

        String gender = trimToNull(b.patientGender);
        if (gender != null) {
            gender = gender.toLowerCase(Locale.ROOT);
            if (!VALID_GENDERS.contains(gender)) {
                throw new OlisValidationException("patient.gender must be one of male, female, other, unknown");
            }
        }
        String reportId = trimToNull(b.diagnosticReportIdentifier);
        if (reportId != null && (containsControlChars(reportId) || reportId.length() > 128)) {
            throw new OlisValidationException("DiagnosticReport identifier is invalid");
        }

        List<String> validatedResultCodes = validateCodeList(b.resultCodes, MAX_RESULT_CODES, "Test result codes");
        List<String> validatedRequestCodes = validateCodeList(b.requestCodes, MAX_REQUEST_CODES, "Test request codes");

        String normStatus = trimToNull(b.status);
        if (normStatus != null) {
            normStatus = normStatus.toLowerCase(Locale.ROOT);
            if (!VALID_STATUSES.contains(normStatus)) {
                throw new OlisValidationException("Unsupported OLIS DiagnosticReport status filter");
            }
        }
        String normAbnormal = trimToNull(b.abnormalFlag);
        if (normAbnormal != null) {
            normAbnormal = normAbnormal.toUpperCase(Locale.ROOT);
            if (!VALID_ABNORMAL_FLAGS.contains(normAbnormal)) {
                throw new OlisValidationException("Abnormal interpretation filter must be AB or CR");
            }
        }
        if (b.pageSize != null && (b.pageSize < 1 || b.pageSize > MAX_PAGE_SIZE)) {
            throw new OlisValidationException("_count must be between 1 and " + MAX_PAGE_SIZE);
        }

        this.demographicNo = b.demographicNo;
        this.patientIdentifierSystem = sys;
        this.patientIdentifierValue = val;
        this.patientBirthDate = b.patientBirthDate;
        this.dateAxis = b.dateAxis;
        this.startDate = b.startDate;
        this.endDate = b.endDate;
        this.patientGender = gender;
        this.diagnosticReportIdentifier = reportId;
        this.resultCodes = validatedResultCodes;
        this.requestCodes = validatedRequestCodes;
        this.status = normStatus;
        this.abnormalFlag = normAbnormal;
        this.pageSize = b.pageSize;
        this.consentOverrideUsed = b.consentOverrideUsed;
        this.resultCodeParamName = defaultParam(b.resultCodeParamName, "code");
        this.requestCodeParamName = defaultParam(b.requestCodeParamName, "based-on:ServiceRequest.code");
    }

    /**
     * Returns a new builder for {@link OlisFhirQueryCriteria}.
     *
     * @return Builder criteria builder
     */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * Returns a copy of this criteria with an updated bounded {@code [windowStart, windowEnd]} range
     * (used during 4 MiB response-size window bisection).
     *
     * @param windowStart Instant inclusive sub-window start
     * @param windowEnd   Instant inclusive sub-window end
     * @return OlisFhirQueryCriteria windowed criteria
     */
    public OlisFhirQueryCriteria withDateWindow(Instant windowStart, Instant windowEnd) {
        return builder()
                .demographicNo(demographicNo)
                .patientIdentifier(patientIdentifierSystem, patientIdentifierValue)
                .patientBirthDate(patientBirthDate)
                .dateAxis(dateAxis)
                .startDate(windowStart)
                .endDate(windowEnd)
                .patientGender(patientGender)
                .diagnosticReportIdentifier(diagnosticReportIdentifier)
                .resultCodes(resultCodes)
                .requestCodes(requestCodes)
                .status(status)
                .abnormalFlag(abnormalFlag)
                .pageSize(pageSize)
                .consentOverrideUsed(consentOverrideUsed)
                .resultCodeParamName(resultCodeParamName)
                .requestCodeParamName(requestCodeParamName)
                .build();
    }

    /**
     * Encodes the validated criteria into an OLIS FHIR R4 query string (never logged or persisted).
     *
     * @param effectiveEnd Instant resolved end instant (either {@link #getEndDate()} or current UTC instant)
     * @return String URL-encoded FHIR R4 query string
     */
    public String toEncodedQueryString(Instant effectiveEnd) {
        if (effectiveEnd == null || effectiveEnd.isBefore(startDate)) {
            throw new OlisValidationException("Effective end date must not precede start date");
        }
        List<String> params = new ArrayList<>();
        params.add("_profile=" + encode(PROFILE_URL));
        params.add("patient.identifier=" + encode(patientIdentifierSystem + "|" + patientIdentifierValue));
        params.add("patient.birthdate=" + encode(DateTimeFormatter.ISO_LOCAL_DATE.format(patientBirthDate)));
        params.add(dateAxis.getParamName() + "=" + encode("ge" + startDate.toString()));
        params.add(dateAxis.getParamName() + "=" + encode("le" + effectiveEnd.toString()));
        if (patientGender != null) {
            params.add("patient.gender=" + encode(patientGender));
        }
        if (diagnosticReportIdentifier != null) {
            params.add("identifier=" + encode(diagnosticReportIdentifier));
        }
        if (!resultCodes.isEmpty()) {
            params.add(resultCodeParamName + "=" + encode(String.join(",", resultCodes)));
        }
        if (!requestCodes.isEmpty()) {
            params.add(requestCodeParamName + "=" + encode(String.join(",", requestCodes)));
        }
        if (status != null) {
            params.add("status=" + encode(status));
        }
        if (abnormalFlag != null) {
            params.add("result:Observation.interpretation=" + encode(abnormalFlag));
        }
        if (pageSize != null) {
            params.add("_count=" + pageSize);
        }
        return String.join("&", params);
    }

    public Integer getDemographicNo() {
        return demographicNo;
    }

    public String getPatientIdentifierSystem() {
        return patientIdentifierSystem;
    }

    public String getPatientIdentifierValue() {
        return patientIdentifierValue;
    }

    public LocalDate getPatientBirthDate() {
        return patientBirthDate;
    }

    public DateAxis getDateAxis() {
        return dateAxis;
    }

    public Instant getStartDate() {
        return startDate;
    }

    public Instant getEndDate() {
        return endDate;
    }

    public String getPatientGender() {
        return patientGender;
    }

    public String getDiagnosticReportIdentifier() {
        return diagnosticReportIdentifier;
    }

    public List<String> getResultCodes() {
        return resultCodes;
    }

    public List<String> getRequestCodes() {
        return requestCodes;
    }

    public String getStatus() {
        return status;
    }

    public String getAbnormalFlag() {
        return abnormalFlag;
    }

    public Integer getPageSize() {
        return pageSize;
    }

    public boolean isConsentOverrideUsed() {
        return consentOverrideUsed;
    }

    @Override
    public String toString() {
        return "OlisFhirQueryCriteria{"
                + "dateAxis=" + dateAxis
                + ", resultCodeCount=" + resultCodes.size()
                + ", requestCodeCount=" + requestCodes.size()
                + ", consentOverrideUsed=" + consentOverrideUsed
                + '}';
    }

    private static List<String> validateCodeList(List<String> rawCodes, int cap, String label) {
        if (rawCodes == null || rawCodes.isEmpty()) {
            return List.of();
        }
        Set<String> deduped = new LinkedHashSet<>();
        for (String raw : rawCodes) {
            String trimmed = trimToNull(raw);
            if (trimmed == null) {
                continue;
            }
            if (!CODE_TOKEN_PATTERN.matcher(trimmed).matches()) {
                throw new OlisValidationException(label + " contain an invalid code format");
            }
            deduped.add(trimmed);
            if (deduped.size() > cap) {
                throw new OlisValidationException(label + " exceed the maximum limit of " + cap + " codes per query");
            }
        }
        return Collections.unmodifiableList(new ArrayList<>(deduped));
    }

    private static void validateAssigningAuthorityUri(String uriText) {
        try {
            URI uri = new URI(uriText);
            String scheme = uri.getScheme();
            String lowerScheme = scheme == null ? null : scheme.toLowerCase(Locale.ROOT);
            if (lowerScheme == null
                    || (!"https".equals(lowerScheme) && !"http".equals(lowerScheme)
                            && !"urn".equals(lowerScheme))) {
                throw new OlisValidationException("patient.identifier system must be a valid URI");
            }
        } catch (URISyntaxException ex) {
            throw new OlisValidationException("patient.identifier system URI is malformed", ex);
        }
    }

    private static boolean containsControlChars(String value) {
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            if (ch < 0x20 || ch == 0x7F) {
                return true;
            }
        }
        return false;
    }

    private static String defaultParam(String raw, String fallback) {
        String trimmed = trimToNull(raw);
        if (trimmed == null) {
            return fallback;
        }
        if (containsControlChars(trimmed) || trimmed.contains("&") || trimmed.contains("=")) {
            throw new OlisValidationException("Invalid FHIR query parameter name");
        }
        return trimmed;
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    /** Fluent builder for {@link OlisFhirQueryCriteria}. */
    public static final class Builder {
        private Integer demographicNo;
        private String patientIdentifierSystem = ONTARIO_HCN_SYSTEM;
        private String patientIdentifierValue;
        private LocalDate patientBirthDate;
        private DateAxis dateAxis = DateAxis.ISSUED;
        private DateAxis endDateAxis;
        private Instant startDate;
        private Instant endDate;
        private String patientGender;
        private String diagnosticReportIdentifier;
        private List<String> resultCodes = List.of();
        private List<String> requestCodes = List.of();
        private String status;
        private String abnormalFlag;
        private Integer pageSize;
        private boolean consentOverrideUsed;
        private String resultCodeParamName = "code";
        private String requestCodeParamName = "based-on:ServiceRequest.code";

        public Builder demographicNo(Integer demographicNo) {
            this.demographicNo = demographicNo;
            return this;
        }

        public Builder ontarioHin(String hin) {
            this.patientIdentifierSystem = ONTARIO_HCN_SYSTEM;
            this.patientIdentifierValue = hin;
            return this;
        }

        public Builder patientIdentifier(String systemUri, String value) {
            this.patientIdentifierSystem = systemUri;
            this.patientIdentifierValue = value;
            return this;
        }

        public Builder patientBirthDate(LocalDate patientBirthDate) {
            this.patientBirthDate = patientBirthDate;
            return this;
        }

        public Builder dateAxis(DateAxis dateAxis) {
            this.dateAxis = dateAxis;
            return this;
        }

        public Builder endDateAxis(DateAxis endDateAxis) {
            this.endDateAxis = endDateAxis;
            return this;
        }

        public Builder startDate(Instant startDate) {
            this.startDate = startDate;
            return this;
        }

        public Builder endDate(Instant endDate) {
            this.endDate = endDate;
            return this;
        }

        public Builder patientGender(String patientGender) {
            this.patientGender = patientGender;
            return this;
        }

        public Builder diagnosticReportIdentifier(String diagnosticReportIdentifier) {
            this.diagnosticReportIdentifier = diagnosticReportIdentifier;
            return this;
        }

        public Builder resultCodes(List<String> resultCodes) {
            this.resultCodes = resultCodes == null ? List.of() : List.copyOf(resultCodes);
            return this;
        }

        public Builder requestCodes(List<String> requestCodes) {
            this.requestCodes = requestCodes == null ? List.of() : List.copyOf(requestCodes);
            return this;
        }

        public Builder status(String status) {
            this.status = status;
            return this;
        }

        public Builder abnormalFlag(String abnormalFlag) {
            this.abnormalFlag = abnormalFlag;
            return this;
        }

        public Builder pageSize(Integer pageSize) {
            this.pageSize = pageSize;
            return this;
        }

        public Builder consentOverrideUsed(boolean consentOverrideUsed) {
            this.consentOverrideUsed = consentOverrideUsed;
            return this;
        }

        public Builder resultCodeParamName(String resultCodeParamName) {
            this.resultCodeParamName = resultCodeParamName;
            return this;
        }

        public Builder requestCodeParamName(String requestCodeParamName) {
            this.requestCodeParamName = requestCodeParamName;
            return this;
        }

        public OlisFhirQueryCriteria build() {
            return new OlisFhirQueryCriteria(this);
        }
    }
}
