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
package io.github.carlos_emr.carlos.integration.olis.ingest;

import io.github.carlos_emr.carlos.commn.dao.MeasurementMapDao;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.MeasurementMap;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.ObservationRecord;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.ReportStatus;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.TestRequestRecord;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport;
import io.github.carlos_emr.carlos.integration.pcoi.PcoiConsentCodes;
import io.github.carlos_emr.carlos.lab.ca.all.FiledMeasurementDto;
import io.github.carlos_emr.carlos.lab.ca.all.LabMeasurementFilingDto.OlisCopy;
import io.github.carlos_emr.carlos.lab.ca.all.LabMeasurementFilingDto.ReportedResult;
import io.github.carlos_emr.carlos.lab.ca.all.LabMeasurementFilingDto;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.OlisHl7DisplayHandler;
import io.github.carlos_emr.carlos.lab.ca.all.util.ReferenceRange;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.apache.logging.log4j.Logger;

/**
 * Which results of an OLIS report become chart measurements, and which older values they replace.
 *
 * <p>One set of rules for every way an OLIS report is filed: at its import, when a stored unmatched
 * report is matched to a chart by hand, and when an interrupted filing is repeated. Nothing is
 * stored here; {@code LabMeasurementFilingService} files what this returns.</p>
 *
 * @since 2026-12-24
 */
public final class OlisReportMeasurements {

    private static final Logger LOGGER = MiscUtils.getLogger();

    /** The clinic's rule for what a result is filed as ({@code HL7_LAB_MEASUREMENT_FILTER}). */
    @FunctionalInterface
    public interface ResultFilter {

        /**
         * @param result String the result as the report states it
         * @param labNo  String lab number, for the log only
         * @param obr    int test request index, for the log only
         * @param obx    int result index, for the log only
         * @return String the value to file, or {@code null} to leave the result in the report only
         */
        String measurementValue(String result, String labNo, int obr, int obx);
    }

    private OlisReportMeasurements() {
    }

    /**
     * Reads the filing of one stored OLIS report for the chart it belongs to.
     *
     * @param report       OlisNormalizedReport the report
     * @param handler      OlisHl7DisplayHandler the same report as it is stored
     * @param labNo        String the lab number it is stored under
     * @param demographicNo int the chart
     * @param accession    String the stored accession number, which locks the version chain
     * @param fillerOrder  String the stored filler order number, which locks the version chain
     * @param filedAt      Date the filing time, stored as the measurements' creation time
     * @param measurementMap MeasurementMapDao the LOINC to flowsheet mapping
     * @param filter       ResultFilter the clinic's result filter
     * @return LabMeasurementFilingDto what to file, and which results this copy of the report contains
     */
    public static LabMeasurementFilingDto filing(
            OlisNormalizedReport report,
            OlisHl7DisplayHandler handler,
            String labNo,
            int demographicNo,
            String accession,
            String fillerOrder,
            Date filedAt,
            MeasurementMapDao measurementMap,
            ResultFilter filter) {

        List<FiledMeasurementDto> filed = new ArrayList<>();
        Set<ReportedResult> released = new LinkedHashSet<>();
        // A withdrawal replaces all earlier readings, even when the individual requests still say final.
        boolean withdrawn = report.reportStatus() == ReportStatus.CANCELLED;
        boolean withheld = !withdrawn && saysResultsAreWithheld(report);
        List<TestRequestRecord> requests = withdrawn ? List.of() : report.testRequests();
        for (int obr = 0; obr < requests.size(); obr++) {
            TestRequestRecord request = requests.get(obr);
            List<ObservationRecord> results = new ArrayList<>();
            flatten(request.observations(), results);
            for (int obx = 0; obx < results.size(); obx++) {
                ObservationRecord result = results.get(obx);
                if (isBlocked(report, request, result)) {
                    withheld = true;
                    continue;
                }
                ObservedAt observed = observedAt(report, request, result);
                if (observed != null) {
                    released.add(new ReportedResult(result.observationCode(), observed.time().toInstant()));
                }
                if (!isReading(request, result)) {
                    continue;
                }
                String value = filter.measurementValue(withoutBreakMarkers(result.value()), labNo, obr, obx);
                if (value == null || value.isBlank()) {
                    continue;
                }
                if (observed == null) {
                    // Filed as observed at its import, an old value would be read as the newest one.
                    LOGGER.warn("No readable collection time or report date for OLIS lab {}, OBX {}-{}; "
                            + "the result is not filed as a measurement", LogSafe.sanitize(labNo), obr, obx);
                    continue;
                }
                filed.add(measurement(report, handler, request, result, labNo, demographicNo, value, observed,
                        filedAt, measurementMap, obr, obx));
            }
        }
        return new LabMeasurementFilingDto(labNo, demographicNo > 0 ? demographicNo : null, false, false, false, false,
                accession, fillerOrder, filed, new OlisCopy(withheld, released));
    }

    /** A result that consent keeps from this clinic: the report holds a notice in place of its value. */
    private static boolean isBlocked(OlisNormalizedReport report, TestRequestRecord request, ObservationRecord result) {
        boolean marked = result.blocked() || request.testRequestBlocked() || report.patient().patientLevelBlocked();
        boolean overridden = result.sensitiveOverride() || report.overrideApplied();
        return (marked && !overridden) || OlisNormalizedReport.BLOCKED_RESULT_PLACEHOLDER.equals(result.value());
    }

    /**
     * Whether OLIS says that it withheld something from this copy (warning 320 or 920). A stored
     * report carries the same warnings as notes of its patient.
     */
    private static boolean saysResultsAreWithheld(OlisNormalizedReport report) {
        for (String code : List.of(PcoiConsentCodes.OLIS_TEST_REQUEST_BLOCK_CODE, PcoiConsentCodes.OLIS_PATIENT_BLOCK_CODE)) {
            if (report.consentWarnings().stream().anyMatch(warning -> code.equals(warning.code()))
                    || report.patient().patientNotes().stream().anyMatch(note -> note.startsWith("[OLIS " + code + "]"))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Whether the laboratory stands behind the value as a reading of this patient. OLIS keeps the
     * original value of an invalidated result and marks it W; X and N say that there is no result, and
     * Z marks information sent with the order. All of them stay readable in the report.
     */
    private static boolean isReading(TestRequestRecord request, ObservationRecord result) {
        String status = result.resultStatus().toUpperCase(Locale.ROOT);
        String value = result.value();
        return !isWithdrawn(status) && !"N".equals(status) && !"Z".equals(status) && !"DNS".equals(status)
                && !isWithdrawn(request.resultStatus().toUpperCase(Locale.ROOT))
                && !"ED".equals(result.valueType())
                && !value.isEmpty() && !"DNR".equals(value.toUpperCase(Locale.ROOT));
    }

    private static boolean isWithdrawn(String status) {
        return "W".equals(status) || "X".equals(status) || "D".equals(status);
    }

    private record ObservedAt(Date time, String text) {
    }

    /** When the specimen was collected, or else the day the report itself carries; {@code null} when neither is readable. */
    private static ObservedAt observedAt(OlisNormalizedReport report, TestRequestRecord request, ObservationRecord result) {
        for (String stated : List.of(result.observationTimestamp(), request.specimenCollectedAt(), report.issuedTimestamp())) {
            Date time = OlisObservationTime.read(stated);
            if (time != null) {
                return new ObservedAt(time, OlisObservationTime.storedText(stated));
            }
        }
        return null;
    }

    private static FiledMeasurementDto measurement(
            OlisNormalizedReport report, OlisHl7DisplayHandler handler, TestRequestRecord request, ObservationRecord result,
            String labNo, int demographicNo, String value, ObservedAt observed, Date filedAt,
            MeasurementMapDao measurementMap, int obr, int obx) {
        String identifier = result.observationCode();
        String comments = truncate(withoutBreakMarkers(String.join("\n", result.observationNotes())),
                Measurement.COMMENTS_MAX_LENGTH);
        String[] flowsheet = flowsheetTarget(identifier, measurementMap);

        Measurement measurement = new Measurement();
        measurement.setType(flowsheet[0]);
        measurement.setMeasuringInstruction(flowsheet[1]);
        measurement.setDemographicId(demographicNo);
        measurement.setProviderNo("0");
        measurement.setDataField(value);
        measurement.setDateObserved(observed.time());
        measurement.setCreateDate(filedAt);
        measurement.setAppointmentNo(0);
        measurement.setComments(comments);

        Map<String, String> extensions = new LinkedHashMap<>();
        extensions.put("lab_no", labNo);
        extensions.put("identifier", identifier);
        extensions.put("name", result.observationName().isEmpty() ? identifier : result.observationName());
        putIfStated(extensions, "comments", comments);
        extensions.put("abnormal", MessageHandler.measurementFlag(handler, obr, obx, result.abnormalFlag()));
        putIfStated(extensions, "abnormal_source", result.abnormalFlag());
        putIfStated(extensions, "olis_status", result.resultStatus());
        extensions.put("other_id", obr + "-" + obx);
        putIfStated(extensions, "labname", !handler.getPatientLocation().isBlank() ? handler.getPatientLocation().trim()
                : report.reportingLab() == null ? "" : report.reportingLab().displayLabel());
        putIfStated(extensions, "accession", handler.getAccessionNum());
        extensions.put("datetime", observed.text());
        putIfStated(extensions, "request_datetime", OlisObservationTime.storedText(request.specimenCollectedAt()));
        putIfStated(extensions, "unit", result.units());
        String[] range = ReferenceRange.split(result.referenceRange());
        putIfStated(extensions, "range", range[0]);
        putIfStated(extensions, "minimum", range[1]);
        putIfStated(extensions, "maximum", range[2]);
        if (result.sensitiveOverride() || report.overrideApplied()) {
            extensions.put("sensitive_override", "true");
        }
        return new FiledMeasurementDto(measurement, extensions);
    }

    /** The flowsheet type and measuring instruction a LOINC code is mapped to; both blank when it has none. */
    private static String[] flowsheetTarget(String identifier, MeasurementMapDao measurementMap) {
        String[] target = {"", ""};
        if (identifier.isEmpty()) {
            return target;
        }
        List<Object[]> mapped = measurementMap.findOntarioFlowsheet(identifier, null, true);
        if (mapped != null && !mapped.isEmpty() && mapped.get(0).length >= 2) {
            target[0] = mapped.get(0)[0] == null ? "" : mapped.get(0)[0].toString();
            target[1] = mapped.get(0)[1] == null ? "" : mapped.get(0)[1].toString();
            return target;
        }
        List<Object[]> fallback = measurementMap.findMeasurements("FLOWSHEET", identifier, "%");
        if (fallback != null && !fallback.isEmpty() && fallback.get(0).length >= 3) {
            if (fallback.get(0)[1] instanceof MeasurementMap map && map.getIdentCode() != null) {
                target[0] = map.getIdentCode();
            }
            if (fallback.get(0)[2] instanceof MeasurementType type && type.getMeasuringInstruction() != null) {
                target[1] = type.getMeasuringInstruction();
            }
        }
        return target;
    }

    private static void flatten(List<ObservationRecord> source, List<ObservationRecord> target) {
        for (ObservationRecord result : source) {
            target.add(result);
            flatten(result.childObservations(), target);
        }
    }

    private static void putIfStated(Map<String, String> extensions, String key, String value) {
        if (value != null && !value.isEmpty()) {
            extensions.put(key, value);
        }
    }

    private static String withoutBreakMarkers(String text) {
        return text.replaceAll("(?i)<br\\s*/?>", " ");
    }

    private static String truncate(String text, int maxCodePoints) {
        return text.codePointCount(0, text.length()) <= maxCodePoints ? text
                : text.substring(0, text.offsetByCodePoints(0, maxCodePoints));
    }
}
