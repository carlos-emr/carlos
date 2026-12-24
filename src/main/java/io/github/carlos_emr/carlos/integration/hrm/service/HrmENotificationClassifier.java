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
package io.github.carlos_emr.carlos.integration.hrm.service;

import io.github.carlos_emr.carlos.hospitalReportManager.HRMReport;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentSubClass;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Classifies Ontario Health eNotification reports delivered over the OntarioMD HRM v4.3
 * pipeline ({@code Hospital ADT -> Ontario Health CHRIS -> HRM -> Clinician EMR}).
 *
 * <p>Extracts structured clinical event metadata (event type such as Admission, Discharge,
 * ED Visit, Transfer, or Cancelled ADT Event; sending hospital; event timestamp; and patient
 * chart link status) for display badges, inbox filtering, and category mapping without
 * misclassifying routine clinical documents such as standard discharge summaries or consult notes.</p>
 *
 * @since 2026-12-20
 */
public final class HrmENotificationClassifier {

    /**
     * Normalized Ontario Health eNotification ADT event classification.
     */
    public enum EventType {
        NONE(""),
        ADMISSION("Hospital Admission"),
        DISCHARGE("Hospital Discharge"),
        ED_VISIT("Emergency Department Visit"),
        TRANSFER("Hospital Transfer"),
        CANCELLED_EVENT("Cancelled ADT Event"),
        OTHER_ENOTIFICATION("eNotification");

        private final String displayLabel;

        EventType(String displayLabel) {
            this.displayLabel = displayLabel;
        }

        /**
         * Returns the human-readable clinical label for this event type.
         *
         * @return String label (empty for {@link #NONE})
         */
        public String getDisplayLabel() {
            return displayLabel;
        }
    }

    /**
     * Immutable eNotification metadata surfaced in DataTables JSON and report display views.
     *
     * @param eNotification   boolean {@code true} when the report is an Ontario Health eNotification
     * @param eventType       EventType normalized ADT event category
     * @param eventTypeLabel  String human-readable event label (empty when not an eNotification)
     * @param sendingHospital String sending facility / hospital identifier
     * @param eventTimestamp  Date optional clinical event timestamp (defensively copied)
     * @param patientLinked   boolean whether the report is currently linked to a patient chart
     */
    public record HrmENotificationMetadata(
            boolean eNotification,
            EventType eventType,
            String eventTypeLabel,
            String sendingHospital,
            Date eventTimestamp,
            boolean patientLinked) {

        public HrmENotificationMetadata {
            eventType = eventType == null ? EventType.NONE : eventType;
            eventTypeLabel = eventTypeLabel == null ? "" : eventTypeLabel;
            sendingHospital = sendingHospital == null ? "" : sendingHospital;
            eventTimestamp = eventTimestamp == null ? null : new Date(eventTimestamp.getTime());
        }

        /**
         * Returns a defensive copy of the event timestamp, or {@code null}.
         *
         * @return Date event timestamp or {@code null}
         */
        @Override
        public Date eventTimestamp() {
            return eventTimestamp == null ? null : new Date(eventTimestamp.getTime());
        }

        /**
         * Convenience factory for non-eNotification clinical reports.
         *
         * @param sendingHospital String sending facility
         * @param eventTimestamp  Date optional event timestamp
         * @param patientLinked   boolean chart link status
         * @return HrmENotificationMetadata non-eNotification metadata
         */
        public static HrmENotificationMetadata notAnENotification(
                String sendingHospital, Date eventTimestamp, boolean patientLinked) {
            return new HrmENotificationMetadata(
                    false, EventType.NONE, "", sendingHospital, eventTimestamp, patientLinked);
        }
    }

    private static final Pattern ENOTIF_MARKER = Pattern.compile(
            "(?i)(?:\\be[-\\s]?notif(?:ication)?s?\\b|\\badt(?:\\^|\\s|_|-)a(?:0[1-48]|1[1-3])\\b"
                    + "|\\badt\\s+event\\b|\\badmission\\s+notification\\b|\\bdischarge\\s+notification\\b"
                    + "|\\bed\\s+(?:visit|registration|discharge)\\s+notification\\b"
                    + "|\\bemergency\\s+(?:department\\s+)?visit\\s+notification\\b"
                    + "|\\btransfer\\s+notification\\b|\\bhospital\\s+admission\\s+alert\\b"
                    + "|\\bhospital\\s+discharge\\s+alert\\b)");

    private static final Pattern CHRIS_FACILITY_PATTERN = Pattern.compile("(?i)\\bchris\\b");

    private static final Pattern CANCEL_ADT_PATTERN = Pattern.compile(
            "(?i)(?:\\badt(?:\\^|\\s|_|-)?a1[123]\\b|\\bcancel(?:led|lation)?\\s+(?:admit|admission|discharge|visit|transfer)\\b)");

    private static final Pattern ED_VISIT_PATTERN = Pattern.compile(
            "(?i)(?:\\badt(?:\\^|\\s|_|-)?a04\\b|\\bed\\s+(?:visit|registration|discharge|departure|encounter)\\b"
                    + "|\\bemergency\\s+(?:department\\s+|room\\s+)?(?:visit|registration|discharge|arrival)\\b"
                    + "|\\ber\\s+visit\\b)");

    private static final Pattern TRANSFER_PATTERN = Pattern.compile(
            "(?i)(?:\\badt(?:\\^|\\s|_|-)?a02\\b|\\btransfer\\b)");

    private static final Pattern DISCHARGE_PATTERN = Pattern.compile(
            "(?i)(?:\\badt(?:\\^|\\s|_|-)?a03\\b|\\bdischarge\\b|\\bdischarged\\b)");

    private static final Pattern ADMISSION_PATTERN = Pattern.compile(
            "(?i)(?:\\badt(?:\\^|\\s|_|-)?a01\\b|\\badmit(?:ted)?\\b|\\badmission\\b)");

    private HrmENotificationClassifier() {
    }

    /**
     * Classifies an unmarshalled {@link HRMReport} for Ontario Health eNotification metadata.
     *
     * @param report        HRMReport parsed HRM report (may be {@code null})
     * @param patientLinked boolean whether the report is linked to a patient chart
     * @return HrmENotificationMetadata immutable classification result
     */
    public static HrmENotificationMetadata classify(HRMReport report, boolean patientLinked) {
        return classify(null, report, patientLinked);
    }

    /**
     * Classifies a persisted {@link HRMDocument} metadata row for eNotification attributes.
     *
     * @param document      HRMDocument stored metadata entity (may be {@code null})
     * @param patientLinked boolean whether the report is linked to a patient chart
     * @return HrmENotificationMetadata immutable classification result
     */
    public static HrmENotificationMetadata classify(HRMDocument document, boolean patientLinked) {
        return classify(document, null, patientLinked);
    }

    /**
     * Classifies an HRM report using both persisted metadata and parsed XML payload when available.
     *
     * @param document      HRMDocument optional stored metadata entity
     * @param report        HRMReport optional parsed XML report
     * @param patientLinked boolean whether the report is linked to a patient chart
     * @return HrmENotificationMetadata immutable classification result
     */
    public static HrmENotificationMetadata classify(
            HRMDocument document, HRMReport report, boolean patientLinked) {
        String reportClass = firstNonBlank(
                report == null ? null : report.getFirstReportClass(),
                document == null ? null : document.getClassName(),
                document == null ? null : document.getReportType());
        String subClass = firstNonBlank(
                report == null ? null : report.getFirstReportSubClass(),
                document == null ? null : document.getSubClassName());
        String description = document == null ? "" : safe(document.getDescription());
        String sendingFacility = firstNonBlank(
                report == null ? null : report.getSendingFacilityId(),
                document == null ? null : document.getSourceFacility());

        List<String> hints = new ArrayList<>();
        if (report != null) {
            for (HRMReport.AccompanyingObservation obs : report.getAccompanyingObservations()) {
                if (obs != null) {
                    addIfNonBlank(hints, obs.subClass());
                    addIfNonBlank(hints, obs.mnemonic());
                    addIfNonBlank(hints, obs.description());
                }
            }
        }
        if (document != null) {
            Set<HRMDocumentSubClass> persistedSubs = document.getAccompanyingSubClasses();
            if (persistedSubs != null) {
                for (HRMDocumentSubClass sc : persistedSubs) {
                    if (sc != null) {
                        addIfNonBlank(hints, sc.getSubClass());
                        addIfNonBlank(hints, sc.getSubClassMnemonic());
                        addIfNonBlank(hints, sc.getSubClassDescription());
                    }
                }
            }
        }

        Date eventTimestamp = resolveEventDate(document, report);
        return classifyFields(
                reportClass, subClass, description, sendingFacility, hints, eventTimestamp, patientLinked);
    }

    /**
     * Evaluates structured HRM header fields to determine whether a report is an Ontario Health
     * eNotification and resolves its normalized ADT event type.
     *
     * @param reportClass      String clinical report class
     * @param subClass         String report subclass
     * @param description      String optional clinician/system description
     * @param sendingFacility  String sending facility or CHRIS identifier
     * @param observationHints List of optional OBR/subclass descriptions and mnemonics
     * @param eventTimestamp   Date optional clinical event timestamp
     * @param patientLinked    boolean patient chart link flag
     * @return HrmENotificationMetadata immutable classification result
     */
    public static HrmENotificationMetadata classifyFields(
            String reportClass,
            String subClass,
            String description,
            String sendingFacility,
            List<String> observationHints,
            Date eventTimestamp,
            boolean patientLinked) {
        StringBuilder corpus = new StringBuilder();
        appendToken(corpus, reportClass);
        appendToken(corpus, subClass);
        appendToken(corpus, description);
        appendToken(corpus, sendingFacility);
        if (observationHints != null) {
            for (String hint : observationHints) {
                appendToken(corpus, hint);
            }
        }

        String combined = corpus.toString();
        String hospital = safe(sendingFacility);
        boolean chrisFacility = !hospital.isBlank() && CHRIS_FACILITY_PATTERN.matcher(hospital).find();
        if (combined.isBlank() || (!chrisFacility && !ENOTIF_MARKER.matcher(combined).find())) {
            return HrmENotificationMetadata.notAnENotification(hospital, eventTimestamp, patientLinked);
        }

        EventType eventType = resolveEventType(combined);
        return new HrmENotificationMetadata(
                true,
                eventType,
                eventType.getDisplayLabel(),
                hospital,
                eventTimestamp,
                patientLinked);
    }

    /**
     * Convenience predicate indicating whether a report is an Ontario Health eNotification.
     *
     * @param document HRMDocument optional persisted metadata
     * @param report   HRMReport optional parsed XML payload
     * @return boolean {@code true} when classified as an eNotification
     */
    public static boolean isENotification(HRMDocument document, HRMReport report) {
        return classify(document, report, false).eNotification();
    }

    private static EventType resolveEventType(String combined) {
        if (CANCEL_ADT_PATTERN.matcher(combined).find()) {
            return EventType.CANCELLED_EVENT;
        }
        if (ED_VISIT_PATTERN.matcher(combined).find()) {
            return EventType.ED_VISIT;
        }
        if (TRANSFER_PATTERN.matcher(combined).find()) {
            return EventType.TRANSFER;
        }
        if (DISCHARGE_PATTERN.matcher(combined).find()) {
            return EventType.DISCHARGE;
        }
        if (ADMISSION_PATTERN.matcher(combined).find()) {
            return EventType.ADMISSION;
        }
        return EventType.OTHER_ENOTIFICATION;
    }

    private static Date resolveEventDate(HRMDocument document, HRMReport report) {
        if (report != null) {
            Calendar cal = report.getFirstReportEventTime();
            if (cal != null) {
                return cal.getTime();
            }
        }
        return document == null ? null : document.getReportDate();
    }

    private static void appendToken(StringBuilder target, String token) {
        if (token != null && !token.isBlank()) {
            if (!target.isEmpty()) {
                target.append(' ');
            }
            target.append(token.trim().toLowerCase(Locale.ROOT));
        }
    }

    private static void addIfNonBlank(List<String> target, String value) {
        if (value != null && !value.isBlank()) {
            target.add(value.trim());
        }
    }

    private static String firstNonBlank(String... candidates) {
        if (candidates == null) {
            return "";
        }
        for (String c : candidates) {
            if (c != null && !c.isBlank()) {
                return c.trim();
            }
        }
        return "";
    }

    private static String safe(String value) {
        return value == null ? "" : value.trim();
    }
}
