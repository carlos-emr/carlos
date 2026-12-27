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

import ca.uhn.hl7v2.HL7Exception;
import ca.uhn.hl7v2.model.Group;
import ca.uhn.hl7v2.model.Message;
import ca.uhn.hl7v2.model.Segment;
import ca.uhn.hl7v2.model.Structure;
import ca.uhn.hl7v2.parser.DefaultModelClassFactory;
import ca.uhn.hl7v2.parser.PipeParser;
import ca.uhn.hl7v2.validation.impl.NoValidation;
import io.github.carlos_emr.carlos.integration.olis.nomenclature.OlisNomenclatureLoaderService;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.ConsentWarning;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.ObservationRecord;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.OrganizationInfo;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.ParentResult;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.PatientSnapshot;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.PractitionerInfo;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.ReportStatus;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.SourceTransport;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.TestRequestRecord;
import io.github.carlos_emr.carlos.integration.pcoi.PcoiConsentCodes;
import java.nio.charset.StandardCharsets;
import java.time.DateTimeException;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Clean-room parser for the HL7 v2.3.1 {@code ERP^Znn} answers that the Ontario Health OLIS Interface
 * Specification R01.33 publishes, and for the HL7 v2.5.1 {@code ORU^R01} copies that CARLOS stores.
 * {@link OlisHl7Layout} tells them apart.
 *
 * <p>Uses HAPI HL7 v2.5.1 ({@code ca.uhn.hapi:hapi-structures-v251:2.6.0}) with
 * {@link NoValidation} and safe {@link DefaultModelClassFactory} so custom OLIS Z-segments
 * ({@code ZBR}, {@code ZPD}, {@code ZPR}, {@code ZRP}, {@code ZBX}, {@code ZCT}) parse cleanly
 * without runtime failure, while preserving exact segment transmission order for contextual
 * attachment of {@code NTE} comments and Z-segment metadata.</p>
 *
 * @since 2026-12-20
 */
public class OlisHl7v251ResponseParser {

    /** Strict maximum HL7 ER7 message payload size (10 MiB). */
    public static final int MAX_HL7_PAYLOAD_BYTES = 10 * 1024 * 1024;

    /**
     * CARLOS-only segment {@code ZRS|1|status} with the {@link ReportStatus} of the whole report. A copy that
     * CARLOS wrote has it when the requests and results alone would be read as another status. OLIS has no
     * segment of this name.
     */
    static final String REPORT_STATUS_SEGMENT = "ZRS";

    private static final int MAX_SEGMENTS = 100_000;

    /** Laboratories send the offset of their own site, and north-western Ontario keeps Central Time. */
    private static final Pattern TIME_WITH_OFFSET = Pattern.compile("(\\d{12}(?:\\d{2})?)(?:\\.\\d*)?([+-]\\d{4})");

    private static final DateTimeFormatter HL7_TIME_WITH_OFFSET =
            DateTimeFormatter.ofPattern("uuuuMMddHHmmssxx").withResolverStyle(ResolverStyle.STRICT);

    private static final DateTimeFormatter CLINIC_TIME = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss");

    private static final Pattern SAFE_CODE_TOKEN = Pattern.compile("^[A-Za-z0-9._-]{1,32}$");

    private final OlisNomenclatureLoaderService nomenclatureService;

    /**
     * An error or warning in the words of OLIS. The text can repeat a value of the query, so it is for the person who
     * asked and never for a log.
     *
     * @param code String {@code ERR-1.4.1}
     * @param text String {@code ERR-1.4.2}, empty if OLIS gives none
     */
    public record ReportedError(String code, String text) {

        @Override
        public String toString() {
            return "ReportedError[code=" + code + "]";
        }
    }

    /**
     * Aggregated result of parsing an OLIS {@code ERP^Znn} or {@code ORU^R01} payload.
     *
     * @param acknowledgementCode String {@code MSA-1} acknowledgement code (e.g. {@code AA}, {@code AE})
     * @param queryResponseStatus String {@code QAK-2} status (e.g. {@code OK}, {@code NF}, {@code AE})
     * @param errors              List&lt;ReportedError&gt; errors and warnings from {@code ERR} segments, each once
     * @param consentWarnings     List&lt;ConsentWarning&gt; OLIS {@code 320}/{@code 920} consent warnings
     * @param continuationPointer String {@code DSC-1} continuation pointer for multi-page polling (nullable)
     * @param reports             List&lt;OlisNormalizedReport&gt; normalized reports parsed from the message
     * @param obxSegments         List&lt;Segment&gt; HAPI {@code OBX} segments in wire order (for {@code ED} support)
     */
    public record OlisHl7ParseResult(
            String acknowledgementCode,
            String queryResponseStatus,
            List<ReportedError> errors,
            List<ConsentWarning> consentWarnings,
            String continuationPointer,
            List<OlisNormalizedReport> reports,
            List<Segment> obxSegments) {

        /** Defensive copies. */
        public OlisHl7ParseResult {
            acknowledgementCode = acknowledgementCode == null ? "" : acknowledgementCode;
            queryResponseStatus = queryResponseStatus == null ? "" : queryResponseStatus;
            errors = errors == null ? List.of() : List.copyOf(errors);
            consentWarnings = consentWarnings == null ? List.of() : List.copyOf(consentWarnings);
            reports = reports == null ? List.of() : List.copyOf(reports);
            obxSegments = obxSegments == null ? List.of() : List.copyOf(obxSegments);
        }

        /**
         * Lists the codes of the errors and warnings.
         *
         * @return List&lt;String&gt; non-PHI codes in the order of the message, each once
         */
        public List<String> errorCodes() {
            return errors.stream().map(ReportedError::code).distinct().toList();
        }
    }

    /**
     * Constructs a standalone OLIS HL7 parser without nomenclature DB lookups.
     */
    public OlisHl7v251ResponseParser() {
        this(null);
    }

    /**
     * Constructs an OLIS HL7 parser with optional runtime nomenclature enrichment.
     *
     * @param nomenclatureService OlisNomenclatureLoaderService optional TR/LOINC lookup (nullable)
     */
    public OlisHl7v251ResponseParser(OlisNomenclatureLoaderService nomenclatureService) {
        this.nomenclatureService = nomenclatureService;
    }

    /**
     * Parses an OLIS {@code ERP^Znn} or {@code ORU^R01} ER7 payload into normalized
     * reports, acknowledgement/error metadata, consent warnings, and {@code DSC} continuation pointer.
     *
     * @param hl7Payload String raw HL7 ER7 message
     * @return OlisHl7ParseResult parsed response structure
     * @throws OlisParseException if payload is empty, oversized, or lacks a valid {@code MSH} segment
     */
    public OlisHl7ParseResult parse(String hl7Payload) {
        return parse(hl7Payload, false);
    }

    /**
     * Parses a message as {@link #parse(String)} does.
     *
     * @param hl7Payload      String raw HL7 v2.5.1 ER7 message
     * @param patientsLeftOut boolean {@code true} if patients of the original message were left out of this one
     */
    OlisHl7ParseResult parse(String hl7Payload, boolean patientsLeftOut) {
        if (hl7Payload == null || hl7Payload.isBlank()) {
            throw new OlisParseException("OLIS_HL7_EMPTY_PAYLOAD", "HL7 payload must not be empty");
        }
        byte[] bytes = hl7Payload.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_HL7_PAYLOAD_BYTES) {
            throw new OlisParseException(
                    "OLIS_HL7_PAYLOAD_TOO_LARGE",
                    "HL7 payload exceeds maximum allowed size");
        }

        String normalizedEr7 = normalizeLineEndings(hl7Payload);
        List<String> rawSegments = splitSegments(normalizedEr7);
        if (rawSegments.isEmpty() || !rawSegments.get(0).startsWith("MSH")) {
            throw new OlisParseException("OLIS_HL7_MISSING_MSH", "HL7 message must begin with MSH segment");
        }
        if (rawSegments.size() > MAX_SEGMENTS) {
            throw new OlisParseException("OLIS_HL7_SEGMENT_LIMIT", "HL7 message exceeds segment count limit");
        }

        // Parse with HAPI HL7 v2.5.1 PipeParser (NoValidation + DefaultModelClassFactory)
        Message hapiMessage = parseWithHapi(normalizedEr7);
        List<Segment> obxSegments = new ArrayList<>();
        if (hapiMessage != null) {
            collectSegments(hapiMessage, "OBX", obxSegments);
        }

        String fieldSep = rawSegments.get(0).length() > 3 ? rawSegments.get(0).substring(3, 4) : "|";
        String fieldSepRegex = Pattern.quote(fieldSep);

        String msaCode = "";
        String qakStatus = "";
        String dscPointer = null;
        String mshTimestamp = "";
        OrganizationInfo mshSendingFacility = null;
        Set<ReportedError> errors = new LinkedHashSet<>();
        Set<String> consentWarningCodes = new LinkedHashSet<>();
        List<ConsentWarning> envelopeWarnings = new ArrayList<>();
        OlisHl7Layout layout = OlisHl7Layout.PUBLISHED;

        // Accumulate per-patient report builders so multi-patient polling responses split cleanly
        List<PatientBuilder> patients = new ArrayList<>();
        PatientBuilder currentPatient = null;
        OrderBuilder currentOrder = null;
        ObsBuilder currentObs = null;
        String currentContext = "HEADER";

        for (String line : rawSegments) {
            String[] fields = line.split(fieldSepRegex, -1);
            String segId = fields[0].trim().toUpperCase(Locale.ROOT);
            switch (segId) {
                case "MSH" -> {
                    // MSH-1 is the separator itself, so MSH-n is at index n - 1.
                    layout = OlisHl7Layout.of(field(fields, 8), field(fields, 11), field(fields, 20));
                    mshTimestamp = normalizeHl7Timestamp(field(fields, 6));
                    String sendingFac = field(fields, 3);
                    if (!sendingFac.isEmpty()) {
                        String[] comps = sendingFac.split("\\^", -1);
                        String name = OlisHl7EscapeCodec.unescape(component(comps, 0), false);
                        String id = OlisHl7EscapeCodec.unescape(component(comps, 1), false);
                        mshSendingFacility = new OrganizationInfo(id.isEmpty() ? name : id, name, "REPORTING");
                    }
                    currentContext = "HEADER";
                }
                case "MSA" -> {
                    msaCode = field(fields, 1).trim().toUpperCase(Locale.ROOT);
                    currentContext = "HEADER";
                }
                case "QAK" -> {
                    qakStatus = field(fields, 2).trim().toUpperCase(Locale.ROOT);
                    currentContext = "HEADER";
                }
                case "ERR" -> {
                    extractErrors(fields, errors, consentWarningCodes, envelopeWarnings);
                    currentContext = "HEADER";
                }
                case "DSC" -> {
                    String pointer = field(fields, 1).trim();
                    if (!pointer.isEmpty()) {
                        dscPointer = pointer;
                    }
                    currentContext = "HEADER";
                }
                case "PID" -> {
                    currentPatient = parsePid(fields, mshTimestamp, mshSendingFacility);
                    patients.add(currentPatient);
                    currentOrder = null;
                    currentObs = null;
                    currentContext = "PID";
                }
                case "ZPD" -> {
                    if (currentPatient != null) {
                        if (layout == OlisHl7Layout.EARLIER_CARLOS_COPY) {
                            applyEarlierZpd(currentPatient, fields);
                        } else {
                            applyZpd(layout, currentPatient, fields);
                        }
                    }
                }
                case "PV1" -> {
                    if (currentPatient != null) {
                        PractitionerInfo attending = parseXcn(field(fields, 7));
                        PractitionerInfo admitting = parseXcn(field(fields, 17));
                        if (attending != null) {
                            currentPatient.attendingProvider = attending;
                        }
                        if (admitting != null) {
                            currentPatient.admittingProvider = admitting;
                        }
                    }
                }
                case "ZPR" -> {
                    if (currentPatient != null) {
                        applyZpr(currentPatient, fields);
                    }
                }
                case "ZRP" -> {
                    OrganizationInfo reporting = parseOrgField(field(fields, 2), field(fields, 1), "REPORTING");
                    if (reporting != null) {
                        if (currentPatient != null) {
                            currentPatient.reportingLab = reporting;
                        } else {
                            mshSendingFacility = reporting;
                        }
                    }
                }
                case REPORT_STATUS_SEGMENT -> {
                    if (currentPatient != null) {
                        currentPatient.reportStatus = ReportStatus.fromFhirStatus(field(fields, 2));
                    }
                }
                case "ORC" -> {
                    currentPatient = ensurePatient(patients, currentPatient, mshTimestamp, mshSendingFacility);
                    currentOrder = ensurePendingOrder(currentPatient);
                    applyOrc(currentPatient, currentOrder, fields);
                    currentObs = null;
                    currentContext = "ORC";
                }
                case "OBR" -> {
                    currentPatient = ensurePatient(patients, currentPatient, mshTimestamp, mshSendingFacility);
                    if (currentOrder == null || currentOrder.obrPopulated) {
                        currentOrder = new OrderBuilder();
                        currentPatient.orders.add(currentOrder);
                    }
                    applyObr(layout, currentPatient, currentOrder, fields);
                    currentObs = null;
                    currentContext = "OBR";
                }
                case "ZBR" -> {
                    if (currentPatient != null && currentOrder != null) {
                        applyZbr(layout, currentOrder, fields);
                    }
                }
                case "ZCT" -> {
                    if (currentPatient != null && currentOrder != null) {
                        applyZct(currentPatient, currentOrder, fields);
                    }
                }
                case "OBX" -> {
                    currentPatient = ensurePatient(patients, currentPatient, mshTimestamp, mshSendingFacility);
                    if (currentOrder == null) {
                        currentOrder = new OrderBuilder();
                        currentPatient.orders.add(currentOrder);
                    }
                    currentObs = parseObx(fields, currentPatient, currentOrder);
                    currentOrder.observations.add(currentObs);
                    currentContext = "OBX";
                }
                case "ZBX" -> {
                    if (layout == OlisHl7Layout.EARLIER_CARLOS_COPY) {
                        applyEarlierZbx(fields, currentPatient, currentOrder, currentObs,
                                consentWarningCodes, envelopeWarnings);
                    } else if (currentObs != null) {
                        currentObs.sortKey = OlisHl7EscapeCodec.unescape(field(fields, 2), false);
                    }
                }
                case OlisHl7Layout.CONSENT_STATE_SEGMENT -> {
                    // Only a copy CARLOS wrote may say that a result was withheld or released by an override.
                    if (layout == OlisHl7Layout.CARLOS_COPY && currentPatient != null) {
                        boolean withheld = "Y".equals(field(fields, 2));
                        boolean override = "Y".equals(field(fields, 3));
                        if (currentOrder == null) {
                            currentPatient.patientLevelBlocked = withheld;
                            currentPatient.overrideApplied = override;
                        } else {
                            applyConsentState(withheld, override, currentPatient, currentOrder, currentObs,
                                    consentWarningCodes, envelopeWarnings);
                        }
                    }
                }
                case "NTE" -> {
                    String comment = parseNteComment(fields);
                    if (!comment.isEmpty()) {
                        if ("OBX".equals(currentContext) && currentObs != null) {
                            currentObs.notes.add(comment);
                        } else if (("OBR".equals(currentContext) || "ORC".equals(currentContext))
                                && currentOrder != null) {
                            currentOrder.notes.add(comment);
                        } else if (currentPatient != null) {
                            currentPatient.patientNotes.add(comment);
                        }
                    }
                }
                default -> {
                    // Preserve tolerance for auxiliary OLIS segments (e.g., QPD, RCP, ZDD)
                }
            }
        }

        // OLIS leaves out what it may not release. What it does return with a 320 or 920 warning, or with
        // a block mark, was released to a practitioner named on the order and must stay readable. A copy
        // written by CARLOS marks what it withholds on its own patient, request or result.
        List<ConsentWarning> sharedWarnings = envelopeWarnings;
        if (patients.size() > 1 || patientsLeftOut) {
            // A 320 or 920 warning speaks of one patient or test request: with several, only their own mark says which one.
            sharedWarnings = envelopeWarnings.stream()
                    .filter(w -> !PcoiConsentCodes.OLIS_PATIENT_BLOCK_CODE.equals(w.code())
                            && !PcoiConsentCodes.OLIS_TEST_REQUEST_BLOCK_CODE.equals(w.code()))
                    .toList();
        }
        int totalEstimatedReports = 0;
        for (PatientBuilder pb : patients) {
            totalEstimatedReports += pb.estimatedReportCount();
        }
        List<OlisNormalizedReport> reports = new ArrayList<>(Math.max(patients.size(), totalEstimatedReports));
        String rawForSingle = totalEstimatedReports == 1 ? normalizedEr7 : "";
        List<ConsentWarning> allWarnings = envelopeWarnings;
        for (PatientBuilder pb : patients) {
            reports.addAll(pb.buildReports(withPatientBlockWarning(sharedWarnings, pb), rawForSingle));
            allWarnings = withPatientBlockWarning(allWarnings, pb);
        }

        return new OlisHl7ParseResult(
                msaCode,
                qakStatus,
                new ArrayList<>(errors),
                allWarnings,
                dscPointer,
                reports,
                obxSegments);
    }

    /**
     * Convenience helper parsing a single {@code ORU^R01} report.
     *
     * @param er7 String raw HL7 ER7 report text
     * @return OlisNormalizedReport first normalized report
     * @throws OlisParseException if payload contains no parseable report
     */
    public OlisNormalizedReport parseSingleReport(String er7) {
        OlisHl7ParseResult result = parse(er7);
        if (result.reports().isEmpty()) {
            throw new OlisParseException("OLIS_HL7_NO_REPORT", "HL7 message did not contain a laboratory report");
        }
        return result.reports().get(0);
    }

    private Message parseWithHapi(String normalizedEr7) {
        try {
            PipeParser parser = new PipeParser(new DefaultModelClassFactory());
            parser.setValidationContext(new NoValidation());
            return parser.parse(normalizedEr7);
        } catch (HL7Exception e) {
            // Do not expose raw HL7 message text in exception or log
            throw new OlisParseException(
                    "OLIS_HL7_SYNTAX_ERROR",
                    "HL7 message failed structural parsing");
        }
    }

    private static void collectSegments(Group group, String targetName, List<Segment> out) {
        for (String name : group.getNames()) {
            try {
                Structure[] structures = group.getAll(name);
                for (Structure s : structures) {
                    if (s instanceof Segment seg) {
                        if (targetName.equals(seg.getName())) {
                            out.add(seg);
                        }
                    } else if (s instanceof Group childGroup) {
                        collectSegments(childGroup, targetName, out);
                    }
                }
            } catch (HL7Exception ignored) {
                // Skip non-populated optional repetitions
            }
        }
    }

    private PatientBuilder parsePid(String[] fields, String mshTimestamp, OrganizationInfo mshFacility) {
        PatientBuilder pb = new PatientBuilder();
        pb.issuedTimestamp = mshTimestamp;
        pb.reportingLab = mshFacility;

        // PID-3 patient identifier list (HIN + MRN)
        String pid3 = field(fields, 3);
        if (!pid3.isEmpty()) {
            for (String rep : pid3.split("~", -1)) {
                String[] c = rep.split("\\^", -1);
                String val = OlisHl7EscapeCodec.unescape(component(c, 0), false).trim();
                String auth = OlisHl7EscapeCodec.unescape(component(c, 3), false).trim();
                String idType = OlisHl7EscapeCodec.unescape(component(c, 4), false).trim().toUpperCase(Locale.ROOT);
                // OLIS sends the version code in PID-3.11. CARLOS writes it in PID-3.6, which OLIS never fills.
                String extraVer = component(c, component(c, 10).isBlank() ? 5 : 10);
                if (val.isEmpty()) {
                    continue;
                }
                // A hospital record number (MR) can have ten digits too: only a number without a type is judged by them.
                if ("JHN".equals(idType) || "HC".equals(idType) || "OHIP".equals(idType)
                        || (idType.isEmpty() && pb.hin.isEmpty() && isLikelyHin(val))) {
                    String previousNumber = pb.hin;
                    extractHinAndVersion(val, extraVer, pb);
                    String issuer = provinceOf(component(c, 8), auth);
                    if (!issuer.isEmpty() || !pb.hin.equals(previousNumber)) {
                        pb.hinProvince = issuer;
                    }
                } else if ("MR".equals(idType) || pb.mrn.isEmpty()) {
                    pb.mrn = val;
                    pb.mrnAuth = auth;
                }
            }
        }

        // PID-2 fallback HIN
        if (pb.hin.isEmpty()) {
            String pid2 = field(fields, 2);
            if (!pid2.isEmpty()) {
                String[] c = pid2.split("\\^", -1);
                String val = OlisHl7EscapeCodec.unescape(component(c, 0), false).trim();
                if (!val.isEmpty()) {
                    extractHinAndVersion(val, "", pb);
                    pb.hinProvince = provinceOf(component(c, 8), OlisHl7EscapeCodec.unescape(component(c, 3), false));
                }
            }
        }

        // PID-19 SSN / Ontario HIN + Version fallback (OSCAR 19 convention)
        String pid19 = field(fields, 19).trim();
        if (!pid19.isEmpty()) {
            String cleaned = OlisHl7EscapeCodec.unescape(pid19, false).replaceAll("\\s+", "");
            if (pb.hin.isEmpty()) {
                extractHinAndVersion(cleaned, "", pb);
            } else if (pb.hinVersion.isEmpty() && cleaned.length() == pb.hin.length() + 2
                    && cleaned.startsWith(pb.hin)) {
                pb.hinVersion = cleaned.substring(pb.hin.length()).toUpperCase(Locale.ROOT);
            }
        }

        // PID-5 patient name (last^first^middle)
        String pid5 = field(fields, 5);
        if (!pid5.isEmpty()) {
            String firstRep = pid5.split("~", -1)[0];
            String[] c = firstRep.split("\\^", -1);
            pb.lastName = OlisHl7EscapeCodec.unescape(component(c, 0), false).trim();
            pb.firstName = OlisHl7EscapeCodec.unescape(component(c, 1), false).trim();
            pb.middleName = OlisHl7EscapeCodec.unescape(component(c, 2), false).trim();
        }

        pb.dob = normalizeHl7Date(field(fields, 7));
        pb.sex = OlisHl7EscapeCodec.unescape(field(fields, 8), false).trim().toUpperCase(Locale.ROOT);
        return pb;
    }

    private static void extractHinAndVersion(String raw, String explicitVersion, PatientBuilder pb) {
        String compact = PatientSnapshot.canonicalHin(raw);
        // Twelve digits are a whole number, as Newfoundland and Labrador issues them.
        if (compact.matches("\\d{10}[A-Za-z]{2}")) {
            pb.hin = compact.substring(0, 10);
            pb.hinVersion = compact.substring(10).toUpperCase(Locale.ROOT);
        } else {
            pb.hin = compact;
            pb.hinVersion = OlisHl7EscapeCodec.unescape(explicitVersion, false).trim().toUpperCase(Locale.ROOT);
        }
    }

    /** OLIS uses the assigning jurisdiction (CX.9), CARLOS the authority's namespace (CX.4.1). */
    private static String provinceOf(String jurisdiction, String authority) {
        String code = OlisHl7EscapeCodec.unescape(jurisdiction.split("&", -1)[0], false);
        if (code.isBlank()) {
            String namespace = authority.split("&", -1)[0].trim();
            if (namespace.matches("(?i)(?:CA-)?[a-z]{2}")) {
                code = namespace.substring(namespace.length() - 2);
            }
        }
        return code.trim().toUpperCase(Locale.ROOT);
    }

    private static boolean isLikelyHin(String val) {
        String compact = val.replaceAll("\\s+", "");
        return compact.length() >= 10
                && compact.substring(0, 10).chars().allMatch(Character::isDigit);
    }

    private static List<ConsentWarning> withPatientBlockWarning(List<ConsentWarning> warnings, PatientBuilder pb) {
        if (!pb.blockMarked || warnings.stream()
                .anyMatch(w -> PcoiConsentCodes.OLIS_PATIENT_BLOCK_CODE.equals(w.code()))) {
            return warnings;
        }
        List<ConsentWarning> extended = new ArrayList<>(warnings);
        extended.add(new ConsentWarning(
                PcoiConsentCodes.OLIS_PATIENT_BLOCK_CODE, PcoiConsentCodes.OLIS_BLOCK_920_NOTICE));
        return extended;
    }

    /** {@code ZPD-3} is the Patient Consent Block-All indicator. */
    private static void applyZpd(OlisHl7Layout layout, PatientBuilder pb, String[] fields) {
        if ("Y".equals(field(fields, 3).trim())) {
            pb.blockMarked = true;
            // A CARLOS copy marks each request in its own ZBR-1.
            pb.markAllRequests = layout == OlisHl7Layout.PUBLISHED;
        }
    }

    private static void applyEarlierZpd(PatientBuilder pb, String[] fields) {
        String blockIndicator = field(fields, 2).trim().toUpperCase(Locale.ROOT);
        String overrideIndicator = field(fields, 3).trim().toUpperCase(Locale.ROOT);
        if ("Y".equals(blockIndicator) || "TRUE".equals(blockIndicator) || "1".equals(blockIndicator)
                || "BLOCKED".equals(blockIndicator)) {
            pb.patientLevelBlocked = true;
            pb.blockMarked = true;
        }
        if ("Y".equals(overrideIndicator) || "TRUE".equals(overrideIndicator) || "1".equals(overrideIndicator)) {
            pb.overrideApplied = true;
        }
    }

    private static void applyZpr(PatientBuilder pb, String[] fields) {
        PractitionerInfo extra = parseXcn(field(fields, 2));
        if (extra == null) {
            extra = parseXcn(field(fields, 3));
        }
        if (extra != null && pb.orderingProvider == null) {
            pb.orderingProvider = extra;
        }
    }

    private void applyOrc(PatientBuilder pb, OrderBuilder order, String[] fields) {
        String placerOrder = firstComponent(field(fields, 2));
        String fillerOrder = firstComponent(field(fields, 3));
        String placerGroup = firstComponent(field(fields, 4));
        if (!placerOrder.isEmpty()) {
            order.placerOrderNumber = placerOrder;
        }
        if (!fillerOrder.isEmpty()) {
            order.fillerOrderNumber = fillerOrder;
            if (pb.fillerOrderNumber.isEmpty()) {
                pb.fillerOrderNumber = fillerOrder;
            }
        }
        if (!placerGroup.isEmpty()) {
            order.placerGroupNumber = placerGroup;
            order.placerGroupAssigner = EntityId.parse(field(fields, 4), "\\^").authority();
            if (pb.placerGroupNumber.isEmpty()) {
                pb.placerGroupNumber = placerGroup;
            }
        }
        PractitionerInfo orcOrdering = parseXcn(field(fields, 12));
        if (orcOrdering != null && order.orderingProvider == null) {
            order.orderingProvider = orcOrdering;
        }
        String orderingFac = field(fields, 21);
        if (!orderingFac.isEmpty() && order.orderingFacility == null) {
            order.orderingFacility = parseOrgField(orderingFac, "", "ORDERING_FACILITY");
        }
    }

    private void applyObr(OlisHl7Layout layout, PatientBuilder pb, OrderBuilder order, String[] fields) {
        order.obrPopulated = true;
        String placerOrder = firstComponent(field(fields, 2));
        String fillerOrder = firstComponent(field(fields, 3));
        order.placerEntity = EntityId.parse(field(fields, 2), "\\^");
        order.fillerEntity = EntityId.parse(field(fields, 3), "\\^");
        order.parentLink = ParentLink.parse(field(fields, 26), field(fields, 29));
        if (!placerOrder.isEmpty()) {
            order.placerOrderNumber = placerOrder;
        }
        if (!fillerOrder.isEmpty()) {
            order.fillerOrderNumber = fillerOrder;
            if (pb.fillerOrderNumber.isEmpty()) {
                pb.fillerOrderNumber = fillerOrder;
            }
        }

        // OBR-4 Universal Service ID (code^name^system)
        String obr4 = field(fields, 4);
        if (!obr4.isEmpty()) {
            String[] c = obr4.split("\\^", -1);
            order.requestCode = OlisHl7EscapeCodec.unescape(component(c, 0), false).trim();
            String rawName = OlisHl7EscapeCodec.unescape(component(c, 1), false).trim();
            order.codingSystem = OlisHl7EscapeCodec.unescape(component(c, 2), false).trim();
            order.requestName = enrichRequestName(order.requestCode, rawName);
        }

        order.priority = OlisHl7EscapeCodec.unescape(field(fields, 5), false).trim();
        order.specimenCollectedAt = normalizeHl7Timestamp(field(fields, 7));
        order.specimenReceivedAt = normalizeHl7Timestamp(field(fields, 14));

        String obr15 = field(fields, 15);
        if (!obr15.isEmpty()) {
            String[] c = obr15.split("\\^", -1);
            order.specimenType = codedText(component(c, 0), "&");
            // The site modifier is component 5; the earlier copies kept the site in component 2.
            order.specimenSourceSite = codedText(
                    component(c, layout == OlisHl7Layout.EARLIER_CARLOS_COPY ? 1 : 4), "&");
        }
        order.notes.addAll(OlisNormalizedReport.collectorComment(codedText(field(fields, 39), "\\^")));

        PractitionerInfo obrOrdering = parseXcn(field(fields, 16));
        if (obrOrdering != null) {
            order.orderingProvider = obrOrdering;
        }

        String lastUpdated = normalizeHl7Timestamp(field(fields, 22));
        if (!lastUpdated.isEmpty()) {
            order.lastUpdatedTimestamp = lastUpdated;
        }

        String discipline = OlisHl7EscapeCodec.unescape(field(fields, 24), false).trim();
        if (!discipline.isEmpty() && order.discipline.isEmpty()) {
            order.discipline = discipline;
        }

        String status = OlisHl7EscapeCodec.unescape(field(fields, 25), false).trim().toUpperCase(Locale.ROOT);
        if (!status.isEmpty()) {
            order.resultStatus = status;
        }

        // OBR-28 Result Copies To (repeating XCN)
        String obr28 = field(fields, 28);
        if (!obr28.isEmpty()) {
            for (String rep : obr28.split("~", -1)) {
                PractitionerInfo cc = parseXcn(rep);
                if (cc != null) {
                    order.copiedToProviders.add(cc);
                }
            }
        }
    }

    private static void applyZbr(OlisHl7Layout layout, OrderBuilder order, String[] fields) {
        boolean earlier = layout == OlisHl7Layout.EARLIER_CARLOS_COPY;
        // ZBR-1 is the Test Request Blocking Indicator; the earlier copies kept a set id there.
        order.blockMarked = !earlier && "Y".equals(field(fields, 1).trim());
        order.sortKey = earlier ? "" : OlisHl7EscapeCodec.unescape(field(fields, 11), false);
        OrganizationInfo collecting = parseOrgField(field(fields, earlier ? 2 : 3), "", "COLLECTING");
        OrganizationInfo performing = parseOrgField(field(fields, earlier ? 3 : 6), "", "PERFORMING");
        OrganizationInfo reporting = parseOrgField(field(fields, 4), "", "REPORTING");
        OrganizationInfo destination = parseOrgField(field(fields, earlier ? 5 : 8), "", "DESTINATION");
        if (collecting != null) {
            order.collectingLabName = collecting.displayLabel();
            if (order.collectingLab == null) {
                order.collectingLab = collecting;
            }
        }
        if (performing != null) {
            order.performingLabName = performing.displayLabel();
            if (order.performingLab == null) {
                order.performingLab = performing;
            }
        }
        if (reporting != null) {
            order.reportingLab = reporting;
        }
        if (destination != null && order.destinationLab == null) {
            order.destinationLab = destination;
        }
    }

    private static void applyZct(PatientBuilder pb, OrderBuilder order, String[] fields) {
        String collected = normalizeHl7Timestamp(field(fields, 2));
        if (order.specimenCollectedAt.isEmpty() && !collected.isEmpty()) {
            order.specimenCollectedAt = collected;
        }
        OrganizationInfo transferOrg = parseOrgField(field(fields, 3), "", "COLLECTING");
        if (transferOrg != null && order.collectingLab == null) {
            order.collectingLab = transferOrg;
            if (order.collectingLabName.isEmpty()) {
                order.collectingLabName = transferOrg.displayLabel();
            }
        }
    }

    private ObsBuilder parseObx(String[] fields, PatientBuilder pb, OrderBuilder order) {
        ObsBuilder obs = new ObsBuilder();
        obs.valueType = OlisHl7EscapeCodec.unescape(field(fields, 2), false).trim().toUpperCase(Locale.ROOT);
        if (obs.valueType.isEmpty()) {
            obs.valueType = "ST";
        }

        // OBX-3 observation identifier (code^name^system)
        String obx3 = field(fields, 3);
        if (!obx3.isEmpty()) {
            String[] c = obx3.split("\\^", -1);
            obs.observationCode = OlisHl7EscapeCodec.unescape(component(c, 0), false).trim();
            String rawName = OlisHl7EscapeCodec.unescape(component(c, 1), false).trim();
            obs.codingSystem = OlisHl7EscapeCodec.unescape(component(c, 2), false).trim();
            obs.observationName = enrichResultName(obs.observationCode, rawName);
        }

        obs.subId = OlisHl7EscapeCodec.unescape(field(fields, 4), false).trim();
        obs.value = parseObxValue(obs.valueType, field(fields, 5));

        String obx6 = field(fields, 6);
        if (!obx6.isEmpty()) {
            String[] c = obx6.split("\\^", -1);
            obs.units = OlisHl7EscapeCodec.unescape(component(c, 0), false).trim();
        }
        obs.referenceRange = OlisHl7EscapeCodec.unescape(field(fields, 7), false).trim();
        obs.abnormalFlag = OlisHl7EscapeCodec.unescape(field(fields, 8), false).trim();
        obs.resultStatus = OlisHl7EscapeCodec.unescape(field(fields, 11), false).trim().toUpperCase(Locale.ROOT);
        obs.observationTimestamp = normalizeHl7Timestamp(field(fields, 14));
        obs.notes.addAll(OlisNormalizedReport.observationMethod(codedText(field(fields, 17), "\\^")));

        // Performing org OBX-15 or OBX-23
        OrganizationInfo perfOrg = parseOrgField(field(fields, 23), "", "PERFORMING");
        if (perfOrg == null) {
            perfOrg = parseOrgField(field(fields, 15), "", "PERFORMING");
        }
        if (perfOrg != null) {
            obs.performingLabName = perfOrg.displayLabel();
            if (pb.performingLab == null) {
                pb.performingLab = perfOrg;
            }
        } else {
            obs.performingLabName = order.performingLabName;
        }

        obs.blocked = pb.patientLevelBlocked || order.testRequestBlocked;
        obs.sensitiveOverride = pb.overrideApplied;
        return obs;
    }

    private static String parseObxValue(String valueType, String rawField5) {
        if (rawField5 == null || rawField5.isEmpty()) {
            return "";
        }
        if ("ED".equals(valueType)) {
            // Preserve ED components raw for MessageHandler / EdObservationValue
            return rawField5;
        }
        if ("CE".equals(valueType) || "CWE".equals(valueType)) {
            String[] comps = rawField5.split("\\^", -1);
            String text = OlisHl7EscapeCodec.unescape(component(comps, 1), true).trim();
            return !text.isEmpty() ? text : OlisHl7EscapeCodec.unescape(component(comps, 0), true).trim();
        }
        if ("SN".equals(valueType)) {
            String[] comps = rawField5.split("\\^", -1);
            StringBuilder sb = new StringBuilder();
            for (String comp : comps) {
                sb.append(OlisHl7EscapeCodec.unescape(comp, false));
            }
            return sb.toString().trim();
        }
        return OlisHl7EscapeCodec.unescape(rawField5, true);
    }

    private static void applyEarlierZbx(
            String[] fields,
            PatientBuilder pb,
            OrderBuilder order,
            ObsBuilder currentObs,
            Set<String> consentWarningCodes,
            List<ConsentWarning> warnings) {
        String tagOrSubId = field(fields, 2).trim();
        String blockFlag = field(fields, 3).trim().toUpperCase(Locale.ROOT);
        String overrideFlag = field(fields, 4).trim().toUpperCase(Locale.ROOT);
        boolean isBlocked = "Y".equals(blockFlag) || "TRUE".equals(blockFlag)
                || "1".equals(blockFlag) || "BLOCKED".equals(blockFlag);
        boolean isOverride = "Y".equals(overrideFlag) || "TRUE".equals(overrideFlag) || "1".equals(overrideFlag);

        boolean isRequestLevel = "REQ_BLOCK".equals(tagOrSubId.toUpperCase(Locale.ROOT));
        if (!isRequestLevel && currentObs == null && order == null) {
            return;
        }
        applyConsentState(isBlocked, isOverride, pb, order, isRequestLevel ? null : currentObs,
                consentWarningCodes, warnings);
        if (!isRequestLevel && currentObs != null) {
            String parentSubId = field(fields, 5).trim();
            if (!parentSubId.isEmpty() && currentObs.parentSubId.isEmpty()) {
                currentObs.parentSubId = parentSubId;
            }
        }
    }

    /** Records what CARLOS noted about a result, or about the whole request when there is no result yet. */
    private static void applyConsentState(
            boolean isBlocked,
            boolean isOverride,
            PatientBuilder pb,
            OrderBuilder order,
            ObsBuilder currentObs,
            Set<String> consentWarningCodes,
            List<ConsentWarning> warnings) {
        if (currentObs == null) {
            if (isBlocked && order != null) {
                order.testRequestBlocked = true;
                if (consentWarningCodes.add(PcoiConsentCodes.OLIS_TEST_REQUEST_BLOCK_CODE)) {
                    warnings.add(new ConsentWarning(
                            PcoiConsentCodes.OLIS_TEST_REQUEST_BLOCK_CODE,
                            PcoiConsentCodes.OLIS_BLOCK_320_NOTICE));
                }
            }
            if (isOverride && pb != null) {
                pb.overrideApplied = true;
            }
            return;
        }

        if (isBlocked) {
            currentObs.blocked = true;
            if (consentWarningCodes.add(PcoiConsentCodes.OLIS_TEST_REQUEST_BLOCK_CODE)) {
                warnings.add(new ConsentWarning(
                        PcoiConsentCodes.OLIS_TEST_REQUEST_BLOCK_CODE,
                        PcoiConsentCodes.OLIS_BLOCK_320_NOTICE));
            }
        }
        if (isOverride) {
            currentObs.sensitiveOverride = true;
            if (pb != null) {
                pb.overrideApplied = true;
            }
        }
    }

    /**
     * OLIS repeats {@code ERR-1} for each error, warning and notice, with its code in {@code ERR-1.4.1} and its text
     * in {@code ERR-1.4.2}.
     * HL7 2.5.1 has the codes in {@code ERR-3} and {@code ERR-5}, which count only when {@code ERR-1} has none.
     */
    private static void extractErrors(
            String[] fields,
            Set<ReportedError> errors,
            Set<String> consentWarningCodes,
            List<ConsentWarning> warnings) {
        Set<String> codes = new LinkedHashSet<>();
        for (String error : field(fields, 1).split("~", -1)) {
            String[] parts = component(error.split("\\^", -1), 3).split("&", -1);
            String code = component(parts, 0).trim();
            if (SAFE_CODE_TOKEN.matcher(code).matches()) {
                codes.add(code);
                errors.add(new ReportedError(code, OlisHl7EscapeCodec.unescape(component(parts, 1), false).trim()));
            }
        }
        if (codes.isEmpty()) {
            for (int position : new int[]{3, 5}) {
                String code = component(field(fields, position).split("\\^", -1), 0).trim();
                if (SAFE_CODE_TOKEN.matcher(code).matches() && codes.add(code)) {
                    errors.add(new ReportedError(code, ""));
                }
            }
        }
        if (codes.contains(PcoiConsentCodes.OLIS_TEST_REQUEST_BLOCK_CODE)
                && consentWarningCodes.add(PcoiConsentCodes.OLIS_TEST_REQUEST_BLOCK_CODE)) {
            warnings.add(new ConsentWarning(
                    PcoiConsentCodes.OLIS_TEST_REQUEST_BLOCK_CODE, PcoiConsentCodes.OLIS_BLOCK_320_NOTICE));
        }
        if (codes.contains(PcoiConsentCodes.OLIS_PATIENT_BLOCK_CODE)
                && consentWarningCodes.add(PcoiConsentCodes.OLIS_PATIENT_BLOCK_CODE)) {
            warnings.add(new ConsentWarning(
                    PcoiConsentCodes.OLIS_PATIENT_BLOCK_CODE, PcoiConsentCodes.OLIS_BLOCK_920_NOTICE));
        }
    }

    private static String parseNteComment(String[] fields) {
        String raw = field(fields, 3);
        if (raw.isEmpty()) {
            return "";
        }
        String[] reps = raw.split("~", -1);
        List<String> decoded = new ArrayList<>(reps.length);
        for (String rep : reps) {
            String text = OlisHl7EscapeCodec.unescape(rep, true);
            if (!text.isEmpty()) {
                decoded.add(text);
            }
        }
        return String.join("\n", decoded);
    }

    private static PractitionerInfo parseXcn(String rawField) {
        if (rawField == null || rawField.isBlank()) {
            return null;
        }
        String[] c = rawField.split("\\^", -1);
        String id = OlisHl7EscapeCodec.unescape(component(c, 0), false).trim();
        String last = OlisHl7EscapeCodec.unescape(component(c, 1), false).trim();
        String first = OlisHl7EscapeCodec.unescape(component(c, 2), false).trim();
        String middle = OlisHl7EscapeCodec.unescape(component(c, 3), false).trim();
        String suffix = OlisHl7EscapeCodec.unescape(component(c, 4), false).trim();
        String prefix = OlisHl7EscapeCodec.unescape(component(c, 5), false).trim();
        String degree = OlisHl7EscapeCodec.unescape(component(c, 6), false).trim();
        // Table 90 of the specification: licence type in component 13, province or state in component 22.
        String idType = OlisHl7EscapeCodec.unescape(component(c, 12), false).trim();
        String jurisdiction = component(c, 21).split("&", -1)[0].trim();
        if (id.isEmpty() && last.isEmpty() && first.isEmpty()) {
            return null;
        }
        return new PractitionerInfo(id, idType, last, first, middle, prefix, suffix, degree, "", jurisdiction);
    }

    private static OrganizationInfo parseOrgField(String rawField, String fallbackId, String role) {
        if (rawField == null || rawField.isBlank()) {
            return null;
        }
        String[] c = rawField.split("\\^", -1);
        String name = OlisHl7EscapeCodec.unescape(component(c, 0), false).trim();
        String id = OlisHl7EscapeCodec.unescape(component(c, 1), false).trim();
        if (id.isEmpty()) {
            id = OlisHl7EscapeCodec.unescape(component(c, 9), false).trim();
        }
        if (id.isEmpty()) {
            // Published ZBR form: name^^^^^&<identifier>&ISO
            id = OlisHl7EscapeCodec.unescape(component(component(c, 5).split("&", -1), 1), false).trim();
        }
        if (id.isEmpty() && fallbackId != null) {
            id = fallbackId.trim();
        }
        if (name.isEmpty() && id.isEmpty()) {
            return null;
        }
        return new OrganizationInfo(id.isEmpty() ? name : id, name.isEmpty() ? id : name, role);
    }

    private String enrichRequestName(String code, String fallbackName) {
        if (nomenclatureService != null && code != null && !code.isBlank()) {
            Optional<String> mapped = nomenclatureService.findRequestNameByCode(code);
            if (mapped.isPresent() && !mapped.get().isBlank()) {
                return mapped.get();
            }
        }
        return fallbackName == null ? "" : fallbackName;
    }

    private String enrichResultName(String code, String fallbackName) {
        if (nomenclatureService != null && code != null && !code.isBlank()) {
            Optional<String> mapped = nomenclatureService.findResultNameByCode(code);
            if (mapped.isPresent() && !mapped.get().isBlank()) {
                return mapped.get();
            }
        }
        return fallbackName == null ? "" : fallbackName;
    }

    private static PatientBuilder ensurePatient(
            List<PatientBuilder> patients,
            PatientBuilder current,
            String mshTimestamp,
            OrganizationInfo mshFacility) {
        if (current != null) {
            return current;
        }
        PatientBuilder created = new PatientBuilder();
        created.issuedTimestamp = mshTimestamp;
        created.reportingLab = mshFacility;
        patients.add(created);
        return created;
    }

    private static OrderBuilder ensurePendingOrder(PatientBuilder pb) {
        if (!pb.orders.isEmpty()) {
            OrderBuilder last = pb.orders.get(pb.orders.size() - 1);
            if (!last.obrPopulated) {
                return last;
            }
        }
        OrderBuilder created = new OrderBuilder();
        pb.orders.add(created);
        return created;
    }

    /**
     * Normalizes partial or full HL7 dates ({@code YYYY}, {@code YYYYMM}, {@code YYYYMMDD})
     * safely without throwing {@code DateTimeParseException}.
     */
    static String normalizeHl7Date(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String digits = raw.trim().replaceAll("[^0-9]", "");
        if (digits.length() >= 8) {
            return digits.substring(0, 4) + "-" + digits.substring(4, 6) + "-" + digits.substring(6, 8);
        }
        if (digits.length() >= 6) {
            return digits.substring(0, 4) + "-" + digits.substring(4, 6);
        }
        if (digits.length() >= 4) {
            return digits.substring(0, 4);
        }
        return raw.trim();
    }

    /**
     * Normalizes partial or full HL7 timestamps into {@code yyyy-MM-dd HH:mm:ss} (or partial date)
     * without throwing on partial dates such as {@code YYYY} or {@code YYYYMM}. A time with an offset
     * is given in the time zone of the clinic's server, the zone in which filed results and other
     * laboratories' times are kept.
     */
    static String normalizeHl7Timestamp(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String trimmed = raw.trim();
        Matcher zoned = TIME_WITH_OFFSET.matcher(trimmed);
        if (zoned.lookingAt()) {
            String time = zoned.group(1).length() == 12 ? zoned.group(1) + "00" : zoned.group(1);
            try {
                return CLINIC_TIME.format(OffsetDateTime.parse(time + zoned.group(2), HL7_TIME_WITH_OFFSET)
                        .atZoneSameInstant(ZoneId.systemDefault()));
            } catch (DateTimeException notARealTime) {
                // Shown as it came, below
            }
        }
        // A date alone is the same day in every zone, so its offset is only left out.
        int tzIdx = Math.max(trimmed.indexOf('+'), trimmed.indexOf('-', 8));
        String core = tzIdx > 0 ? trimmed.substring(0, tzIdx) : trimmed;
        int dotIdx = core.indexOf('.');
        if (dotIdx > 0) {
            core = core.substring(0, dotIdx);
        }
        String digits = core.replaceAll("[^0-9]", "");
        if (digits.length() >= 14) {
            return digits.substring(0, 4) + "-" + digits.substring(4, 6) + "-" + digits.substring(6, 8)
                    + " " + digits.substring(8, 10) + ":" + digits.substring(10, 12) + ":" + digits.substring(12, 14);
        }
        if (digits.length() >= 12) {
            return digits.substring(0, 4) + "-" + digits.substring(4, 6) + "-" + digits.substring(6, 8)
                    + " " + digits.substring(8, 10) + ":" + digits.substring(10, 12) + ":00";
        }
        if (digits.length() >= 8) {
            return digits.substring(0, 4) + "-" + digits.substring(4, 6) + "-" + digits.substring(6, 8);
        }
        if (digits.length() >= 6) {
            return digits.substring(0, 4) + "-" + digits.substring(4, 6);
        }
        if (digits.length() >= 4) {
            return digits.substring(0, 4);
        }
        return trimmed;
    }

    private static String normalizeLineEndings(String raw) {
        return raw.replace("\r\n", "\r").replace('\n', '\r');
    }

    private static List<String> splitSegments(String normalizedEr7) {
        String[] parts = normalizedEr7.split("\r", -1);
        List<String> out = new ArrayList<>(parts.length);
        for (String p : parts) {
            if (!p.isEmpty()) {
                out.add(p);
            }
        }
        return out;
    }

    private static String field(String[] fields, int index) {
        return index >= 0 && index < fields.length ? fields[index] : "";
    }

    private static String component(String[] components, int index) {
        return index >= 0 && index < components.length ? components[index] : "";
    }

    /** Returns the text of a coded element, or its code when it has no text. */
    private static String codedText(String raw, String separatorRegex) {
        String[] parts = raw.split(separatorRegex, -1);
        String text = OlisHl7EscapeCodec.unescape(component(parts, 1), false).trim();
        return !text.isEmpty() ? text : OlisHl7EscapeCodec.unescape(component(parts, 0), false).trim();
    }

    private static String firstComponent(String rawField) {
        if (rawField == null || rawField.isEmpty()) {
            return "";
        }
        int caret = rawField.indexOf('^');
        String part = caret >= 0 ? rawField.substring(0, caret) : rawField;
        return OlisHl7EscapeCodec.unescape(part, false).trim();
    }

    /** HL7 entity identifier: {@code id^namespace^universal id^type}, or the same in subcomponents. */
    private record EntityId(String id, String authority) {
        static final EntityId NONE = new EntityId("", "");

        static EntityId parse(String raw, String separatorRegex) {
            String[] parts = raw.split(separatorRegex, -1);
            return new EntityId(
                    OlisHl7EscapeCodec.unescape(component(parts, 0), false).trim(),
                    OlisHl7EscapeCodec.unescape(component(parts, 2), false).trim());
        }

        boolean sameAs(EntityId other) {
            return id.equals(other.id)
                    && (authority.isEmpty() || other.authority.isEmpty() || authority.equals(other.authority));
        }
    }

    /**
     * Pointer to a result of another test request in the same order. {@code OBR-26} gives the code and
     * sub-id of the result, and in HL7 v2 may repeat its value; {@code OBR-29} names the request.
     */
    private record ParentLink(EntityId placer, EntityId filler,
            String code, String codeName, String codeSystem, String subId, String value) {

        static ParentLink parse(String obr26, String obr29) {
            if (obr26.isBlank()) {
                return null;
            }
            String[] result = obr26.split("\\^", -1);
            String[] resultCode = component(result, 0).split("&", -1);
            String[] parent = obr29.split("\\^", -1);
            return new ParentLink(
                    EntityId.parse(component(parent, 0), "&"),
                    EntityId.parse(component(parent, 1), "&"),
                    OlisHl7EscapeCodec.unescape(component(resultCode, 0), false).trim(),
                    OlisHl7EscapeCodec.unescape(component(resultCode, 1), false).trim(),
                    OlisHl7EscapeCodec.unescape(component(resultCode, 2), false).trim(),
                    OlisHl7EscapeCodec.unescape(component(result, 1), false).trim(),
                    OlisHl7EscapeCodec.unescape(component(result, 2), false).trim());
        }

        private boolean pointsTo(OrderBuilder order) {
            boolean placerKnown = !placer.id().isEmpty() && !order.placerEntity.id().isEmpty();
            boolean fillerKnown = !filler.id().isEmpty() && !order.fillerEntity.id().isEmpty();
            return (placerKnown || fillerKnown)
                    && (!placerKnown || placer.sameAs(order.placerEntity))
                    && (!fillerKnown || filler.sameAs(order.fillerEntity));
        }

        /** Names a result only when the link leads to exactly one; a wrong organism is worse than none. */
        ParentResult resolve(List<OrderBuilder> orders, List<TestRequestRecord> requests) {
            ObservationRecord found = null;
            boolean ambiguous = false;
            for (int i = 0; i < orders.size(); i++) {
                if (!pointsTo(orders.get(i))) {
                    continue;
                }
                for (ObservationRecord obs : PatientBuilder.flatten(requests.get(i).observations())) {
                    if (obs.observationCode().equals(code) && obs.subId().equals(subId)
                            && !obs.isCancelled()
                            && (obs.hasCodedValue() || (obs.blocked() && !obs.sensitiveOverride()))) {
                        ambiguous |= found != null && !found.displayValue().equals(obs.displayValue());
                        found = obs;
                    }
                }
            }
            if (found == null || ambiguous) {
                return new ParentResult(placer.id(), filler.id(), code, codeName, codeSystem, subId,
                        ambiguous ? "" : value, false, false);
            }
            return new ParentResult(placer.id(), filler.id(), code, codeName, codeSystem, subId,
                    found.value(), found.blocked(), found.sensitiveOverride());
        }
    }

    /** The report status that a message with these requests is read with when it does not state one. */
    static ReportStatus statusReadFrom(List<TestRequestRecord> requests) {
        return PatientBuilder.deriveReportStatus(requests);
    }

    private static final class PatientBuilder {
        String hin = "";
        String hinVersion = "";
        String hinProvince = "";
        String mrn = "";
        String mrnAuth = "";
        String lastName = "";
        String firstName = "";
        String middleName = "";
        String dob = "";
        String sex = "";
        boolean patientLevelBlocked;
        boolean overrideApplied;
        boolean blockMarked;
        boolean markAllRequests;
        List<String> patientNotes = new ArrayList<>();

        String placerGroupNumber = "";
        String fillerOrderNumber = "";
        String issuedTimestamp = "";
        String lastUpdatedTimestamp = "";
        String discipline = "";

        PractitionerInfo orderingProvider;
        PractitionerInfo attendingProvider;
        PractitionerInfo admittingProvider;
        List<PractitionerInfo> copiedToProviders = new ArrayList<>();

        OrganizationInfo reportingLab;
        OrganizationInfo performingLab;
        OrganizationInfo collectingLab;
        OrganizationInfo destinationLab;
        OrganizationInfo orderingFacility;

        /** Status of the whole report as a CARLOS copy states it; {@code null} when its requests tell it. */
        ReportStatus reportStatus;

        List<OrderBuilder> orders = new ArrayList<>();

        int estimatedReportCount() {
            return Math.max(1, partitionOrdersByPlacerGroup().size());
        }

        List<OlisNormalizedReport> buildReports(List<ConsentWarning> warnings, String rawHl7) {
            Map<String, List<OrderBuilder>> grouped = partitionOrdersByPlacerGroup();
            if (grouped.size() <= 1) {
                return List.of(buildForOrders(placerGroupNumber, orders, warnings, rawHl7));
            }
            List<OlisNormalizedReport> out = new ArrayList<>(grouped.size());
            for (Map.Entry<String, List<OrderBuilder>> entry : grouped.entrySet()) {
                out.add(buildForOrders(entry.getKey(), entry.getValue(), warnings, ""));
            }
            return out;
        }

        private Map<String, List<OrderBuilder>> partitionOrdersByPlacerGroup() {
            Map<String, List<OrderBuilder>> grouped = new LinkedHashMap<>();
            String activeKey = "";
            for (OrderBuilder ob : orders) {
                String key = ob.placerGroupNumber != null ? ob.placerGroupNumber.trim() : "";
                if (!key.isEmpty()) {
                    activeKey = key;
                } else if (!activeKey.isEmpty()) {
                    key = activeKey;
                }
                grouped.computeIfAbsent(key, ignored -> new ArrayList<>()).add(ob);
            }
            // Merge any leading orders that appeared before the first explicit ORC-4 into that first group
            if (grouped.size() > 1 && grouped.containsKey("")) {
                List<OrderBuilder> ungrouped = grouped.remove("");
                Map.Entry<String, List<OrderBuilder>> first = grouped.entrySet().iterator().next();
                List<OrderBuilder> merged = new ArrayList<>(ungrouped.size() + first.getValue().size());
                merged.addAll(ungrouped);
                merged.addAll(first.getValue());
                first.setValue(merged);
            }
            return grouped;
        }

        private OlisNormalizedReport buildForOrders(
                String groupPlacerNumber,
                List<OrderBuilder> groupOrders,
                List<ConsentWarning> warnings,
                String rawHl7) {
            List<TestRequestRecord> requests = new ArrayList<>(groupOrders.size());
            boolean anyBlocked = patientLevelBlocked;
            String groupFillerOrderNumber = "";
            String groupAssigner = "";
            String groupLastUpdated = "";
            String groupDiscipline = "";
            PractitionerInfo groupOrderingProvider = null;
            OrganizationInfo groupOrderingFacility = null;
            OrganizationInfo groupReportingLab = null;
            OrganizationInfo groupPerformingLab = null;
            OrganizationInfo groupCollectingLab = null;
            OrganizationInfo groupDestinationLab = null;
            Set<PractitionerInfo> groupCopiedTo = new LinkedHashSet<>();

            for (OrderBuilder ob : groupOrders) {
                TestRequestRecord tr = ob.build(patientLevelBlocked, overrideApplied, markAllRequests);
                requests.add(tr);
                if (tr.testRequestBlocked() || hasAnyBlocked(tr.observations())) {
                    anyBlocked = true;
                }
                if (groupFillerOrderNumber.isEmpty() && !tr.fillerOrderNumber().isEmpty()) {
                    groupFillerOrderNumber = tr.fillerOrderNumber();
                }
                if (groupAssigner.isEmpty()) {
                    groupAssigner = ob.placerGroupAssigner;
                }
                // The tests come in any order, and polling goes on from the newest change of the report.
                if (ob.lastUpdatedTimestamp.compareTo(groupLastUpdated) > 0) {
                    groupLastUpdated = ob.lastUpdatedTimestamp;
                }
                if (groupDiscipline.isEmpty() && !ob.discipline.isEmpty()) {
                    groupDiscipline = ob.discipline;
                }
                if (ob.orderingProvider != null) {
                    groupOrderingProvider = ob.orderingProvider;
                }
                if (groupOrderingFacility == null && ob.orderingFacility != null) {
                    groupOrderingFacility = ob.orderingFacility;
                }
                if (ob.reportingLab != null) {
                    groupReportingLab = ob.reportingLab;
                }
                if (groupPerformingLab == null && ob.performingLab != null) {
                    groupPerformingLab = ob.performingLab;
                }
                if (groupCollectingLab == null && ob.collectingLab != null) {
                    groupCollectingLab = ob.collectingLab;
                }
                if (groupDestinationLab == null && ob.destinationLab != null) {
                    groupDestinationLab = ob.destinationLab;
                }
                groupCopiedTo.addAll(ob.copiedToProviders);
            }
            for (int i = 0; i < requests.size(); i++) {
                ParentLink link = groupOrders.get(i).parentLink;
                if (link != null) {
                    requests.set(i, requests.get(i).withParentResult(link.resolve(groupOrders, requests)));
                }
            }
            requests = OlisLaboratoryOrder.arrange(requests, groupOrders.stream().map(o -> o.sortKey).toList());
            if (groupFillerOrderNumber.isEmpty()) {
                groupFillerOrderNumber = fillerOrderNumber;
            }
            if (groupLastUpdated.isEmpty()) {
                groupLastUpdated = lastUpdatedTimestamp;
            }
            if (groupDiscipline.isEmpty()) {
                groupDiscipline = discipline;
            }
            if (groupOrderingProvider == null) {
                groupOrderingProvider = orderingProvider;
            }
            if (groupOrderingFacility == null) {
                groupOrderingFacility = orderingFacility;
            }
            if (groupReportingLab == null) {
                groupReportingLab = reportingLab;
            }
            if (groupPerformingLab == null) {
                groupPerformingLab = performingLab;
            }
            if (groupCollectingLab == null) {
                groupCollectingLab = collectingLab;
            }
            if (groupDestinationLab == null) {
                groupDestinationLab = destinationLab;
            }
            List<PractitionerInfo> effectiveCopiedTo = groupCopiedTo.isEmpty()
                    ? copiedToProviders : new ArrayList<>(groupCopiedTo);

            String effectivePlacerGroup = (groupPlacerNumber != null && !groupPlacerNumber.isEmpty())
                    ? groupPlacerNumber : placerGroupNumber;
            String accession = !effectivePlacerGroup.isEmpty() ? effectivePlacerGroup : groupFillerOrderNumber;
            if (effectivePlacerGroup.isEmpty()) {
                effectivePlacerGroup = accession;
            }
            ReportStatus status = reportStatus != null ? reportStatus : deriveReportStatus(requests);
            PatientSnapshot snapshot = new PatientSnapshot(
                    hin, hinVersion, mrn, mrnAuth, lastName, firstName, middleName, dob, sex,
                    patientLevelBlocked, patientNotes, hinProvince);

            return new OlisNormalizedReport(
                    effectivePlacerGroup,
                    groupFillerOrderNumber,
                    accession,
                    status,
                    issuedTimestamp,
                    groupLastUpdated,
                    SourceTransport.HL7_SOAP,
                    groupDiscipline,
                    snapshot,
                    groupOrderingProvider,
                    attendingProvider,
                    admittingProvider,
                    effectiveCopiedTo,
                    groupReportingLab,
                    groupPerformingLab,
                    groupCollectingLab,
                    groupDestinationLab,
                    groupOrderingFacility,
                    requests,
                    warnings,
                    anyBlocked,
                    overrideApplied,
                    rawHl7,
                    groupAssigner);
        }

        private static ReportStatus deriveReportStatus(List<TestRequestRecord> requests) {
            boolean anyPartial = false;
            boolean anyPreliminary = false;
            boolean anyCorrected = false;
            boolean anyFinal = false;
            boolean anyCancelled = false;
            boolean anyRegistered = false;

            for (TestRequestRecord req : requests) {
                String rs = req.resultStatus().trim().toUpperCase(Locale.ROOT);
                switch (rs) {
                    case "P", "S", "R" -> anyPreliminary = true;
                    // OLIS: some, but not all, results available. It does not mean amended.
                    case "A" -> anyPartial = true;
                    case "C" -> anyCorrected = true;
                    case "F" -> anyFinal = true;
                    case "X", "W", "D" -> anyCancelled = true;
                    case "I", "O" -> anyRegistered = true;
                    default -> {
                        // Inspect observation statuses below
                    }
                }
                for (ObservationRecord obs : flatten(req.observations())) {
                    String os = obs.resultStatus().trim().toUpperCase(Locale.ROOT);
                    switch (os) {
                        case "P", "R" -> anyPreliminary = true;
                        case "C" -> anyCorrected = true;
                        case "F" -> anyFinal = true;
                        case "X", "W", "D" -> anyCancelled = true;
                        case "I" -> anyRegistered = true;
                        default -> {
                            // Unrecognized status
                        }
                    }
                }
            }
            if (anyPartial) {
                return ReportStatus.PARTIAL;
            }
            if (anyCancelled && !anyFinal && !anyCorrected && !anyPreliminary && !anyRegistered) {
                return ReportStatus.CANCELLED;
            }
            if (anyPreliminary) {
                return (anyFinal || anyCorrected || anyCancelled || anyRegistered)
                        ? ReportStatus.PARTIAL
                        : ReportStatus.PRELIMINARY;
            }
            if (anyRegistered) {
                return (anyFinal || anyCorrected || anyCancelled)
                        ? ReportStatus.PARTIAL
                        : ReportStatus.REGISTERED;
            }
            if (anyCorrected) {
                return ReportStatus.CORRECTED;
            }
            if (anyFinal) {
                return ReportStatus.FINAL;
            }
            return ReportStatus.PARTIAL;
        }

        private static List<ObservationRecord> flatten(List<ObservationRecord> list) {
            List<ObservationRecord> out = new ArrayList<>();
            for (ObservationRecord obs : list) {
                out.add(obs);
                out.addAll(flatten(obs.childObservations()));
            }
            return out;
        }

        private static boolean hasAnyBlocked(List<ObservationRecord> list) {
            for (ObservationRecord obs : list) {
                if (obs.blocked() || hasAnyBlocked(obs.childObservations())) {
                    return true;
                }
            }
            return false;
        }
    }

    private static final class OrderBuilder {
        private static final int MAX_HIERARCHY_DEPTH = 16;

        boolean obrPopulated;
        String placerGroupNumber = "";
        String placerGroupAssigner = "";
        String requestCode = "";
        String requestName = "";
        String codingSystem = "";
        String fillerOrderNumber = "";
        String placerOrderNumber = "";
        EntityId placerEntity = EntityId.NONE;
        EntityId fillerEntity = EntityId.NONE;
        ParentLink parentLink;
        String sortKey = "";
        String specimenCollectedAt = "";
        String specimenReceivedAt = "";
        String specimenType = "";
        String specimenSourceSite = "";
        String resultStatus = "";
        String priority = "";
        String lastUpdatedTimestamp = "";
        String discipline = "";
        boolean testRequestBlocked;
        boolean blockMarked;
        String performingLabName = "";
        String collectingLabName = "";
        PractitionerInfo orderingProvider;
        OrganizationInfo orderingFacility;
        OrganizationInfo reportingLab;
        OrganizationInfo performingLab;
        OrganizationInfo collectingLab;
        OrganizationInfo destinationLab;
        List<PractitionerInfo> copiedToProviders = new ArrayList<>();
        List<ObsBuilder> observations = new ArrayList<>();
        List<String> notes = new ArrayList<>();

        TestRequestRecord build(boolean patientBlocked, boolean overrideApplied, boolean markAllRequests) {
            List<ObservationRecord> hierarchical = buildObservationHierarchy(
                    observations, patientBlocked || testRequestBlocked, overrideApplied);
            return new TestRequestRecord(
                    requestCode,
                    requestName,
                    codingSystem,
                    fillerOrderNumber,
                    placerOrderNumber,
                    specimenCollectedAt,
                    specimenReceivedAt,
                    specimenType,
                    specimenSourceSite,
                    resultStatus,
                    priority,
                    testRequestBlocked,
                    performingLabName,
                    collectingLabName,
                    hierarchical,
                    notes,
                    (blockMarked || markAllRequests) && !testRequestBlocked && !patientBlocked,
                    null);
        }

        /**
         * Reconstructs microbiology organism &rarr; antimicrobial susceptibility hierarchies
         * from dotted {@code OBX-4} sub-IDs (e.g. {@code 1} &rarr; {@code 1.1}, {@code 1.2})
         * or explicit {@code ZBX} parent sub-IDs, guarding against parent-child cycles and
         * excessive recursion depth.
         */
        private static List<ObservationRecord> buildObservationHierarchy(
                List<ObsBuilder> flat, boolean orderBlocked, boolean overrideApplied) {
            Map<String, ObsBuilder> bySubId = new LinkedHashMap<>();
            Map<ObsBuilder, ObsBuilder> parentOf = new IdentityHashMap<>();
            List<ObsBuilder> roots = new ArrayList<>();

            for (ObsBuilder ob : flat) {
                if (!ob.subId.isEmpty()) {
                    bySubId.putIfAbsent(ob.subId, ob);
                }
            }

            for (ObsBuilder ob : flat) {
                String parentKey = ob.parentSubId;
                if (parentKey.isEmpty() && ob.subId.contains(".")) {
                    parentKey = ob.subId.substring(0, ob.subId.lastIndexOf('.'));
                }
                ObsBuilder parent = (!parentKey.isEmpty() && !parentKey.equals(ob.subId))
                        ? bySubId.get(parentKey) : null;
                if (parent != null && parent != ob && !isAncestor(ob, parent, parentOf, flat.size())) {
                    parent.children.add(ob);
                    parentOf.put(ob, parent);
                } else {
                    roots.add(ob);
                }
            }

            Set<ObsBuilder> visited = Collections.newSetFromMap(new IdentityHashMap<>());
            List<ObservationRecord> result = new ArrayList<>(roots.size());
            for (ObsBuilder root : OlisLaboratoryOrder.arrange(roots, roots.stream().map(o -> o.sortKey).toList())) {
                if (!visited.contains(root)) {
                    result.add(root.build(orderBlocked, overrideApplied, visited, 0, MAX_HIERARCHY_DEPTH));
                }
            }
            return result;
        }

        private static boolean isAncestor(
                ObsBuilder candidateAncestor,
                ObsBuilder node,
                Map<ObsBuilder, ObsBuilder> parentOf,
                int maxSteps) {
            ObsBuilder cursor = node;
            int steps = 0;
            while (cursor != null && steps <= maxSteps) {
                if (cursor == candidateAncestor) {
                    return true;
                }
                cursor = parentOf.get(cursor);
                steps++;
            }
            return false;
        }
    }

    private static final class ObsBuilder {
        String observationCode = "";
        String observationName = "";
        String codingSystem = "";
        String subId = "";
        String sortKey = "";
        String parentSubId = "";
        String valueType = "ST";
        String value = "";
        String units = "";
        String referenceRange = "";
        String abnormalFlag = "";
        String resultStatus = "";
        String observationTimestamp = "";
        String performingLabName = "";
        boolean blocked;
        boolean sensitiveOverride;
        List<String> notes = new ArrayList<>();
        List<ObsBuilder> children = new ArrayList<>();

        ObservationRecord build(
                boolean inheritedBlocked,
                boolean inheritedOverride,
                Set<ObsBuilder> visited,
                int depth,
                int maxDepth) {
            visited.add(this);
            boolean effBlocked = blocked || inheritedBlocked;
            boolean effOverride = sensitiveOverride || inheritedOverride;
            List<ObservationRecord> childRecords = new ArrayList<>(children.size());
            if (depth < maxDepth) {
                for (ObsBuilder child : OlisLaboratoryOrder.arrange(
                        children, children.stream().map(o -> o.sortKey).toList())) {
                    if (!visited.contains(child)) {
                        childRecords.add(child.build(effBlocked, effOverride, visited, depth + 1, maxDepth));
                    }
                }
            }
            visited.remove(this);
            boolean redacted = effBlocked && !effOverride;
            String safeValue = redacted ? OlisNormalizedReport.BLOCKED_RESULT_PLACEHOLDER : value;
            String safeUnits = redacted ? "" : units;
            String safeReferenceRange = redacted ? "" : referenceRange;
            String safeAbnormalFlag = redacted ? "" : abnormalFlag;
            List<String> safeNotes = redacted ? List.of() : notes;
            return new ObservationRecord(
                    observationCode,
                    observationName,
                    codingSystem,
                    subId,
                    valueType,
                    safeValue,
                    safeUnits,
                    safeReferenceRange,
                    safeAbnormalFlag,
                    resultStatus,
                    observationTimestamp,
                    performingLabName,
                    effBlocked,
                    effOverride,
                    childRecords,
                    safeNotes);
        }
    }
}
