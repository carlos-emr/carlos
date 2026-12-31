/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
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
package io.github.carlos_emr.carlos.integration.olis.web;

import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.integration.cms.support.OntarioHealthCards;
import io.github.carlos_emr.carlos.integration.olis.config.OlisValidationException;
import io.github.carlos_emr.carlos.integration.olis.fhir.OlisFhirQueryCriteria;
import io.github.carlos_emr.carlos.integration.olis.hl7.OlisHl7QueryBuilder;
import io.github.carlos_emr.carlos.integration.olis.hl7.OlisHl7QueryProfile;
import io.github.carlos_emr.carlos.integration.olis.hl7.OlisHl7QueryRequest;
import io.github.carlos_emr.carlos.integration.olis.hl7.OlisHl7RequestingHic;
import io.github.carlos_emr.carlos.integration.olis.ingest.OlisPatientIdentity;
import io.github.carlos_emr.carlos.integration.pcoi.PcoiConsentCodes;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.apache.commons.lang3.StringUtils;

/** Turns what the search page asks for into the question to OLIS, which is always about the patient of the chart. */
final class OlisPatientQuery {

    private OlisPatientQuery() {
    }

    /** The question over FHIR. */
    static OlisFhirQueryCriteria overFhir(OlisQueryForm form, int demographicNo, Demographic patient, Locale locale) {
        OlisFhirQueryCriteria.Builder builder = OlisFhirQueryCriteria.builder()
                .demographicNo(demographicNo)
                .ontarioHin(resolveVerifiedHin(form.hin(), patient, locale))
                .patientBirthDate(resolveVerifiedBirthDate(form.birthDate(), patient))
                .consentOverrideUsed(form.consentOverride())
                .dateAxis("specimen.collected".equals(StringUtils.trimToEmpty(form.dateAxis()).toLowerCase(Locale.ROOT))
                        ? OlisFhirQueryCriteria.DateAxis.SPECIMEN_COLLECTED : OlisFhirQueryCriteria.DateAxis.ISSUED);
        Instant start = parseInstantStart(form.startDate());
        if (start != null) {
            builder.startDate(start);
        }
        Instant end = parseInstantEnd(form.endDate());
        if (end != null) {
            builder.endDate(end);
        }
        List<String> requestCodes = splitCodes(form.requestCodes());
        if (!requestCodes.isEmpty()) {
            builder.requestCodes(requestCodes);
        }
        List<String> resultCodes = splitCodes(form.resultCodes());
        if (!resultCodes.isEmpty()) {
            builder.resultCodes(resultCodes);
        }
        if (StringUtils.isNotBlank(form.status())) {
            builder.status(form.status().trim());
        }
        if (StringUtils.isNotBlank(form.abnormalFlag())) {
            builder.abnormalFlag(form.abnormalFlag().trim());
        }
        return builder.build();
    }

    /**
     * The question over HL7.
     *
     * @param overrideBasis on whose consent the search overrides a block, or {@code null} if it does not
     */
    static OlisHl7QueryRequest overHl7(OlisQueryForm form, OlisHl7QueryProfile profile, Provider clinician,
            Integer demographicNo, Demographic patient, PcoiConsentCodes.ConsentBasis overrideBasis, Locale locale) {
        OlisHl7QueryRequest.Builder builder = about(profile, form.hin(), demographicNo, patient, locale);
        if (StringUtils.isNotBlank(form.placerGroupNumber())) {
            builder.placerGroupNumber(form.placerGroupNumber().trim())
                    .placerGroupAuthority(form.placerGroupAuthority());
        }
        Instant start = parseInstantStart(form.startDate());
        Instant end = parseInstantEnd(form.endDate());
        if (start != null) {
            builder.startTimestamp(start);
        }
        if (end != null) {
            builder.endTimestamp(end);
        }
        List<String> requestCodes = splitCodes(form.requestCodes());
        if (!requestCodes.isEmpty()) {
            builder.requestCodes(requestCodes);
        }
        List<String> resultCodes = splitCodes(form.resultCodes());
        if (!resultCodes.isEmpty()) {
            builder.resultCodes(resultCodes);
        }
        if (overrideBasis != null) {
            if (demographicNo == null) {
                throw new OlisValidationException(
                        "demographicNo is required when executing an OLIS HL7 query with consent override");
            }
            addInlineOverride(builder, form, clinician, overrideBasis, locale);
        }
        return builder.build();
    }

    /** Starts an HL7 query about the patient of the chart. */
    static OlisHl7QueryRequest.Builder about(OlisHl7QueryProfile profile, String submittedHin, Integer demographicNo,
            Demographic patient, Locale locale) {
        OlisHl7QueryRequest.Builder builder = OlisHl7QueryRequest.builder(profile)
                .patientHin(resolveVerifiedHin(submittedHin, patient, locale))
                .patientName(patient.getLastName(), patient.getFirstName())
                .patientSex(patient.getSex());
        if (demographicNo != null) {
            builder.demographicNo(demographicNo);
        }
        LocalDate dob = parseDate(OlisPatientIdentity.birthDate(patient));
        if (dob != null) {
            builder.patientDob(dob);
        }
        return builder;
    }

    /**
     * Adds the override with what OLIS wants to know about it: the licensed practitioner who overrides, and the
     * substitute decision maker or the person at risk.
     */
    private static void addInlineOverride(OlisHl7QueryRequest.Builder builder, OlisQueryForm form,
            Provider clinician, PcoiConsentCodes.ConsentBasis basis, Locale locale) {
        String licence = StringUtils.trimToEmpty(clinician.getPractitionerNo());
        String licenceType = OlisHl7RequestingHic.publishedLicenceType(clinician.getPractitionerNoType());
        if (licence.isEmpty() || licenceType.isEmpty()) {
            throw new OlisValidationException(LocaleUtils.getMessage(locale, "olis.search.consent.noLicence"));
        }
        String risk = null;
        if (basis == PcoiConsentCodes.ConsentBasis.SDM_EXPRESS) {
            String firstName = StringUtils.trimToEmpty(form.sdmFirstName());
            String lastName = StringUtils.trimToEmpty(form.sdmLastName());
            if (firstName.isEmpty() || firstName.length() > OlisHl7QueryBuilder.MAX_DECISION_MAKER_FIRST_NAME
                    || lastName.isEmpty() || lastName.length() > OlisHl7QueryBuilder.MAX_DECISION_MAKER_LAST_NAME) {
                throw new OlisValidationException(LocaleUtils.getMessage(locale, "olis.search.consent.noSdmName"));
            }
            builder.substituteDecisionMaker(firstName, lastName);
        } else if (basis == PcoiConsentCodes.ConsentBasis.EMERGENCY) {
            risk = switch (StringUtils.trimToEmpty(form.emergencyRisk())) {
                case "PATIENT" -> "R";
                case "OTHERS" -> "Q";
                default -> throw new OlisValidationException(
                        LocaleUtils.getMessage(locale, "olis.search.consent.noRisk"));
            };
        }
        builder.inlineConsentOverride(licence, licenceType, risk, basis, form.consentReason());
    }

    /**
     * OLIS is only asked for the health number of the chart: the transaction log names the chart and not the number,
     * so it would not show that somebody else was looked up. A typed number can only confirm the one of the chart.
     */
    private static String resolveVerifiedHin(String submittedHin, Demographic patient, Locale locale) {
        if (patient == null) {
            throw new OlisValidationException(LocaleUtils.getMessage(locale, "olis.search.noChart"));
        }
        if (StringUtils.isBlank(patient.getHin())) {
            throw new OlisValidationException(LocaleUtils.getMessage(locale, "olis.search.noHealthNumber"));
        }
        // OLIS files these patients under their other number, so its "nothing found" would say nothing about them.
        if (OntarioHealthCards.isIssuedElsewhere(patient)) {
            throw new OlisValidationException(LocaleUtils.getMessage(locale, "olis.search.notOntarioCard"));
        }
        String chartHin = OlisPatientIdentity.healthNumber(patient.getHin());
        if (StringUtils.isNotBlank(submittedHin) && !chartHin.equals(OlisPatientIdentity.healthNumber(submittedHin))) {
            throw new OlisValidationException("Submitted health card number does not match the selected patient chart");
        }
        return chartHin;
    }

    /**
     * OLIS is only asked for the date of birth of the chart, matching {@link #resolveVerifiedHin}:
     * a submitted date can only confirm the chart's date of birth, never
     * substitute a different patient's date of birth.
     */
    private static LocalDate resolveVerifiedBirthDate(String submitted, Demographic patient) {
        LocalDate chartDob = parseDate(OlisPatientIdentity.birthDate(patient));
        if (StringUtils.isNotBlank(submitted)) {
            LocalDate submittedDob = parseDate(submitted);
            if (chartDob == null || !chartDob.equals(submittedDob)) {
                throw new OlisValidationException(
                        "Submitted date of birth does not match the selected patient chart");
            }
        }
        return chartDob;
    }

    private static List<String> splitCodes(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        return Arrays.stream(raw.split("[,\\s]+"))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }

    private static LocalDate parseDate(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(raw.trim());
        } catch (DateTimeParseException _) {
            throw new OlisValidationException("Invalid ISO date format (expected YYYY-MM-DD)");
        }
    }

    /** The user types days of the clinic's calendar. Not every Ontario clinic is on Toronto time. */
    private static Instant parseInstantStart(String raw) {
        LocalDate d = parseDate(raw);
        return d == null ? null : d.atStartOfDay(ZoneId.systemDefault()).toInstant();
    }

    private static Instant parseInstantEnd(String raw) {
        LocalDate d = parseDate(raw);
        return d == null ? null : d.atTime(23, 59, 59).atZone(ZoneId.systemDefault()).toInstant();
    }
}
