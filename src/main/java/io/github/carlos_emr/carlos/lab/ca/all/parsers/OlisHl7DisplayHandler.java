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
package io.github.carlos_emr.carlos.lab.ca.all.parsers;

import ca.uhn.hl7v2.HL7Exception;
import ca.uhn.hl7v2.model.Segment;
import io.github.carlos_emr.carlos.integration.olis.nomenclature.OlisNomenclatureLoaderService;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisHl7EscapeCodec;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisHl7Layout;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisHl7v251ResponseParser;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisLaboratoryOrder;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.ConsentWarning;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.ObservationRecord;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.OrganizationInfo;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.PatientSnapshot;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.PractitionerInfo;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.TestRequestRecord;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisParseException;
import io.github.carlos_emr.carlos.lab.ca.all.util.ObservationTime;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import java.time.LocalDate;
import java.time.Period;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.beans.factory.BeanFactory;

/**
 * Clean-room CARLOS {@link MessageHandler} for OntarioMD OLIS laboratory reports stored under
 * {@code hl7TextMessage.type = "OLIS_HL7"}.
 *
 * <p>Parses both newly ingested OLIS reports, from HL7 or converted from FHIR, and
 * historical OSCAR 19 migrated {@code OLIS_HL7} messages, honors blocked-result confidentiality
 * markers ({@code ZPD}/{@code ZBR}), recognizes OLIS abnormal and critical flags, and degrades
 * gracefully when optional Spring nomenclature lookup services are unavailable.</p>
 *
 * @since 2026-12-20
 */
public class OlisHl7DisplayHandler implements MessageHandler {

    /** Canonical CARLOS / OSCAR 19 message type identifier for OLIS reports. */
    public static final String MSG_TYPE = "OLIS_HL7";

    /** Ends the heading of what the requisition said, so that it does not read as a result of the laboratory. */
    public static final String ORDER_INFORMATION = " - Information given with the order";

    private static final String DEFAULT_HEADER = "OLIS";

    private final OlisNomenclatureLoaderService explicitNomenclatureService;

    private OlisNormalizedReport report;
    private List<List<ObservationRecord>> flatObxByOrder = List.of();
    private List<List<Segment>> matchedObxByOrder = List.of();
    private List<Segment> rawObxSegments = List.of();
    private List<String> obrRequestDates = List.of();
    private String homePhone = "";
    private String workPhone = "";
    private String patientAddress = "";
    private String patientCity = "";
    private String patientProvince = "";
    private String patientPostal = "";
    private String msgDate = "";

    /**
     * Public no-argument constructor required by {@link Factory} reflective instantiation.
     */
    public OlisHl7DisplayHandler() {
        this(null);
    }

    /**
     * Constructs a display handler with an explicit optional nomenclature lookup service.
     *
     * @param nomenclatureService OlisNomenclatureLoaderService optional TR/LOINC lookup (nullable)
     */
    public OlisHl7DisplayHandler(OlisNomenclatureLoaderService nomenclatureService) {
        this.explicitNomenclatureService = nomenclatureService;
    }

    /**
     * Initializes the handler from an {@code OLIS_HL7} ER7 payload.
     *
     * @param hl7Body String raw HL7 ER7 message body
     * @throws HL7Exception if the payload is missing, oversized, or structurally unreadable
     */
    @Override
    public void init(String hl7Body) throws HL7Exception {
        if (hl7Body == null || hl7Body.isBlank()) {
            throw new HL7Exception("OLIS_HL7 message body is empty");
        }
        try {
            OlisNomenclatureLoaderService nomenclature = resolveNomenclatureService();
            OlisHl7v251ResponseParser parser = new OlisHl7v251ResponseParser(nomenclature);
            OlisHl7v251ResponseParser.OlisHl7ParseResult parsed = parser.parse(hl7Body);
            if (parsed.reports().isEmpty()) {
                throw new HL7Exception("OLIS_HL7 payload did not contain a laboratory report");
            }
            this.report = mergeParsedReports(parsed.reports());
            this.rawObxSegments = parsed.obxSegments();
            this.msgDate = nonNull(report.issuedTimestamp());

            List<List<ObservationRecord>> flattened = new ArrayList<>();
            for (TestRequestRecord req : report.testRequests()) {
                List<ObservationRecord> orderObs = new ArrayList<>();
                flattenObservations(req.observations(), orderObs);
                flattened.add(orderObs);
            }
            this.flatObxByOrder = flattened;

            List<RawObrSlice> rawObrSlices = extractSupplementaryFields(hl7Body);
            this.matchedObxByOrder = alignObxSegmentsToOrders(report.testRequests(), flattened, rawObrSlices);
        } catch (OlisParseException e) {
            throw new HL7Exception("OLIS_HL7 structural parse failed (" + e.getErrorCode() + ")");
        }
    }

    private static OlisNormalizedReport mergeParsedReports(List<OlisNormalizedReport> reports) {
        if (reports.size() == 1) {
            return reports.get(0);
        }
        OlisNormalizedReport first = reports.get(0);
        List<TestRequestRecord> allRequests = new ArrayList<>();
        List<ConsentWarning> allWarnings = new ArrayList<>(first.consentWarnings());
        boolean anyBlocked = first.containsBlockedData();
        boolean anyOverride = first.overrideApplied();
        for (OlisNormalizedReport r : reports) {
            allRequests.addAll(r.testRequests());
            for (ConsentWarning w : r.consentWarnings()) {
                if (!allWarnings.contains(w)) {
                    allWarnings.add(w);
                }
            }
            anyBlocked = anyBlocked || r.containsBlockedData();
            anyOverride = anyOverride || r.overrideApplied();
        }
        return new OlisNormalizedReport(
                first.placerGroupNumber(),
                first.fillerOrderNumber(),
                first.accessionNumber(),
                first.reportStatus(),
                first.issuedTimestamp(),
                first.lastUpdatedTimestamp(),
                first.sourceTransport(),
                first.discipline(),
                first.patient(),
                first.orderingProvider(),
                first.attendingProvider(),
                first.admittingProvider(),
                first.copiedToProviders(),
                first.reportingLab(),
                first.performingLab(),
                first.collectingLab(),
                first.destinationLab(),
                first.orderingFacility(),
                allRequests,
                allWarnings,
                anyBlocked,
                anyOverride,
                first.rawHl7Message(),
                first.placerGroupAssigner());
    }

    /**
     * Returns the parsed canonical {@link OlisNormalizedReport}, or {@code null} prior to
     * {@link #init(String)}.
     *
     * @return OlisNormalizedReport normalized report
     */
    public OlisNormalizedReport getNormalizedReport() {
        return report;
    }

    /**
     * Returns the OLIS Placer Group Number ({@code ORC-4}).
     *
     * @return String Placer Group Number, never {@code null}
     */
    public String getPlacerGroupNumber() {
        return report == null ? "" : report.placerGroupNumber();
    }

    /**
     * Returns the OLIS reporting laboratory display name.
     *
     * @return String reporting lab name, never {@code null}
     */
    public String getReportingLabName() {
        if (report == null) {
            return "";
        }
        OrganizationInfo org = report.reportingLab();
        return org == null ? "" : org.displayLabel();
    }

    /**
     * Returns the performing laboratory name for a specific observation, falling back to the
     * order-level or report-level performing lab.
     *
     * @param i int OBR order index
     * @param j int OBX observation index
     * @return String performing lab name, never {@code null}
     */
    public String getPerformingLabName(int i, int j) {
        ObservationRecord obs = observationAt(i, j);
        if (obs != null && !obs.performingLabName().isEmpty()) {
            return obs.performingLabName();
        }
        TestRequestRecord req = orderAt(i);
        if (req != null && !req.performingLabName().isEmpty()) {
            return req.performingLabName();
        }
        return report != null && report.performingLab() != null ? report.performingLab().displayLabel() : "";
    }

    /**
     * Returns the specimen collection timestamp for the specified OBR group.
     *
     * @param i int OBR order index
     * @return String specimen collection timestamp, never {@code null}
     */
    public String getSpecimenCollectedDate(int i) {
        TestRequestRecord req = orderAt(i);
        return req == null ? "" : req.specimenCollectedAt();
    }

    /**
     * Returns the specimen received timestamp for the specified OBR group.
     *
     * @param i int OBR order index
     * @return String specimen received timestamp, never {@code null}
     */
    public String getSpecimenReceivedDate(int i) {
        TestRequestRecord req = orderAt(i);
        return req == null ? "" : req.specimenReceivedAt();
    }

    /**
     * Returns the list of OLIS consent/diagnostic warnings associated with this report.
     *
     * @return List&lt;ConsentWarning&gt; immutable list of warnings, never {@code null}
     */
    public List<ConsentWarning> getConsentWarnings() {
        return report == null ? List.of() : report.consentWarnings();
    }

    /**
     * Returns {@code true} if an audited consent override authorized access to sensitive data.
     *
     * @return boolean {@code true} when sensitive override is active
     */
    public boolean isSensitiveOverride() {
        return report != null && report.overrideApplied();
    }

    /**
     * Returns {@code true} if the specified observation carries a critical flag
     * ({@code CR}, {@code AA}, {@code HH}, {@code LL}).
     *
     * @param i int OBR order index
     * @param j int OBX observation index
     * @return boolean {@code true} if critical
     */
    public boolean isOBXCritical(int i, int j) {
        if (isResultWithheld(i, j)) {
            return false;
        }
        ObservationRecord obs = observationAt(i, j);
        return obs != null && !obs.isCancelled() && obs.isCritical();
    }

    @Override
    public String getMsgType() {
        return MSG_TYPE;
    }

    @Override
    public String getMsgDate() {
        return msgDate;
    }

    @Override
    public String getMsgPriority() {
        if (report == null) {
            return "";
        }
        for (TestRequestRecord req : report.testRequests()) {
            if (!req.priority().isEmpty()) {
                return mapPriorityCode(req.priority());
            }
        }
        return report.hasCriticalObservation() ? "C" : "";
    }

    @Override
    public int getOBRCount() {
        return report == null ? 0 : report.testRequests().size();
    }

    @Override
    public int getOBXCount(int i) {
        if (i < 0 || i >= flatObxByOrder.size()) {
            return 0;
        }
        return flatObxByOrder.get(i).size();
    }

    @Override
    public String getOBRName(int i) {
        TestRequestRecord req = orderAt(i);
        return req == null ? "" : req.heading();
    }

    @Override
    public String getOBRIdentifier(int i) {
        TestRequestRecord req = orderAt(i);
        return req == null ? "" : req.requestCode();
    }

    /** Blank when OLIS states no time: the time of the message would read as the time of the collection. */
    @Override
    public String getTimeStamp(int i, int j) {
        ObservationRecord obs = observationAt(i, j);
        if (obs != null && !obs.observationTimestamp().isEmpty()) {
            return obs.observationTimestamp();
        }
        return getSpecimenCollectedDate(i);
    }

    @Override
    public boolean isOBXAbnormal(int i, int j) {
        if (isResultWithheld(i, j)) {
            return false;
        }
        ObservationRecord obs = observationAt(i, j);
        if (obs == null || obs.isCancelled()) {
            return false;
        }
        String flag = obs.abnormalFlag();
        return MessageHandler.isAbnormalFlag(flag) || OlisNormalizedReport.isAbnormalCode(flag);
    }

    @Override
    public String getOBXAbnormalFlag(int i, int j) {
        if (isResultWithheld(i, j)) {
            return "";
        }
        ObservationRecord obs = observationAt(i, j);
        return obs == null ? "" : obs.abnormalFlag();
    }

    /**
     * Returns {@code true} if the patient has blocked this result, whether CARLOS withholds it or
     * OLIS released it: the pages only print the mark, the withheld value is replaced here.
     */
    @Override
    public boolean isTestResultBlocked(int i, int j) {
        TestRequestRecord req = orderAt(i);
        return isResultWithheld(i, j) || (req != null && req.sensitivityMarked());
    }

    private boolean isResultWithheld(int i, int j) {
        if (report == null) {
            return false;
        }
        ObservationRecord obs = observationAt(i, j);
        TestRequestRecord req = orderAt(i);
        boolean reqBlocked = req != null && req.testRequestBlocked();
        boolean patientBlocked = report.patient().patientLevelBlocked();
        if (obs != null) {
            boolean effBlocked = obs.blocked() || reqBlocked || patientBlocked;
            boolean effOverride = obs.sensitiveOverride() || report.overrideApplied();
            return effBlocked && !effOverride;
        }
        return (reqBlocked || patientBlocked) && !report.overrideApplied();
    }

    /** OLIS marks information that came with the order, such as a stated weight, with the result status Z. */
    @Override
    public String getObservationHeader(int i, int j) {
        return "Z".equals(getOBXResultStatus(i, j)) ? getOBRCommentHeader(i) + ORDER_INFORMATION : getOBRCommentHeader(i);
    }

    @Override
    public String getOBRCommentHeader(int i) {
        TestRequestRecord req = orderAt(i);
        if (req != null && !req.heading().isEmpty()) {
            return req.heading();
        }
        if (report != null && !report.discipline().isEmpty()) {
            return report.discipline();
        }
        return DEFAULT_HEADER;
    }

    @Override
    public String getOBXIdentifier(int i, int j) {
        ObservationRecord obs = observationAt(i, j);
        return obs == null ? "" : obs.observationCode();
    }

    @Override
    public String getOBXValueType(int i, int j) {
        ObservationRecord obs = observationAt(i, j);
        return obs == null ? "" : obs.valueType();
    }

    @Override
    public Segment getOBXSegment(int i, int j) {
        if (isResultWithheld(i, j)) {
            return null;
        }
        if (i < 0 || i >= matchedObxByOrder.size()) {
            return null;
        }
        List<Segment> orderSegs = matchedObxByOrder.get(i);
        if (j < 0 || j >= orderSegs.size()) {
            return null;
        }
        return orderSegs.get(j);
    }

    @Override
    public String getOBXName(int i, int j) {
        ObservationRecord obs = observationAt(i, j);
        if (obs == null) {
            return "";
        }
        return !obs.observationName().isEmpty() ? obs.observationName() : obs.observationCode();
    }

    @Override
    public String getOBXNameLong(int i, int j) {
        return getOBXName(i, j);
    }

    @Override
    public String getOBXResult(int i, int j) {
        ObservationRecord obs = observationAt(i, j);
        if (obs == null) {
            return "";
        }
        if (isResultWithheld(i, j)) {
            return OlisNormalizedReport.BLOCKED_RESULT_PLACEHOLDER;
        }
        return obs.displayValue();
    }

    @Override
    public String getOBXReferenceRange(int i, int j) {
        ObservationRecord obs = observationAt(i, j);
        if (obs == null || isResultWithheld(i, j)) {
            return "";
        }
        return obs.referenceRange();
    }

    @Override
    public String getOBXUnits(int i, int j) {
        ObservationRecord obs = observationAt(i, j);
        if (obs == null || isResultWithheld(i, j)) {
            return "";
        }
        return obs.units();
    }

    @Override
    public String getOBXResultStatus(int i, int j) {
        ObservationRecord obs = observationAt(i, j);
        return obs == null ? "" : obs.resultStatus();
    }

    @Override
    public ArrayList<String> getHeaders() {
        Set<String> headers = new LinkedHashSet<>();
        int obrCount = getOBRCount();
        for (int i = 0; i < obrCount; i++) {
            headers.add(getOBRCommentHeader(i));
            for (int j = 0; j < getOBXCount(i); j++) {
                headers.add(getObservationHeader(i, j));
            }
        }
        if (headers.isEmpty()) {
            headers.add(report != null && !report.discipline().isEmpty() ? report.discipline() : DEFAULT_HEADER);
        }
        return new ArrayList<>(headers);
    }

    @Override
    public int getOBRCommentCount(int i) {
        TestRequestRecord req = orderAt(i);
        if (req == null || isOrderNotesRedacted(req)) {
            return 0;
        }
        return req.displayNotes().size();
    }

    @Override
    public String getOBRComment(int i, int j) {
        TestRequestRecord req = orderAt(i);
        if (req == null || isOrderNotesRedacted(req) || j < 0 || j >= req.displayNotes().size()) {
            return "";
        }
        return req.displayNotes().get(j);
    }

    private boolean isOrderNotesRedacted(TestRequestRecord req) {
        if (report == null) {
            return true;
        }
        return (req.testRequestBlocked() || report.patient().patientLevelBlocked())
                && !report.overrideApplied();
    }

    @Override
    public int getOBXCommentCount(int i, int j) {
        ObservationRecord obs = observationAt(i, j);
        if (obs == null || isResultWithheld(i, j)) {
            return 0;
        }
        return obs.observationNotes().size();
    }

    @Override
    public String getOBXComment(int i, int j, int k) {
        ObservationRecord obs = observationAt(i, j);
        if (obs == null || isResultWithheld(i, j) || k < 0 || k >= obs.observationNotes().size()) {
            return "";
        }
        return obs.observationNotes().get(k);
    }

    @Override
    public String getPatientName() {
        if (report == null) {
            return "";
        }
        return report.patient().formattedFullName();
    }

    @Override
    public String getFirstName() {
        return report == null ? "" : report.patient().firstName();
    }

    @Override
    public String getLastName() {
        return report == null ? "" : report.patient().lastName();
    }

    @Override
    public String getDOB() {
        return report == null ? "" : report.patient().dob();
    }

    @Override
    public String getAge() {
        String dob = getDOB();
        if (dob.length() < 10) {
            return "N/A";
        }
        try {
            LocalDate birthDate = LocalDate.parse(dob.substring(0, 10));
            LocalDate reference = parseReferenceDate(getServiceDate().isEmpty() ? getMsgDate() : getServiceDate());
            int years = Period.between(birthDate, reference).getYears();
            return years >= 0 ? String.valueOf(years) : "N/A";
        } catch (DateTimeParseException ignored) {
            return "N/A";
        }
    }

    @Override
    public String getSex() {
        return report == null ? "" : report.patient().sex();
    }

    @Override
    public String getHealthNum() {
        return report == null ? "" : report.patient().hin();
    }

    @Override
    public String getHealthNumVersion() {
        return report == null ? "" : report.patient().hinVersion();
    }

    @Override
    public String getHomePhone() {
        return homePhone;
    }

    @Override
    public String getWorkPhone() {
        return workPhone;
    }

    @Override
    public String getPatientAddress() {
        return patientAddress;
    }

    @Override
    public String getPatientCity() {
        return patientCity;
    }

    @Override
    public String getPatientProvince() {
        return patientProvince;
    }

    @Override
    public String getPatientPostal() {
        return patientPostal;
    }

    @Override
    public String getPatientLocation() {
        if (report == null) {
            return "";
        }
        if (report.reportingLab() != null && !report.reportingLab().displayLabel().isEmpty()) {
            return report.reportingLab().displayLabel();
        }
        if (report.orderingFacility() != null && !report.orderingFacility().displayLabel().isEmpty()) {
            return report.orderingFacility().displayLabel();
        }
        return "";
    }

    /**
     * When the first specimen was collected or received or, when no request states that, the time of the
     * first result. Blank when OLIS states none of them, as for a test that is only ordered.
     */
    @Override
    public String getServiceDate() {
        if (report != null) {
            for (TestRequestRecord req : report.testRequests()) {
                if (!req.specimenCollectedAt().isEmpty()) {
                    return req.specimenCollectedAt();
                }
                if (!req.specimenReceivedAt().isEmpty()) {
                    return req.specimenReceivedAt();
                }
            }
        }
        for (List<ObservationRecord> results : flatObxByOrder) {
            for (ObservationRecord result : results) {
                // Z is information sent with the order, for example the patient's weight.
                if (!result.observationTimestamp().isEmpty() && !"Z".equals(result.resultStatus())) {
                    return result.observationTimestamp();
                }
            }
        }
        return "";
    }

    @Override
    public String getRequestDate(int i) {
        if (i >= 0 && i < obrRequestDates.size() && !obrRequestDates.get(i).isEmpty()) {
            return obrRequestDates.get(i);
        }
        return getSpecimenCollectedDate(i);
    }

    @Override
    public String getOrderStatus() {
        if (report == null) {
            return "";
        }
        return report.reportStatus().toHl7Code();
    }

    @Override
    public int getOBXFinalResultCount() {
        return report == null ? 0 : report.finalObservationCount();
    }

    @Override
    public String getClientRef() {
        if (report == null) {
            return "";
        }
        if (report.orderingProvider() != null && !report.orderingProvider().identifier().isEmpty()) {
            return report.orderingProvider().identifier();
        }
        if (report.orderingFacility() != null) {
            return report.orderingFacility().identifier();
        }
        return "";
    }

    @Override
    public String getAccessionNum() {
        return report == null ? "" : report.accessionNumber();
    }

    @Override
    public String getDocName() {
        if (report == null || report.orderingProvider() == null) {
            return "";
        }
        return report.orderingProvider().formattedName();
    }

    @Override
    public String getCCDocs() {
        if (report == null || report.copiedToProviders().isEmpty()) {
            return "";
        }
        List<String> names = new ArrayList<>();
        for (PractitionerInfo p : report.copiedToProviders()) {
            String formatted = p.formattedName();
            if (!formatted.isEmpty()) {
                names.add(formatted);
            }
        }
        return String.join(", ", names);
    }

    @Override
    public ArrayList<String> getDocNums() {
        Set<String> nums = new LinkedHashSet<>();
        if (report != null) {
            if (report.orderingProvider() != null && !report.orderingProvider().identifier().isEmpty()) {
                nums.add(report.orderingProvider().identifier());
            }
            for (PractitionerInfo cc : report.copiedToProviders()) {
                if (!cc.identifier().isEmpty()) {
                    nums.add(cc.identifier());
                }
            }
        }
        return new ArrayList<>(nums);
    }

    @Override
    public String audit() {
        return "";
    }

    @Override
    public String getFillerOrderNumber() {
        return report == null ? "" : report.fillerOrderNumber();
    }

    @Override
    public String getNteForOBX(int i, int j) {
        ObservationRecord obs = observationAt(i, j);
        if (obs == null || isResultWithheld(i, j) || obs.observationNotes().isEmpty()) {
            return "";
        }
        return String.join("\n", obs.observationNotes());
    }

    @Override
    public String getNteForPID() {
        if (report == null) {
            return "";
        }
        PatientSnapshot patient = report.patient();
        List<String> lines = new ArrayList<>();
        if (!patient.patientLevelBlocked() || report.overrideApplied()) {
            lines.addAll(patient.patientNotes());
        }
        for (ConsentWarning warning : report.consentWarnings()) {
            String formatted = warning.code().isEmpty()
                    ? warning.canonicalNotice()
                    : "[OLIS " + warning.code() + "] " + warning.canonicalNotice();
            if (!formatted.isEmpty() && !lines.contains(formatted)) {
                lines.add(formatted);
            }
        }
        return String.join("\n", lines);
    }

    private OlisNomenclatureLoaderService resolveNomenclatureService() {
        if (explicitNomenclatureService != null) {
            return explicitNomenclatureService;
        }
        try {
            BeanFactory bf = SpringUtils.getBeanFactory();
            if (bf != null && bf.containsBean("olisNomenclatureLoaderService")) {
                return bf.getBean("olisNomenclatureLoaderService", OlisNomenclatureLoaderService.class);
            }
        } catch (RuntimeException ignored) {
            // Standalone parser invocation without active Spring context degrades gracefully
        }
        return null;
    }

    private static final class RawObxRef {
        final String code;
        final String subId;
        final int wireIndex;
        String sortKey = "";

        RawObxRef(String code, String subId, int wireIndex) {
            this.code = code;
            this.subId = subId;
            this.wireIndex = wireIndex;
        }
    }

    private static final class RawObrSlice {
        String placerOrder = "";
        String fillerOrder = "";
        String requestCode = "";
        String requestDate = "";
        final List<RawObxRef> obxRefs = new ArrayList<>();
    }

    private List<RawObrSlice> extractSupplementaryFields(String hl7Body) {
        this.homePhone = "";
        this.workPhone = "";
        this.patientAddress = "";
        this.patientCity = "";
        this.patientProvince = "";
        this.patientPostal = "";
        OlisHl7Layout layout = OlisHl7Layout.PUBLISHED;
        List<RawObrSlice> rawObrSlices = new ArrayList<>();
        RawObrSlice currentSlice = null;
        int obxWireIndex = 0;

        String normalized = hl7Body.replace("\r\n", "\r").replace('\n', '\r');
        String[] lines = normalized.split("\r", -1);
        for (String line : lines) {
            if (line.isEmpty()) {
                continue;
            }
            String[] fields = line.split("\\|", -1);
            String seg = fields[0].trim().toUpperCase(Locale.ROOT);
            if ("MSH".equals(seg)) {
                layout = OlisHl7Layout.of(fields.length > 8 ? fields[8] : "",
                        fields.length > 11 ? fields[11] : "", fields.length > 20 ? fields[20] : "");
            } else if ("PID".equals(seg)) {
                if (fields.length > 11 && !fields[11].isEmpty()) {
                    String[] addr = fields[11].split("~", -1)[0].split("\\^", -1);
                    this.patientAddress = unescapeComponent(addr, 0);
                    this.patientCity = unescapeComponent(addr, 2);
                    this.patientProvince = unescapeComponent(addr, 3);
                    this.patientPostal = unescapeComponent(addr, 4);
                }
                if (fields.length > 13 && !fields[13].isEmpty()) {
                    this.homePhone = unescapeFirstComp(fields[13]);
                }
                if (fields.length > 14 && !fields[14].isEmpty()) {
                    this.workPhone = unescapeFirstComp(fields[14]);
                }
            } else if ("ORC".equals(seg)) {
                if (currentSlice == null || !currentSlice.requestCode.isEmpty() || !currentSlice.obxRefs.isEmpty()) {
                    currentSlice = new RawObrSlice();
                    rawObrSlices.add(currentSlice);
                }
                if (fields.length > 2 && !fields[2].isEmpty()) {
                    currentSlice.placerOrder = unescapeFirstComp(fields[2]);
                }
                if (fields.length > 3 && !fields[3].isEmpty()) {
                    currentSlice.fillerOrder = unescapeFirstComp(fields[3]);
                }
            } else if ("OBR".equals(seg)) {
                if (currentSlice == null || !currentSlice.requestCode.isEmpty() || !currentSlice.obxRefs.isEmpty()) {
                    currentSlice = new RawObrSlice();
                    rawObrSlices.add(currentSlice);
                }
                if (fields.length > 2 && !fields[2].isEmpty()) {
                    currentSlice.placerOrder = unescapeFirstComp(fields[2]);
                }
                if (fields.length > 3 && !fields[3].isEmpty()) {
                    currentSlice.fillerOrder = unescapeFirstComp(fields[3]);
                }
                if (fields.length > 4 && !fields[4].isEmpty()) {
                    currentSlice.requestCode = unescapeFirstComp(fields[4]);
                }
                String rawReqDate = fields.length > 6 ? fields[6].trim() : "";
                currentSlice.requestDate = formatOptionalDate(rawReqDate);
            } else if ("OBX".equals(seg)) {
                if (currentSlice == null) {
                    currentSlice = new RawObrSlice();
                    rawObrSlices.add(currentSlice);
                }
                String code = fields.length > 3 ? unescapeFirstComp(fields[3]) : "";
                String subId = fields.length > 4
                        ? OlisHl7EscapeCodec.unescape(fields[4], false).trim() : "";
                currentSlice.obxRefs.add(new RawObxRef(code, subId, obxWireIndex));
                obxWireIndex++;
            } else if ("ZBX".equals(seg) && layout != OlisHl7Layout.EARLIER_CARLOS_COPY
                    && fields.length > 2 && currentSlice != null && !currentSlice.obxRefs.isEmpty()) {
                currentSlice.obxRefs.getLast().sortKey = OlisHl7EscapeCodec.unescape(fields[2], false);
            }
        }
        return rawObrSlices;
    }

    private List<List<Segment>> alignObxSegmentsToOrders(
            List<TestRequestRecord> orders,
            List<List<ObservationRecord>> flattened,
            List<RawObrSlice> rawObrSlices) {
        boolean[] usedSlice = new boolean[rawObrSlices.size()];
        List<List<Segment>> aligned = new ArrayList<>(orders.size());
        List<String> requestDates = new ArrayList<>(orders.size());
        for (int i = 0; i < orders.size(); i++) {
            TestRequestRecord req = orders.get(i);
            List<ObservationRecord> orderObs = flattened.get(i);
            RawObrSlice slice = matchObrSlice(req, rawObrSlices, usedSlice, i);
            requestDates.add(slice == null ? "" : slice.requestDate);
            List<Segment> orderSegs = new ArrayList<>(orderObs.size());
            if (slice == null) {
                for (int j = 0; j < orderObs.size(); j++) {
                    orderSegs.add(null);
                }
            } else {
                // Results that share code and sub-id are told apart by their order alone.
                List<RawObxRef> obxRefs = OlisLaboratoryOrder.arrange(
                        slice.obxRefs, slice.obxRefs.stream().map(ref -> ref.sortKey).toList());
                boolean[] usedRef = new boolean[obxRefs.size()];
                for (int j = 0; j < orderObs.size(); j++) {
                    ObservationRecord obs = orderObs.get(j);
                    int refIdx = matchObxRef(obs, obxRefs, usedRef, j);
                    Segment seg = null;
                    if (refIdx >= 0) {
                        usedRef[refIdx] = true;
                        int wireIdx = obxRefs.get(refIdx).wireIndex;
                        if (wireIdx >= 0 && wireIdx < rawObxSegments.size()) {
                            seg = rawObxSegments.get(wireIdx);
                        }
                    }
                    orderSegs.add(seg);
                }
            }
            aligned.add(orderSegs);
        }
        this.obrRequestDates = requestDates;
        return aligned;
    }

    private static RawObrSlice matchObrSlice(
            TestRequestRecord req, List<RawObrSlice> slices, boolean[] used, int fallbackIdx) {
        for (int s = 0; s < slices.size(); s++) {
            RawObrSlice cand = slices.get(s);
            if (!used[s] && !cand.placerOrder.isEmpty() && req.placerOrderNumber().equals(cand.placerOrder)
                    && req.fillerOrderNumber().equals(cand.fillerOrder)
                    && req.requestCode().equals(cand.requestCode)) {
                used[s] = true;
                return cand;
            }
        }
        for (int s = 0; s < slices.size(); s++) {
            if (used[s]) {
                continue;
            }
            RawObrSlice cand = slices.get(s);
            boolean fillerMatches = !req.fillerOrderNumber().isEmpty()
                    && req.fillerOrderNumber().equals(cand.fillerOrder);
            boolean codeMatches = req.requestCode().isEmpty()
                    || req.requestCode().equals(cand.requestCode);
            if (fillerMatches && codeMatches) {
                used[s] = true;
                return cand;
            }
        }
        for (int s = 0; s < slices.size(); s++) {
            if (!used[s] && !req.requestCode().isEmpty()
                    && req.requestCode().equals(slices.get(s).requestCode)) {
                used[s] = true;
                return slices.get(s);
            }
        }
        if (fallbackIdx >= 0 && fallbackIdx < slices.size() && !used[fallbackIdx]) {
            used[fallbackIdx] = true;
            return slices.get(fallbackIdx);
        }
        for (int s = 0; s < slices.size(); s++) {
            if (!used[s]) {
                used[s] = true;
                return slices.get(s);
            }
        }
        return null;
    }

    private static int matchObxRef(
            ObservationRecord obs, List<RawObxRef> refs, boolean[] used, int fallbackIdx) {
        for (int r = 0; r < refs.size(); r++) {
            if (!used[r] && obs.observationCode().equals(refs.get(r).code)
                    && obs.subId().equals(refs.get(r).subId)) {
                return r;
            }
        }
        for (int r = 0; r < refs.size(); r++) {
            if (!used[r] && obs.observationCode().equals(refs.get(r).code)) {
                return r;
            }
        }
        if (fallbackIdx >= 0 && fallbackIdx < refs.size() && !used[fallbackIdx]) {
            return fallbackIdx;
        }
        for (int r = 0; r < refs.size(); r++) {
            if (!used[r]) {
                return r;
            }
        }
        return -1;
    }

    private static String formatOptionalDate(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String trimmed = raw.trim();
        String displayed = ObservationTime.display(trimmed);
        if (!displayed.isEmpty()) {
            return displayed;
        }
        // Strip trailing timezone offsets before digit extraction so offsets like -0400 never become seconds.
        String withoutZone = trimmed.replaceFirst("[+-]\\d{2}:?\\d{2}$", "");
        String digits = withoutZone.replaceAll("[^0-9]", "");
        if (digits.length() >= 14) {
            return digits.substring(0, 4) + "-" + digits.substring(4, 6) + "-" + digits.substring(6, 8)
                    + " " + digits.substring(8, 10) + ":" + digits.substring(10, 12) + ":" + digits.substring(12, 14);
        }
        if (digits.length() >= 12) {
            return digits.substring(0, 4) + "-" + digits.substring(4, 6) + "-" + digits.substring(6, 8)
                    + " " + digits.substring(8, 10) + ":" + digits.substring(10, 12);
        }
        if (digits.length() >= 8) {
            return digits.substring(0, 4) + "-" + digits.substring(4, 6) + "-" + digits.substring(6, 8);
        }
        return trimmed;
    }

    private static String unescapeComponent(String[] comps, int idx) {
        if (idx >= comps.length) {
            return "";
        }
        return OlisHl7EscapeCodec.unescape(comps[idx], false).trim();
    }

    private static String unescapeFirstComp(String field) {
        String first = field.split("~", -1)[0].split("\\^", -1)[0];
        return OlisHl7EscapeCodec.unescape(first, false).trim();
    }

    private static void flattenObservations(List<ObservationRecord> source, List<ObservationRecord> target) {
        for (ObservationRecord obs : source) {
            target.add(obs);
            flattenObservations(obs.childObservations(), target);
        }
    }

    private TestRequestRecord orderAt(int i) {
        if (report == null || i < 0 || i >= report.testRequests().size()) {
            return null;
        }
        return report.testRequests().get(i);
    }

    private ObservationRecord observationAt(int i, int j) {
        if (i < 0 || i >= flatObxByOrder.size()) {
            return null;
        }
        List<ObservationRecord> list = flatObxByOrder.get(i);
        if (j < 0 || j >= list.size()) {
            return null;
        }
        return list.get(j);
    }

    private static String mapPriorityCode(String raw) {
        String upper = raw.trim().toUpperCase(Locale.ROOT);
        return switch (upper) {
            case "S", "STAT" -> "S";
            case "A", "ASAP" -> "A";
            case "C", "CRITICAL" -> "C";
            case "L", "ALERT" -> "L";
            case "U", "UNCLAIMED" -> "U";
            default -> "";
        };
    }

    private static LocalDate parseReferenceDate(String serviceDate) {
        if (serviceDate != null && serviceDate.length() >= 10) {
            try {
                return LocalDate.parse(serviceDate.substring(0, 10));
            } catch (DateTimeParseException ignored) {
                // Fall back to current date
            }
        }
        return LocalDate.now();
    }

    private static String nonNull(String value) {
        return value == null ? "" : value;
    }
}
