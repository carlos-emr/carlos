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
import io.github.carlos_emr.carlos.integration.olis.consent.OlisConsentOverrideCoordinator;
import io.github.carlos_emr.carlos.integration.olis.ingest.OlisInboxIngestionService;
import io.github.carlos_emr.carlos.integration.olis.ingest.OlisIngestionResult;
import io.github.carlos_emr.carlos.integration.olis.ingest.OlisPatientIdentity;
import io.github.carlos_emr.carlos.integration.olis.ingest.OlisPatientIdentity.Element;
import io.github.carlos_emr.carlos.integration.olis.ingest.OlisPatientResolver;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.PatientSnapshot;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisParseException;
import io.github.carlos_emr.carlos.integration.olis.web.OlisRequestResolver.ClinicalRequest;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import jakarta.servlet.http.HttpSession;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Lazy;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * Stores the results of a search, which CARLOS keeps for the session, in the chart of the patient and the inbox of the
 * clinician. When the chart was merged into another one, they go into the chart that remains. A result that names
 * another patient than the chart is left out. One that the chart cannot confirm waits for the confirmation of the
 * user, which is recorded. Results that needed a consent override are only stored while the override is in force.
 *
 * <p>Each report is stored and audited by itself: a later one can still fail, and what is stored by then stays.</p>
 *
 * @since 2026-12-20
 */
@Service
@Lazy
public class OlisResultImportService {

    private final OlisRequestResolver requests;
    private final DemographicDao patients;
    private final OlisPatientResolver charts;
    private final OlisInboxIngestionService inbox;
    // Needs the key of the ONE ID store, so it is created with the first request that uses it.
    private final ObjectProvider<OlisConsentOverrideCoordinator> consents;

    public OlisResultImportService(OlisRequestResolver requests, DemographicDao patients, OlisPatientResolver charts,
            OlisInboxIngestionService inbox, ObjectProvider<OlisConsentOverrideCoordinator> consents) {
        this.requests = requests;
        this.patients = patients;
        this.charts = charts;
        this.inbox = inbox;
        this.consents = consents;
    }

    /**
     * Stores the results.
     *
     * @return what became of each report, for the script of the search page
     * @throws SecurityException    if the user has no right to the chart that remains after a merge
     * @throws OlisRefusedException if nothing, or not everything, could be stored
     */
    Map<String, Object> store(ClinicalRequest asked, OlisResultImportForm form, HttpSession session, Locale locale) {
        Integer remainingChart = requireRemainingChart(asked, locale);
        var stored = OlisSearchSessionStore.lookupResult(
                session, form.resultHandle(), asked.providerNo(), asked.demographicNo(), Instant.now())
                .orElseThrow(() -> new OlisRefusedException(HttpStatus.BAD_REQUEST, "INVALID_RESULT_HANDLE",
                        "Search result session expired or invalid; please re-run the OLIS query."));
        boolean overridden = form.overrideApplied() || stored.overrideVerified();
        if (overridden && !consents.getObject().hasVerifiedActiveOverride(
                asked.providerNo(), asked.demographicNo(), stored.transport())) {
            log(asked, LogConst.REFUSED, null, asked.demographicNo(), "import: no verified consent override");
            throw new OlisRefusedException(HttpStatus.FORBIDDEN, "CONSENT_OVERRIDE_NOT_VERIFIED",
                    "An active audited server-side consent override is required.");
        }
        // Without a chart the ingestion service looks for the patient's chart itself.
        Chart chart = asked.demographicNo() == null ? null : chart(asked, remainingChart, locale);
        List<Found> found = stored.reports().stream()
                .filter(report -> chart == null || chart.takes(report.patient()))
                .map(report -> new Found(report, chart == null ? Set.of() : chart.open(report.patient()))).toList();
        requireConfirmation(found, form, locale);
        int otherPatients = stored.reports().size() - found.size();
        if (otherPatients > 0) {
            log(asked, LogConst.REFUSED, null, asked.demographicNo(),
                    "import: " + otherPatients + " of " + stored.reports().size() + " reports name another patient");
            if (found.isEmpty()) {
                throw new OlisRefusedException(HttpStatus.CONFLICT, "OTHER_PATIENT",
                        LocaleUtils.getMessage(locale, "olis.search.import.otherPatient"));
            }
        }
        return Map.of("ok", true, "imported", ingest(asked, remainingChart, found, overridden, locale),
                "otherPatients", otherPatients, "mergedInto", chart != null && chart.merged() ? remainingChart : 0);
    }

    /**
     * The chart that remains after a merge: the results go there, and the user needs the right to it.
     *
     * @return {@code null} for a search without a patient
     */
    private Integer requireRemainingChart(ClinicalRequest asked, Locale locale) {
        Integer demographicNo = asked.demographicNo();
        if (demographicNo == null) {
            return null;
        }
        // A lab routed to a number without a chart can be opened by nobody and is listed as matched.
        if (!patients.clientExists(demographicNo)) {
            throw missingChart(asked, demographicNo, locale);
        }
        int remaining = charts.remainingChart(demographicNo);
        if (remaining != demographicNo) {
            requests.requireAccess(asked.user(), "w", remaining);
        }
        return remaining;
    }

    private Chart chart(ClinicalRequest asked, Integer remainingChart, Locale locale) {
        Integer demographicNo = asked.demographicNo();
        boolean merged = !remainingChart.equals(demographicNo);
        Demographic searched = patients.getDemographicById(demographicNo);
        Demographic destination = merged ? patients.getDemographicById(remainingChart) : searched;
        if (merged && destination == null) {
            throw missingChart(asked, remainingChart, locale);
        }
        return new Chart(searched, merged, destination, charts.conflictsWithCardHistory(demographicNo));
    }

    /**
     * The patient of the search.
     *
     * @param merged      whether the chart was merged into another one
     * @param destination the chart that remains after a merge, or the same one
     * @param conflicts   whether a health card in the history of the chart belongs to somebody else
     */
    private record Chart(Demographic searched, boolean merged, Demographic destination,
            Predicate<PatientSnapshot> conflicts) {

        /** Whether a report can be about this patient. */
        boolean takes(PatientSnapshot reported) {
            return !OlisPatientIdentity.compare(searched, reported).namesAnotherPatient()
                    && (!merged || !OlisPatientIdentity.compare(destination, reported).namesAnotherPatient())
                    && !conflicts.test(reported);
        }

        /** What of the identity the report leaves open. */
        Set<Element> open(PatientSnapshot reported) {
            return OlisPatientIdentity.compare(searched, reported).open();
        }
    }

    /** A report to store, with what the user has to confirm about its patient. */
    private record Found(OlisNormalizedReport report, Set<Element> open) {
    }

    private static void requireConfirmation(List<Found> found, OlisResultImportForm form, Locale locale) {
        String details = found.stream().map(Found::open).flatMap(Set::stream).distinct().sorted()
                .map(element -> LocaleUtils.getMessage(locale, "olis.patient.element." + element))
                .collect(Collectors.joining(", "));
        if (!details.isEmpty() && !form.patientConfirmed()) {
            throw new OlisRefusedException(HttpStatus.CONFLICT, "PATIENT_NOT_CONFIRMED",
                    LocaleUtils.getMessage(locale, "olis.search.import.confirmPatient").replace("{0}", details));
        }
    }

    private List<Map<String, Object>> ingest(ClinicalRequest asked, Integer remainingChart, List<Found> found,
            boolean overridden, Locale locale) {
        Integer demographicNo = asked.demographicNo();
        String providerNo = asked.providerNo();
        List<Map<String, Object>> items = new ArrayList<>(found.size());
        try {
            for (Found one : found) {
                OlisNormalizedReport report = one.report().withOverrideApplied(overridden);
                OlisIngestionResult result = demographicNo == null
                        ? inbox.ingestNormalizedReport(report, null, providerNo, providerNo)
                        : inbox.importIntoChart(report, demographicNo, remainingChart, providerNo);
                String confirmed = one.open().isEmpty() ? "" : ", patient confirmed by the user: "
                        + one.open().stream().map(Element::name).collect(Collectors.joining(", "));
                log(asked, LogConst.IMPORT, result.labNumber(), result.matchedDemographicNo(),
                        result.status().name() + confirmed);
                items.add(describe(result));
            }
            return items;
        } catch (OlisInboxIngestionService.ChartChangedException _) {
            log(asked, LogConst.REFUSED, null, demographicNo, "import: chart or health card changed");
            throw new OlisRefusedException(HttpStatus.CONFLICT, "CHART_CHANGED",
                    LocaleUtils.getMessage(locale, "olis.search.import.unknown"));
        } catch (OlisParseException invalid) {
            throw new OlisRefusedException(HttpStatus.BAD_REQUEST, invalid.getErrorCode(),
                    "OLIS payload could not be parsed.");
        }
    }

    private static Map<String, Object> describe(OlisIngestionResult result) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("status", result.status().name());
        item.put("labNumber", result.labNumber());
        item.put("attachmentKey",
                result.labAttachmentReference() != null ? result.labAttachmentReference().key() : null);
        item.put("matchedDemographicNo", result.matchedDemographicNo());
        item.put("measurementsFiled", result.measurementsFiled());
        item.put("reopened", result.reopenedForAmendmentOrCancellation());
        return item;
    }

    private static OlisRefusedException missingChart(ClinicalRequest asked, Integer demographicNo, Locale locale) {
        log(asked, LogConst.REFUSED, null, null, "import: no chart " + demographicNo);
        return new OlisRefusedException(HttpStatus.BAD_REQUEST, "CHART_NOT_FOUND",
                LocaleUtils.getMessage(locale, "olis.search.import.noChart"));
    }

    private static void log(ClinicalRequest asked, String action, Integer labNumber, Integer demographicNo,
            String what) {
        LogAction.addLog(asked.user(), action, LogConst.CON_OLIS, Objects.toString(labNumber, null),
                Objects.toString(demographicNo, null), what);
    }
}
