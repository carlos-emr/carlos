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
import io.github.carlos_emr.carlos.integration.olis.ingest.OlisInboxIngestionService;
import io.github.carlos_emr.carlos.integration.olis.ingest.OlisObservationTime;
import io.github.carlos_emr.carlos.integration.olis.ingest.OlisPatientIdentity;
import io.github.carlos_emr.carlos.integration.olis.ingest.OlisPatientResolver;
import io.github.carlos_emr.carlos.integration.olis.nomenclature.OlisNomenclatureLoaderService;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.ObservationRecord;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.OrganizationInfo;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.PatientSnapshot;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.PractitionerInfo;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.TestRequestRecord;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

/**
 * Writes the reports of a search in the form that the script of the search page reads. A blocked result without an
 * override goes out without its value and its notes.
 *
 * @since 2026-12-20
 */
@Component
@Lazy
public class OlisReportReplyComposer {

    private final DemographicDao patients;
    private final OlisPatientResolver charts;
    private final OlisInboxIngestionService inbox;
    private final OlisNomenclatureLoaderService codeLists;

    public OlisReportReplyComposer(DemographicDao patients, OlisPatientResolver charts, OlisInboxIngestionService inbox,
            OlisNomenclatureLoaderService codeLists) {
        this.patients = patients;
        this.charts = charts;
        this.inbox = inbox;
        this.codeLists = codeLists;
    }

    /** @param chart the patient of the search, or {@code null} */
    List<Map<String, Object>> compose(List<OlisNormalizedReport> reports, Demographic chart) {
        List<Map<String, Object>> out = new ArrayList<>(reports.size());
        Set<PatientSnapshot> matched = matchedPatients(reports, chart);
        List<OlisNormalizedReport> ofThisPatient = reports.stream()
                .filter(report -> matched.contains(report.patient())).toList();
        List<OlisNormalizedReport> fromLaboratory = ofThisPatient.isEmpty() ? List.of()
                : inbox.findReceivedFromLaboratory(ofThisPatient, chart.getDemographicNo());
        for (OlisNormalizedReport report : reports) {
            out.add(toReportDto(report, matched.contains(report.patient()),
                    fromLaboratory.stream().anyMatch(known -> known == report)));
        }
        return out;
    }

    private Map<String, Object> toReportDto(OlisNormalizedReport r, boolean matched, boolean receivedFromLaboratory) {
        Map<String, Object> dto = new LinkedHashMap<>();
        dto.put("receivedFromLaboratory", receivedFromLaboratory);
        dto.put("placerGroupNumber", r.placerGroupNumber());
        dto.put("fillerOrderNumber", r.fillerOrderNumber());
        dto.put("accessionNumber", r.accessionNumber());
        dto.put("reportStatus", r.reportStatus().name());
        dto.put("issuedTimestamp", OlisObservationTime.storedText(r.issuedTimestamp()));
        dto.put("patient", toPatientDto(r.patient(), matched));
        dto.put("orderingProvider", nameOf(r.orderingProvider()));
        dto.put("attendingProvider", nameOf(r.attendingProvider()));
        dto.put("admittingProvider", nameOf(r.admittingProvider()));
        dto.put("copiedToProviders", r.copiedToProviders().stream().map(PractitionerInfo::formattedName).toList());
        dto.put("overrideApplied", r.overrideApplied());
        dto.put("containsBlockedData", r.containsBlockedData());
        dto.put("reportingLab", r.reportingLab() == null ? null : toLabDto(r.reportingLab()));
        dto.put("reportNotes", r.patient().patientLevelBlocked() && !r.overrideApplied()
                ? List.of() : r.patient().patientNotes());
        dto.put("testRequests", r.testRequests().stream().map(request -> toRequestDto(request, r)).toList());
        dto.put("consentWarnings", r.consentWarnings());
        return dto;
    }

    private static Map<String, Object> toLabDto(OrganizationInfo lab) {
        Map<String, Object> dto = new LinkedHashMap<>();
        dto.put("identifier", lab.identifier());
        dto.put("name", lab.displayLabel());
        return dto;
    }

    private Map<String, Object> toRequestDto(TestRequestRecord request, OlisNormalizedReport report) {
        boolean blocked = request.testRequestBlocked() || report.patient().patientLevelBlocked();
        Map<String, Object> dto = new LinkedHashMap<>();
        dto.put("requestCode", request.requestCode());
        dto.put("requestName", request.parentResult() == null ? request.requestName() : request.heading());
        dto.put("specimenCollectedAt", OlisObservationTime.storedText(request.specimenCollectedAt()));
        dto.put("specimenReceivedAt", OlisObservationTime.storedText(request.specimenReceivedAt()));
        dto.put("specimenType", request.specimenType());
        dto.put("resultStatus", request.resultStatus());
        // OLIS does not send the discipline; its code list, which the clinic uploads, has one for each request.
        dto.put("discipline", codeLists.findRequestCategoryByCode(request.requestCode()).orElse(report.discipline()));
        dto.put("testRequestBlocked", request.testRequestBlocked());
        dto.put("requestNotes", blocked && !report.overrideApplied() ? List.of() : request.displayNotes());
        dto.put("observations", toObservationDtos(request.observations(), blocked, report.overrideApplied()));
        return dto;
    }

    /** Only mark a match when the chart that would receive the import also permits it. */
    private Set<PatientSnapshot> matchedPatients(List<OlisNormalizedReport> reports, Demographic chart) {
        if (chart == null || reports.isEmpty()) return Set.of();
        int open = chart.getDemographicNo();
        int remaining = charts.remainingChart(open);
        Demographic destination = remaining == open ? chart : patients.getDemographicById(remaining);
        if (destination == null) return Set.of();
        Predicate<PatientSnapshot> conflicts = charts.conflictsWithCardHistory(open);
        return reports.stream().map(OlisNormalizedReport::patient)
                .filter(patient -> OlisPatientIdentity.compare(chart, patient).matched())
                .filter(patient -> remaining == open
                        || !OlisPatientIdentity.compare(destination, patient).namesAnotherPatient())
                .filter(conflicts.negate()).collect(Collectors.toSet());
    }

    private static Map<String, Object> toPatientDto(PatientSnapshot reported, boolean matched) {
        Map<String, Object> dto = new LinkedHashMap<>();
        dto.put("name", reported.formattedFullName());
        dto.put("birthDate", reported.dob());
        dto.put("sex", reported.sex());
        dto.put("hin", reported.hin());
        dto.put("matched", matched);
        return dto;
    }

    private static String nameOf(PractitionerInfo practitioner) {
        return practitioner == null ? "" : practitioner.formattedName();
    }

    private static List<Map<String, Object>> toObservationDtos(List<ObservationRecord> observations,
            boolean parentBlocked, boolean reportOverride) {
        return observations.stream().map(observation -> toObservationDto(observation,
                parentBlocked || observation.blocked(), reportOverride || observation.sensitiveOverride())).toList();
    }

    private static Map<String, Object> toObservationDto(ObservationRecord obs, boolean blocked, boolean override) {
        boolean redacted = blocked && !override;
        Map<String, Object> dto = new LinkedHashMap<>();
        dto.put("observationCode", obs.observationCode());
        dto.put("observationName", obs.observationName());
        dto.put("subId", obs.subId());
        dto.put("valueType", obs.valueType());
        dto.put("value", redacted ? OlisNormalizedReport.BLOCKED_RESULT_PLACEHOLDER : shownValue(obs));
        dto.put("units", redacted ? "" : obs.units());
        dto.put("referenceRange", redacted ? "" : obs.referenceRange());
        dto.put("abnormalFlag", redacted ? "" : obs.abnormalFlag());
        dto.put("severity", severityOf(obs, redacted));
        dto.put("resultStatus", obs.resultStatus());
        dto.put("blocked", blocked);
        dto.put("sensitiveOverride", override);
        dto.put("observationNotes", redacted ? List.of() : obs.observationNotes());
        dto.put("childObservations", toObservationDtos(obs.childObservations(), blocked, override));
        return dto;
    }

    private static String shownValue(ObservationRecord observation) {
        return "ED".equalsIgnoreCase(observation.valueType())
                ? "[Embedded Document — import or print PDF to view]" : observation.value();
    }

    private static String severityOf(ObservationRecord observation, boolean redacted) {
        if (redacted || observation.isCancelled()) {
            return "NORMAL";
        }
        if (observation.isCritical()) {
            return "CRITICAL";
        }
        return observation.isAbnormal() ? "ABNORMAL" : "NORMAL";
    }
}
