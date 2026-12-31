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

import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.integration.olis.config.OlisTransportException;
import io.github.carlos_emr.carlos.integration.olis.config.OlisValidationException;
import io.github.carlos_emr.carlos.integration.olis.consent.OlisConsentOverrideCoordinator;
import io.github.carlos_emr.carlos.integration.olis.fhir.OlisFhirQueryCriteria;
import io.github.carlos_emr.carlos.integration.olis.fhir.OlisFhirQueryResult;
import io.github.carlos_emr.carlos.integration.olis.hl7.OlisHl7QueryProfile;
import io.github.carlos_emr.carlos.integration.olis.hl7.OlisHl7QueryRequest;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConsentOverrideLog;
import io.github.carlos_emr.carlos.integration.olis.model.OlisTransactionLog;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisFhirBundleParser;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.ConsentWarning;
import io.github.carlos_emr.carlos.integration.olis.service.OlisHl7SearchResult;
import io.github.carlos_emr.carlos.integration.olis.service.OlisHl7SearchResult.Completion;
import io.github.carlos_emr.carlos.integration.olis.service.OlisQueryGateway;
import io.github.carlos_emr.carlos.integration.olis.soap.OlisFailureCause;
import io.github.carlos_emr.carlos.integration.olis.web.OlisRequestResolver.ClinicalRequest;
import io.github.carlos_emr.carlos.integration.oneid.session.OneIdReturnDestination;
import io.github.carlos_emr.carlos.integration.pcoi.PcoiConsentCodes;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.hl7.fhir.r4.model.Bundle;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Lazy;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * Searches OLIS for the results of one patient and says what was found, in the form that the script of the search page
 * reads. The reports themselves stay on the server: the page gets a handle, with which it can import or print them, and
 * nothing that is blocked.
 *
 * @since 2026-12-20
 */
@Service
@Lazy
public class OlisPatientSearchService {

    private static final Logger LOGGER = MiscUtils.getLogger();
    /** The text for the user in the answer to the script of the page. */
    private static final String MESSAGE = "message";

    private final DemographicDao patients;
    private final OlisFhirBundleParser fhirParser;
    private final OlisReportReplyComposer replies;
    // Both need the key of the ONE ID store, so each is created with the first request that uses it.
    private final ObjectProvider<OlisQueryGateway> gateway;
    private final ObjectProvider<OlisConsentOverrideCoordinator> consents;

    public OlisPatientSearchService(DemographicDao patients, OlisFhirBundleParser fhirParser,
            OlisReportReplyComposer replies, ObjectProvider<OlisQueryGateway> gateway,
            ObjectProvider<OlisConsentOverrideCoordinator> consents) {
        this.patients = patients;
        this.fhirParser = fhirParser;
        this.replies = replies;
        this.gateway = gateway;
        this.consents = consents;
    }

    /**
     * Asks over FHIR.
     *
     * @throws OlisRefusedException    if the search is to use a consent override that nobody has recorded
     * @throws OlisValidationException if the question is not one that OLIS may be asked
     */
    Map<String, Object> searchOverFhir(ClinicalRequest asked, OlisQueryForm form, HttpServletRequest request,
            Locale locale) {
        Integer demographicNo = asked.demographicNo();
        if (demographicNo == null) {
            throw new OlisValidationException("demographicNo is required for OLIS FHIR query");
        }
        Demographic patient = patients.getDemographicById(demographicNo);
        OlisFhirQueryCriteria criteria = OlisPatientQuery.overFhir(form, demographicNo, patient, locale);
        if (form.consentOverride() && !consents.getObject().hasVerifiedActiveOverride(
                asked.providerNo(), demographicNo, OlisTransactionLog.Transport.FHIR_R4)) {
            throw new OlisRefusedException(HttpStatus.FORBIDDEN, "CONSENT_OVERRIDE_NOT_VERIFIED",
                    "An audited PCOI consent override is required before querying with override enabled.");
        }
        OlisFhirQueryResult result = gateway.getObject().executeFhirPatientQuery(
                request, asked.user(), criteria, null);

        List<OlisNormalizedReport> reports = reportsOf(result, form.consentOverride());
        String resultHandle = OlisSearchSessionStore.storeResult(
                request.getSession(false),
                asked.providerNo(),
                demographicNo,
                OlisTransactionLog.Transport.FHIR_R4,
                reports,
                form.consentOverride(),
                result.isTruncated() || !result.isCompleted(),
                Instant.now());

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("ok", result.isCompleted() || result.isTruncated());
        body.put("transport", "FHIR_R4");
        body.put("format", "FHIR");
        body.put("outcome", result.outcome().name());
        body.put("transactionLogId", result.transactionLogId());
        body.put("resultHandle", resultHandle);
        body.put("reauthRequired", result.reauthRequired());
        if (result.reauthRequired()) {
            body.put("reconnectPath", OneIdReturnDestination.OLIS_RESUME.resolvePath(request.getContextPath()));
            body.put("oneIdConnectPath", request.getContextPath() + "/oneId/connect");
        }
        body.put("blocked320", result.consentDetection().blocked320());
        body.put("blocked920", result.consentDetection().blocked920());
        body.put("consentNotices", result.consentDetection().notices());
        body.put("warningCodes", result.consentDetection().warningCodes());
        body.put("pcoiFrameOrigins", consents.getObject().allowedFrameOrigins());
        body.put("supportRef", result.supportRef());
        body.put("truncated", result.isTruncated());
        // The page shows the reports that arrived in every case, so the message has to say when they are not all.
        if (result.isTruncated()) {
            body.put(MESSAGE, LocaleUtils.getMessage(locale, "olis.search.results.shortened"));
        } else if (!result.isCompleted()) {
            body.put("errorCode", Objects.requireNonNullElse(result.errorCategory(), result.outcome().name()));
            body.put(MESSAGE, reports.isEmpty()
                    ? "OLIS query did not complete (" + result.outcome().name() + ")."
                    : LocaleUtils.getMessage(locale, "olis.search.results.stopped"));
        }
        body.put("reports", replies.compose(reports, patient));
        return body;
    }

    /** The reports of all parts of the answer, each of them once. */
    private List<OlisNormalizedReport> reportsOf(OlisFhirQueryResult result, boolean overrideApplied) {
        Map<String, OlisNormalizedReport> reports = new LinkedHashMap<>();
        for (Bundle bundle : result.bundles()) {
            for (OlisNormalizedReport parsed : fhirParser.normalizeBundle(bundle, overrideApplied).reports()) {
                OlisNormalizedReport report = parsed.withOverrideApplied(overrideApplied);
                reports.putIfAbsent(report.searchResultKey(), report);
            }
        }
        return new ArrayList<>(reports.values());
    }

    /**
     * Asks over HL7. An override that was to go with a question that cannot be asked is recorded as not sent.
     *
     * @throws OlisRefusedException    if OLIS cannot be reached
     * @throws OlisValidationException if the question is not one that OLIS may be asked
     */
    Map<String, Object> searchOverHl7(ClinicalRequest asked, OlisQueryForm form, HttpServletRequest request,
            Locale locale) {
        Integer demographicNo = asked.demographicNo();
        OlisHl7QueryProfile profile = parseProfile(form.profile());
        Demographic patient = demographicNo != null ? patients.getDemographicById(demographicNo) : null;
        PcoiConsentCodes.ConsentBasis overrideBasis = form.consentOverride() ? consentBasisOf(form) : null;
        OlisHl7SearchResult result = askOverHl7(asked.user(),
                hl7Query(asked, form, profile, patient, overrideBasis, locale), locale);
        boolean truncated = result.completion() == Completion.SHORTENED;
        boolean stopped = result.completion() == Completion.STOPPED;
        List<OlisNormalizedReport> reports = result.reports().stream()
                .map(report -> report.withOverrideApplied(result.overrideAccepted())).toList();
        List<ConsentWarning> warnings = result.consentWarnings();
        Blocks blocks = Blocks.of(warnings, reports);

        String resultHandle = OlisSearchSessionStore.storeResult(
                request.getSession(false),
                asked.providerNo(),
                demographicNo,
                OlisTransactionLog.Transport.HL7_SOAP,
                reports,
                result.overrideAccepted(),
                truncated || stopped,
                Instant.now());

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("ok", !stopped);
        body.put("transport", "HL7_SOAP");
        body.put("format", "HL7");
        body.put("profile", profile.name());
        body.put("transactionLogId", result.transactionLogId());
        body.put("resultHandle", resultHandle);
        body.put("truncated", truncated);
        body.put("blocked320", blocks.testRequest());
        body.put("blocked920", blocks.patient());
        body.put("consentNotices",
                warnings.stream().map(ConsentWarning::canonicalNotice).filter(notice -> !notice.isEmpty()).toList());
        body.put("consentWarnings", warnings);
        List<String> messages = new ArrayList<>();
        if (truncated) {
            messages.add(LocaleUtils.getMessage(locale, "olis.search.results.shortened"));
        } else if (stopped) {
            body.put("errorCode", result.errorCategory());
            messages.add(reports.isEmpty()
                    ? causeOf(result, locale) : LocaleUtils.getMessage(locale, "olis.search.results.stopped"));
        }
        // A search that stopped has said more already.
        if (!stopped && overrideBasis != null && !result.overrideAccepted()) {
            messages.add(LocaleUtils.getMessage(locale, "olis.search.consent.notApplied"));
        }
        if (!messages.isEmpty()) {
            body.put(MESSAGE, String.join(" ", messages));
        }
        body.put("reports", replies.compose(reports, patient));
        return body;
    }

    private OlisHl7QueryRequest hl7Query(ClinicalRequest asked, OlisQueryForm form, OlisHl7QueryProfile profile,
            Demographic patient, PcoiConsentCodes.ConsentBasis overrideBasis, Locale locale) {
        try {
            return OlisPatientQuery.overHl7(form, profile, asked.user().getLoggedInProvider(), asked.demographicNo(),
                    patient, overrideBasis, locale);
        } catch (OlisValidationException incomplete) {
            if (overrideBasis != null && asked.demographicNo() != null) {
                OlisConsentOverrideCoordinator consent = consents.getObject();
                consent.recordHl7Result(consent.recordHl7InlineOverride(asked.providerNo(), asked.demographicNo(),
                        overrideBasis, form.consentReason()), OlisConsentOverrideLog.Hl7Result.HL7_NOT_SENT, null);
            }
            throw incomplete;
        }
    }

    private OlisHl7SearchResult askOverHl7(LoggedInInfo user, OlisHl7QueryRequest query, Locale locale) {
        try {
            return gateway.getObject().executeHl7ClinicianQuery(user, query);
        } catch (OlisTransportException failed) {
            LOGGER.warn("OLIS query transport error: category={}", failed.getErrorCategory());
            throw new OlisRefusedException(HttpStatus.BAD_GATEWAY, failed.getErrorCategory(),
                    LocaleUtils.getMessage(locale, OlisFailureCause.messageKey(failed.getErrorCategory())));
        }
    }

    /**
     * What the patient has blocked, by a warning of OLIS or in a report.
     *
     * @param patient     everything about the patient (code 920)
     * @param testRequest single requests (code 320)
     */
    private record Blocks(boolean patient, boolean testRequest) {

        private static Blocks of(List<ConsentWarning> warnings, List<OlisNormalizedReport> reports) {
            return new Blocks(
                    names(warnings, PcoiConsentCodes.OLIS_PATIENT_BLOCK_CODE)
                            || reports.stream().anyMatch(report -> report.patient().patientLevelBlocked()),
                    names(warnings, PcoiConsentCodes.OLIS_TEST_REQUEST_BLOCK_CODE)
                            || reports.stream().anyMatch(report ->
                                    !report.patient().patientLevelBlocked() && report.containsBlockedData()));
        }

        private static boolean names(List<ConsentWarning> warnings, String code) {
            return warnings.stream().anyMatch(warning -> code.equals(warning.code()));
        }
    }

    /** What OLIS itself says about a refusal is shown word for word; it can repeat a value of the query. */
    private static String causeOf(OlisHl7SearchResult result, Locale locale) {
        if (!result.refused()) {
            return LocaleUtils.getMessage(locale, OlisFailureCause.messageKey(result.errorCategory()));
        }
        if (result.errors().isEmpty()) {
            return LocaleUtils.getMessage(locale, "olis.search.failure.refusedWithoutReason");
        }
        String reported = result.errors().stream()
                .map(error -> error.text().isEmpty() ? error.code() : error.text() + " (" + error.code() + ")")
                .collect(Collectors.joining("; "));
        return LocaleUtils.getMessage(locale, "olis.search.failure.refused") + " " + reported;
    }

    /** A request that names no basis counts as the consent of the patient. */
    private static PcoiConsentCodes.ConsentBasis consentBasisOf(OlisQueryForm form) {
        String basis = form.consentBasis();
        if (StringUtils.isBlank(basis)) {
            return PcoiConsentCodes.ConsentBasis.PATIENT_EXPRESS;
        }
        return PcoiConsentCodes.ConsentBasis.fromCode(basis)
                .orElseThrow(() -> new OlisValidationException("Unsupported consent basis"));
    }

    /** Only the queries about one patient: the other ones bring results of other people to the chart. */
    private static OlisHl7QueryProfile parseProfile(String raw) {
        return switch (StringUtils.trimToEmpty(raw).toUpperCase(Locale.ROOT)) {
            case "", "Z01" -> OlisHl7QueryProfile.Z01;
            case "Z02" -> OlisHl7QueryProfile.Z02;
            case "Z50" -> OlisHl7QueryProfile.Z50;
            default -> throw new OlisValidationException("Unsupported OLIS HL7 query profile");
        };
    }
}
