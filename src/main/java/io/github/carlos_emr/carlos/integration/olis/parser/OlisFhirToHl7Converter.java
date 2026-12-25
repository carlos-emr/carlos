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

import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.ConsentWarning;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.ObservationRecord;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.OrganizationInfo;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.ParentResult;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.PatientSnapshot;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.PractitionerInfo;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.ReportStatus;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.TestRequestRecord;
import io.github.carlos_emr.carlos.integration.pcoi.PcoiConsentCodes;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Deterministic serializer converting a canonical {@link OlisNormalizedReport} obtained via
 * OLIS FHIR R4 into a well-formed, standards-compliant HL7 v2.5.1 {@code ORU^R01}
 * ({@code OLIS_HL7}) ER7 message.
 *
 * <p>Preserves Placer Group Number ({@code ORC-4}), Filler Order Number ({@code OBR-3}),
 * LOINC/TR nomenclature codes, abnormal/critical flags, microbiology {@code OBX-4} sub-ID
 * hierarchies, {@code NTE} comments (the collector's comment and the method of a result among them),
 * the laboratory's order of requests and results, specimen collection/received timestamps, reporting and
 * performing laboratories ({@code ZBR}/{@code ZRP}), and the patient's consent blocks
 * ({@code ZPD-3}, {@code ZBR-1}) so FHIR-imported reports persist and render identically to
 * HL7-polled and historical OSCAR 19 {@code OLIS_HL7} records. The segments use the positions of
 * the OLIS interface specification; see {@link OlisHl7Layout#CARLOS_COPY}.</p>
 *
 * @since 2026-12-20
 */
public class OlisFhirToHl7Converter {

    private static final DateTimeFormatter HL7_DATETIME = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");
    private static final DateTimeFormatter HL7_DATETIME_WITH_OFFSET = DateTimeFormatter.ofPattern("yyyyMMddHHmmssxx");
    private static final DateTimeFormatter HL7_DATE = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final ZoneId zone;
    private final DateTimeFormatter zonedTime;
    private final boolean asEarlierBuilds;

    /** Writes times in the time zone of the server, which is the clinic's. */
    public OlisFhirToHl7Converter() {
        this(ZoneId.systemDefault());
    }

    /** @param clinicZone ZoneId the time zone the clinic's charts are read in */
    public OlisFhirToHl7Converter(ZoneId clinicZone) {
        this(clinicZone, HL7_DATETIME_WITH_OFFSET, false);
    }

    private OlisFhirToHl7Converter(ZoneId zone, DateTimeFormatter zonedTime, boolean asEarlierBuilds) {
        this.zone = Objects.requireNonNull(zone, "zone");
        this.zonedTime = zonedTime;
        this.asEarlierBuilds = asEarlierBuilds;
    }

    /**
     * Serializes a normalized OLIS report into a deterministic HL7 v2.5.1 {@code ORU^R01} ER7
     * message with {@code \r} segment separators.
     *
     * @param report OlisNormalizedReport canonical report to convert
     * @return String deterministic HL7 v2.5.1 ER7 message
     */
    public String toHl7v251OruR01(OlisNormalizedReport report) {
        Objects.requireNonNull(report, "report");

        StringBuilder er7 = new StringBuilder(1024);
        String msgTimestamp = formatHl7Timestamp(firstNonBlank(
                report.issuedTimestamp(), report.lastUpdatedTimestamp(), firstSpecimenTime(report)));
        String controlId = controlId(report.contentFingerprint());
        String reportingLabField = formatOrganizationField(report.reportingLab());

        // MSH
        er7.append("MSH|^~\\&|OLIS|")
                .append(reportingLabField)
                .append("|CARLOS|CARLOS|")
                .append(msgTimestamp)
                .append("||ORU^R01^ORU_R01|")
                .append(controlId)
                .append("|P|2.5.1|||||||||")
                .append(OlisHl7Layout.COPY_PROFILE)
                .append('\r');

        // PID
        PatientSnapshot patient = report.patient();
        String pid3 = buildPid3(patient);
        String pid5 = OlisHl7EscapeCodec.escapeComponent(patient.lastName()) + "^"
                + OlisHl7EscapeCodec.escapeComponent(patient.firstName()) + "^"
                + OlisHl7EscapeCodec.escapeComponent(patient.middleName());
        String pid7 = formatHl7Date(patient.dob());
        String pid19 = patient.hin().isEmpty()
                ? ""
                : OlisHl7EscapeCodec.escapeComponent(patient.hin() + patient.hinVersion());
        er7.append("PID|1||")
                .append(pid3)
                .append("||")
                .append(pid5)
                .append("||")
                .append(pid7)
                .append('|')
                .append(OlisHl7EscapeCodec.escapeComponent(patient.sex()))
                .append("|||||||||||")
                .append(pid19)
                .append('\r');

        // ZPD-3 (Patient Consent Block-All), then what CARLOS did about it
        if (patient.patientLevelBlocked() || report.consentWarnings().stream()
                .anyMatch(w -> PcoiConsentCodes.OLIS_PATIENT_BLOCK_CODE.equals(w.code()))) {
            er7.append("ZPD|||Y|\r");
        }
        if (patient.patientLevelBlocked() || report.overrideApplied()) {
            appendConsentState(er7, 1, patient.patientLevelBlocked(), report.overrideApplied());
        }

        // Patient-level NTE comments + consent warnings (redact patient notes when patient-level blocked without override)
        int pidNteSeq = 1;
        if (!patient.patientLevelBlocked() || report.overrideApplied()) {
            for (String note : patient.patientNotes()) {
                er7.append("NTE|").append(pidNteSeq++).append("|L|")
                        .append(OlisHl7EscapeCodec.escapeText(note)).append('\r');
            }
        }
        for (ConsentWarning warning : report.consentWarnings()) {
            String notice = warning.code().isEmpty()
                    ? warning.canonicalNotice()
                    : "[OLIS " + warning.code() + "] " + warning.canonicalNotice();
            er7.append("NTE|").append(pidNteSeq++).append("|O|")
                    .append(OlisHl7EscapeCodec.escapeText(notice)).append('\r');
        }
        if (report.overrideApplied()) {
            er7.append("NTE|").append(pidNteSeq).append("|O|")
                    .append(OlisHl7EscapeCodec.escapeText(
                            "SENSITIVE RESULT: Accessed via audited patient consent override"))
                    .append('\r');
        }

        // PV1 (attending / admitting provider)
        if (report.attendingProvider() != null || report.admittingProvider() != null) {
            er7.append("PV1|1|O|||||")
                    .append(formatXcn(report.attendingProvider()))
                    .append("||||||||||")
                    .append(formatXcn(report.admittingProvider()))
                    .append('\r');
        }

        // ZRP (reporting facility)
        if (report.reportingLab() != null) {
            er7.append("ZRP|1|")
                    .append(formatOrganizationField(report.reportingLab()))
                    .append('\r');
        }

        String orderingXcn = formatXcn(report.orderingProvider());
        String copiedToField = formatCopiedTo(report.copiedToProviders());

        List<TestRequestRecord> requests = report.testRequests().stream().map(TestRequestRecord::asStored).toList();
        if (requests.isEmpty()) {
            // Emit minimal ORC/OBR shell so OlisHl7DisplayHandler and Hl7TextInfo always see an order
            er7.append("ORC|RE||")
                    .append(OlisHl7EscapeCodec.escapeComponent(report.fillerOrderNumber()))
                    .append('|')
                    .append(formatPlacerGroup(report.placerGroupNumber(), report.placerGroupAssigner()))
                    .append("||||||||")
                    .append(orderingXcn)
                    .append('\r');
            er7.append("OBR|1||")
                    .append(OlisHl7EscapeCodec.escapeComponent(report.fillerOrderNumber()))
                    .append("|OLIS^OLIS Report^LN|||")
                    .append(statedOrAsEarlierBuilds("", msgTimestamp))
                    .append("|||||||||")
                    .append(orderingXcn)
                    .append("||||||||")
                    .append(OlisHl7EscapeCodec.escapeComponent(report.discipline()))
                    .append('|')
                    .append(report.reportStatus().toHl7Code())
                    .append("|||")
                    .append(copiedToField)
                    .append('\r');
            return er7.toString();
        }

        // OBR-25 is the status of one request: what OLIS returned can be final while the report still waits.
        // CANCELLED is left out, because it also stands for a final report in which no result could be obtained.
        if (!asEarlierBuilds && report.reportStatus() != ReportStatus.CANCELLED && !report.reportStatus().toHl7Code()
                .equals(OlisHl7v251ResponseParser.statusReadFrom(requests).toHl7Code())) {
            er7.append(OlisHl7v251ResponseParser.REPORT_STATUS_SEGMENT).append("|1|")
                    .append(report.reportStatus().name()).append('\r');
        }

        for (int reqIdx = 0; reqIdx < requests.size(); reqIdx++) {
            TestRequestRecord req = requests.get(reqIdx);
            int setId = reqIdx + 1;
            String filler = firstNonBlank(req.fillerOrderNumber(), report.fillerOrderNumber(), report.accessionNumber());
            String placerGroup = firstNonBlank(report.placerGroupNumber(), report.accessionNumber(), filler);
            String collected = formatHl7Timestamp(statedOrAsEarlierBuilds(req.specimenCollectedAt(), msgTimestamp));
            String received = formatHl7Timestamp(req.specimenReceivedAt());
            String obrStatus = firstNonBlank(req.resultStatus(), report.reportStatus().toHl7Code());
            String reqSystem = firstNonBlank(req.codingSystem(), "LN");

            // ORC
            er7.append("ORC|RE|")
                    .append(OlisHl7EscapeCodec.escapeComponent(req.placerOrderNumber()))
                    .append('|')
                    .append(OlisHl7EscapeCodec.escapeComponent(filler))
                    .append('|')
                    .append(formatPlacerGroup(placerGroup, report.placerGroupAssigner()))
                    .append("||||||||")
                    .append(orderingXcn)
                    .append('\r');

            // OBR
            er7.append("OBR|").append(setId).append('|')
                    .append(OlisHl7EscapeCodec.escapeComponent(req.placerOrderNumber())).append('|')
                    .append(OlisHl7EscapeCodec.escapeComponent(filler)).append('|')
                    .append(OlisHl7EscapeCodec.escapeComponent(req.requestCode())).append('^')
                    .append(OlisHl7EscapeCodec.escapeComponent(req.requestName())).append('^')
                    .append(OlisHl7EscapeCodec.escapeComponent(reqSystem)).append('|')
                    .append(OlisHl7EscapeCodec.escapeComponent(req.priority())).append("||")
                    .append(collected).append("|||||||")
                    .append(received).append('|')
                    .append(formatSpecimenSource(req)).append('|')
                    .append(orderingXcn).append("||||||||")
                    .append(OlisHl7EscapeCodec.escapeComponent(report.discipline())).append('|')
                    .append(OlisHl7EscapeCodec.escapeComponent(obrStatus)).append('|')
                    .append(formatParentResult(req.parentResult())).append("||")
                    .append(copiedToField);
            if (req.parentResult() != null) {
                er7.append('|')
                        .append(OlisHl7EscapeCodec.escapeComponent(req.parentResult().placerOrderNumber())).append('^')
                        .append(OlisHl7EscapeCodec.escapeComponent(req.parentResult().fillerOrderNumber()));
            }
            er7.append('\r');

            // ZBR (consent block, then collecting, reporting, performing and destination labs)
            String collectingLabVal = firstNonBlank(
                    req.collectingLabName(), orgLabel(report.collectingLab()));
            String performingLabVal = firstNonBlank(
                    req.performingLabName(), orgLabel(report.performingLab()));
            String reportingLabVal = orgLabel(report.reportingLab());
            String destLabVal = orgLabel(report.destinationLab());
            boolean blockedInOlis = req.testRequestBlocked() || req.sensitivityMarked();
            if (blockedInOlis || !collectingLabVal.isEmpty() || !performingLabVal.isEmpty()
                    || !reportingLabVal.isEmpty() || !destLabVal.isEmpty()) {
                er7.append("ZBR|").append(blockedInOlis ? "Y" : "").append("||")
                        .append(OlisHl7EscapeCodec.escapeComponent(collectingLabVal)).append('|')
                        .append(OlisHl7EscapeCodec.escapeComponent(reportingLabVal)).append("||")
                        .append(OlisHl7EscapeCodec.escapeComponent(performingLabVal));
                if (!destLabVal.isEmpty()) {
                    er7.append("||").append(OlisHl7EscapeCodec.escapeComponent(destLabVal));
                }
                er7.append('\r');
            }
            if (req.testRequestBlocked()) {
                appendConsentState(er7, setId, true, report.overrideApplied());
            }

            // OBR-level NTE comments (redact when request or patient is consent-blocked without override)
            if ((!req.testRequestBlocked() && !patient.patientLevelBlocked()) || report.overrideApplied()) {
                int obrNteSeq = 1;
                for (String note : req.requestNotes()) {
                    er7.append("NTE|").append(obrNteSeq++).append("|L|")
                            .append(OlisHl7EscapeCodec.escapeText(note)).append('\r');
                }
            }

            // OBX + nested microbiology children flattened with deterministic sub-IDs. A result that came
            // without a number stays without one: an invented number can be that of an organism, whose
            // sensitivities would then be read as parts of the wrong result.
            List<FlatObservation> flatObservations = new ArrayList<>();
            int topIdx = 0;
            for (ObservationRecord obs : req.observations()) {
                topIdx++;
                flattenWithSubIds(obs, statedOrAsEarlierBuilds(obs.subId(), String.valueOf(topIdx)), flatObservations);
            }

            for (int obxIdx = 0; obxIdx < flatObservations.size(); obxIdx++) {
                FlatObservation flat = flatObservations.get(obxIdx);
                ObservationRecord obs = flat.observation();
                int obxSetId = obxIdx + 1;
                boolean effectivelyBlocked = obs.blocked() || req.testRequestBlocked() || patient.patientLevelBlocked();
                boolean overridden = obs.sensitiveOverride() || report.overrideApplied();
                boolean redacted = effectivelyBlocked && !overridden;
                String visibleValue = redacted
                        ? OlisNormalizedReport.BLOCKED_RESULT_PLACEHOLDER
                        : obs.value();
                String formattedObx5 = (!redacted && "ED".equalsIgnoreCase(obs.valueType()))
                        ? escapeEdValuePreservingDelimiters(visibleValue)
                        : OlisHl7EscapeCodec.escapeText(visibleValue);
                String visibleUnits = redacted ? "" : obs.units();
                String visibleRange = redacted ? "" : obs.referenceRange();
                String visibleFlag = redacted ? "" : obs.abnormalFlag();
                String obsTime = formatHl7Timestamp(obs.observationTimestamp());
                String obsSystem = firstNonBlank(obs.codingSystem(), "LN");
                String obsPerfLab = firstNonBlank(obs.performingLabName(), performingLabVal);

                er7.append("OBX|").append(obxSetId).append('|')
                        .append(OlisHl7EscapeCodec.escapeComponent(obs.valueType())).append('|')
                        .append(OlisHl7EscapeCodec.escapeComponent(obs.observationCode())).append('^')
                        .append(OlisHl7EscapeCodec.escapeComponent(obs.observationName())).append('^')
                        .append(OlisHl7EscapeCodec.escapeComponent(obsSystem)).append('|')
                        .append(OlisHl7EscapeCodec.escapeComponent(flat.subId())).append('|')
                        .append(formattedObx5).append('|')
                        .append(OlisHl7EscapeCodec.escapeComponent(visibleUnits)).append('|')
                        .append(OlisHl7EscapeCodec.escapeComponent(visibleRange)).append('|')
                        .append(OlisHl7EscapeCodec.escapeComponent(visibleFlag)).append("|||")
                        .append(OlisHl7EscapeCodec.escapeComponent(statedOrAsEarlierBuilds(obs.resultStatus(), "F")))
                        .append("|||")
                        .append(obsTime).append('|')
                        .append(OlisHl7EscapeCodec.escapeComponent(obsPerfLab))
                        .append('\r');

                if (effectivelyBlocked || overridden) {
                    appendConsentState(er7, obxSetId, effectivelyBlocked, overridden);
                }

                if (!effectivelyBlocked || overridden) {
                    int obxNteSeq = 1;
                    for (String note : obs.observationNotes()) {
                        er7.append("NTE|").append(obxNteSeq++).append("|L|")
                                .append(OlisHl7EscapeCodec.escapeText(note)).append('\r');
                    }
                }
            }
        }

        return er7.toString();
    }

    private static void appendConsentState(StringBuilder er7, int setId, boolean withheld, boolean override) {
        er7.append(OlisHl7Layout.CONSENT_STATE_SEGMENT).append('|').append(setId)
                .append(withheld ? "|Y" : "|N")
                .append(override ? "|Y" : "|N").append('\r');
    }

    /**
     * Serializes a report as earlier CARLOS builds wrote it: with times in UTC without an offset, without a
     * status of the whole report, and with a number, a collection time and a status for every result, whether
     * OLIS sent them or not. Only for recognising a stored copy from such a build after both were read back:
     * the chart would show these times late.
     *
     * @param report OlisNormalizedReport report to look for among the stored ones
     * @return String an ER7 message that reads back like the copy an earlier build stored
     */
    public String toHl7v251OruR01AsEarlierBuilds(OlisNormalizedReport report) {
        return new OlisFhirToHl7Converter(ZoneOffset.UTC, HL7_DATETIME, true).toHl7v251OruR01(report);
    }

    /**
     * The copy states only what OLIS sent. Earlier builds put something in the empty place, for example the
     * time of the message as the collection time of a specimen that nobody had taken yet.
     */
    private String statedOrAsEarlierBuilds(String stated, String earlierSubstitute) {
        return asEarlierBuilds ? firstNonBlank(stated, earlierSubstitute) : firstNonBlank(stated);
    }

    private static String controlId(String fingerprint) {
        return "OLIS-" + fingerprint.substring(0, 16);
    }

    private record FlatObservation(ObservationRecord observation, String subId) {
    }

    private static void flattenWithSubIds(
            ObservationRecord obs, String assignedSubId, List<FlatObservation> target) {
        target.add(new FlatObservation(obs, assignedSubId));
        int childNum = 0;
        for (ObservationRecord child : obs.childObservations()) {
            childNum++;
            String childSubId = firstNonBlank(child.subId(), assignedSubId + "." + childNum);
            if (!childSubId.startsWith(assignedSubId + ".")) {
                childSubId = assignedSubId + "." + childNum;
            }
            flattenWithSubIds(child, childSubId, target);
        }
    }

    /** Formats {@code OBR-15}: the text of the specimen source, and of the site modifier in component 5. */
    private static String formatSpecimenSource(TestRequestRecord req) {
        String type = OlisHl7EscapeCodec.escapeComponent(req.specimenType());
        String site = OlisHl7EscapeCodec.escapeComponent(req.specimenSourceSite());
        return (type.isEmpty() ? "" : "&" + type) + (site.isEmpty() ? "" : "^^^^&" + site);
    }

    /**
     * Formats {@code OBR-26}: code, name and system of the parent result, its sub-id, and its value.
     * The value lets the copy name the organism when the culture itself is in another report.
     */
    private static String formatParentResult(ParentResult parent) {
        if (parent == null) {
            return "";
        }
        return OlisHl7EscapeCodec.escapeComponent(parent.resultCode()) + "&"
                + OlisHl7EscapeCodec.escapeComponent(parent.resultCodeName()) + "&"
                + OlisHl7EscapeCodec.escapeComponent(parent.resultCodeSystem()) + "^"
                + OlisHl7EscapeCodec.escapeComponent(parent.resultSubId()) + "^"
                + OlisHl7EscapeCodec.escapeComponent(
                        parent.blocked() && !parent.sensitiveOverride() ? "" : parent.value());
    }

    private static String buildPid3(PatientSnapshot patient) {
        List<String> ids = new ArrayList<>();
        if (!patient.hin().isEmpty()) {
            StringBuilder h = new StringBuilder();
            h.append(OlisHl7EscapeCodec.escapeComponent(patient.hin()))
                    .append("^^^").append(OlisHl7EscapeCodec.escapeComponent(patient.hinProvince())).append("^JHN");
            if (!patient.hinVersion().isEmpty()) {
                h.append('^').append(OlisHl7EscapeCodec.escapeComponent(patient.hinVersion()));
            }
            ids.add(h.toString());
        }
        if (!patient.mrn().isEmpty()) {
            ids.add(OlisHl7EscapeCodec.escapeComponent(patient.mrn())
                    + "^^^"
                    + OlisHl7EscapeCodec.escapeComponent(patient.mrnAssigningAuthority())
                    + "^MR");
        }
        return String.join("~", ids);
    }

    /** {@code ORC-4}: the number is unique only within the organization that assigned it, so both are kept. */
    private static String formatPlacerGroup(String number, String assigner) {
        String group = OlisHl7EscapeCodec.escapeComponent(number);
        return assigner.isEmpty() ? group : group + "^^" + OlisHl7EscapeCodec.escapeComponent(assigner) + "^ISO";
    }

    private static String formatXcn(PractitionerInfo info) {
        if (info == null) {
            return "";
        }
        return OlisHl7EscapeCodec.escapeComponent(info.identifier()) + "^"
                + OlisHl7EscapeCodec.escapeComponent(info.lastName()) + "^"
                + OlisHl7EscapeCodec.escapeComponent(info.firstName()) + "^"
                + OlisHl7EscapeCodec.escapeComponent(info.middleName()) + "^"
                + OlisHl7EscapeCodec.escapeComponent(info.suffix()) + "^"
                + OlisHl7EscapeCodec.escapeComponent(info.prefix()) + "^"
                + OlisHl7EscapeCodec.escapeComponent(info.degree()) + "^^^^^^"
                + OlisHl7EscapeCodec.escapeComponent(info.identifierType()) + "^^^^^^^^^"
                + OlisHl7EscapeCodec.escapeComponent(info.jurisdiction());
    }

    private static String formatCopiedTo(List<PractitionerInfo> copiedTo) {
        if (copiedTo == null || copiedTo.isEmpty()) {
            return "";
        }
        List<String> encoded = new ArrayList<>(copiedTo.size());
        for (PractitionerInfo p : copiedTo) {
            String xcn = formatXcn(p);
            if (!xcn.replace("^", "").isEmpty()) {
                encoded.add(xcn);
            }
        }
        return String.join("~", encoded);
    }

    private static String formatOrganizationField(OrganizationInfo org) {
        if (org == null) {
            return "";
        }
        String name = OlisHl7EscapeCodec.escapeComponent(org.displayLabel());
        String id = OlisHl7EscapeCodec.escapeComponent(org.identifier());
        if (id.isEmpty() || id.equals(name)) {
            return name;
        }
        return name + "^" + id;
    }

    private static String orgLabel(OrganizationInfo org) {
        return org == null ? "" : org.displayLabel();
    }

    private static String firstSpecimenTime(OlisNormalizedReport report) {
        for (TestRequestRecord req : report.testRequests()) {
            if (!req.specimenCollectedAt().isEmpty()) {
                return req.specimenCollectedAt();
            }
            if (!req.specimenReceivedAt().isEmpty()) {
                return req.specimenReceivedAt();
            }
        }
        return "";
    }

    /**
     * The lab viewer and the inbox show the digits as they are and ignore the offset behind them, so a
     * time that states its zone is moved to the clinic's. One that states none is already local.
     */
    private String formatHl7Timestamp(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String trimmed = raw.trim();
        if (trimmed.matches("^[0-9]{8,14}([+-][0-9]{4})?$")) {
            return trimmed;
        }
        try {
            return zonedTime.format(OffsetDateTime.parse(trimmed).atZoneSameInstant(zone));
        } catch (DateTimeParseException ignored) {
            // Fall through to Instant / LocalDateTime / LocalDate
        }
        try {
            return zonedTime.format(Instant.parse(trimmed).atZone(zone));
        } catch (DateTimeParseException ignored) {
            // Fall through
        }
        try {
            return HL7_DATETIME.format(LocalDateTime.parse(trimmed.replace(' ', 'T')));
        } catch (DateTimeParseException ignored) {
            // Fall through
        }
        try {
            return HL7_DATE.format(LocalDate.parse(trimmed)) + "000000";
        } catch (DateTimeParseException ignored) {
            // Partial date (YYYY or YYYY-MM)
            String digits = trimmed.replaceAll("[^0-9]", "");
            return digits.length() > 14 ? digits.substring(0, 14) : digits;
        }
    }

    private static String formatHl7Date(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String trimmed = raw.trim();
        if (trimmed.matches("^[0-9]{4,8}$")) {
            return trimmed;
        }
        try {
            return HL7_DATE.format(LocalDate.parse(trimmed));
        } catch (DateTimeParseException ignored) {
            String digits = trimmed.replaceAll("[^0-9]", "");
            return digits.length() > 8 ? digits.substring(0, 8) : digits;
        }
    }

    private static String escapeEdValuePreservingDelimiters(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        String[] components = raw.split("\\^", -1);
        StringBuilder out = new StringBuilder(raw.length());
        for (int i = 0; i < components.length; i++) {
            if (i > 0) {
                out.append('^');
            }
            out.append(OlisHl7EscapeCodec.escapeComponent(components[i]));
        }
        return out.toString();
    }

    private static String firstNonBlank(String... candidates) {
        for (String c : candidates) {
            if (c != null && !c.isBlank()) {
                return c.trim();
            }
        }
        return "";
    }
}
