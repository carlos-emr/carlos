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

import ca.uhn.hl7v2.HL7Exception;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao;
import io.github.carlos_emr.carlos.commn.dao.LabRoutingLookupDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementMapDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementsExtDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.Hl7TextInfo;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessage;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.MeasurementMap;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.commn.model.MeasurementsExt;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingModel;
import io.github.carlos_emr.carlos.commn.model.enumerator.LabType;
import io.github.carlos_emr.carlos.documentManager.data.LabAttachmentReference;
import io.github.carlos_emr.carlos.integration.olis.config.OlisTransportException;
import io.github.carlos_emr.carlos.integration.olis.model.OlisProviderPollState;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisFhirBundleParser;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisFhirToHl7Converter;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisHl7v251ResponseParser;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.ObservationRecord;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.PatientSnapshot;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.PractitionerInfo;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.TestRequestRecord;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisParseException;
import io.github.carlos_emr.carlos.integration.olis.service.OlisPollIngestionCallback;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.OlisHl7DisplayHandler;
import io.github.carlos_emr.carlos.lab.ca.all.util.ObservationTime;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.StringJoiner;
import java.util.TreeSet;
import org.apache.logging.log4j.Logger;
import org.springframework.transaction.annotation.Transactional;

/**
 * Clean-room OSCAR 19-compatible OLIS clinical inbox persistence, Placer Group version chaining,
 * idempotent deduplication, and discrete measurement/CDS-export mapping service.
 *
 * <p>Mandatory OSCAR 19 storage and routing invariants enforced on every ingested report:</p>
 * <ul>
 *   <li>{@code hl7TextMessage.type = "OLIS_HL7"} ({@link LabType#OLIS_HL7}).</li>
 *   <li>{@code providerLabRouting.lab_type = "HL7"} ({@link ProviderLabRoutingDao.LAB_TYPE#HL7}).</li>
 *   <li>{@code patientLabRouting.lab_type = "HL7"} ({@link PatientLabRoutingDao#HL7}) ensuring
 *       {@link LabAttachmentReference#stored(String, int)} consultation/eForm attachment
 *       compatibility ({@code #857}).</li>
 *   <li>Prior versions sharing the same Placer Group / Filler Order Number are preserved intact
 *       (never overwritten or deleted); amendments ({@code C}) and cancellations ({@code X})
 *       reopen acknowledged labs as unread ({@code status = "N"}) in every routed clinician's
 *       inbox.</li>
 *   <li>Blocked observations without an audited clinician consent override are NEVER written as
 *       raw values into {@code measurements}.</li>
 * </ul>
 *
 * @since 2026-12-20
 */
public class OlisInboxIngestionService implements OlisPollIngestionCallback {

    /** Service name stored on {@code hl7TextMessage.serviceName} for OLIS imports. */
    public static final String OLIS_SERVICE_NAME = "OLIS";

    private static final Logger LOGGER = MiscUtils.getLogger();
    private static final DateTimeFormatter OBR_DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final OlisHl7v251ResponseParser hl7Parser;
    private final OlisFhirBundleParser fhirParser;
    private final OlisFhirToHl7Converter fhirToHl7Converter;
    private final Hl7TextMessageDao hl7TextMessageDao;
    private final Hl7TextInfoDao hl7TextInfoDao;
    private final ProviderLabRoutingDao providerLabRoutingDao;
    private final PatientLabRoutingDao patientLabRoutingDao;
    private final LabRoutingLookupDao labRoutingLookupDao;
    private final MeasurementDao measurementDao;
    private final MeasurementsExtDao measurementsExtDao;
    private final MeasurementMapDao measurementMapDao;
    private final Clock clock;

    /**
     * Constructs the OLIS inbox ingestion service with all required parsers and DAOs.
     *
     * @param hl7Parser             OlisHl7v251ResponseParser HL7 v2.5.1 response parser
     * @param fhirParser            OlisFhirBundleParser FHIR R4 bundle parser
     * @param fhirToHl7Converter    OlisFhirToHl7Converter deterministic FHIR-to-HL7 converter
     * @param hl7TextMessageDao     Hl7TextMessageDao raw HL7 storage DAO
     * @param hl7TextInfoDao        Hl7TextInfoDao HL7 metadata DAO
     * @param providerLabRoutingDao ProviderLabRoutingDao clinician inbox routing DAO
     * @param patientLabRoutingDao  PatientLabRoutingDao patient chart routing DAO
     * @param labRoutingLookupDao   LabRoutingLookupDao patient/provider matcher DAO
     * @param measurementDao        MeasurementDao discrete measurement DAO
     * @param measurementsExtDao    MeasurementsExtDao measurement extension DAO
     * @param measurementMapDao     MeasurementMapDao LOINC-to-flowsheet mapping DAO
     * @param clock                 Clock UTC clock
     */
    public OlisInboxIngestionService(
            OlisHl7v251ResponseParser hl7Parser,
            OlisFhirBundleParser fhirParser,
            OlisFhirToHl7Converter fhirToHl7Converter,
            Hl7TextMessageDao hl7TextMessageDao,
            Hl7TextInfoDao hl7TextInfoDao,
            ProviderLabRoutingDao providerLabRoutingDao,
            PatientLabRoutingDao patientLabRoutingDao,
            LabRoutingLookupDao labRoutingLookupDao,
            MeasurementDao measurementDao,
            MeasurementsExtDao measurementsExtDao,
            MeasurementMapDao measurementMapDao,
            Clock clock) {
        this.hl7Parser = Objects.requireNonNull(hl7Parser, "hl7Parser");
        this.fhirParser = Objects.requireNonNull(fhirParser, "fhirParser");
        this.fhirToHl7Converter = Objects.requireNonNull(fhirToHl7Converter, "fhirToHl7Converter");
        this.hl7TextMessageDao = Objects.requireNonNull(hl7TextMessageDao, "hl7TextMessageDao");
        this.hl7TextInfoDao = Objects.requireNonNull(hl7TextInfoDao, "hl7TextInfoDao");
        this.providerLabRoutingDao = Objects.requireNonNull(providerLabRoutingDao, "providerLabRoutingDao");
        this.patientLabRoutingDao = Objects.requireNonNull(patientLabRoutingDao, "patientLabRoutingDao");
        this.labRoutingLookupDao = Objects.requireNonNull(labRoutingLookupDao, "labRoutingLookupDao");
        this.measurementDao = Objects.requireNonNull(measurementDao, "measurementDao");
        this.measurementsExtDao = Objects.requireNonNull(measurementsExtDao, "measurementsExtDao");
        this.measurementMapDao = Objects.requireNonNull(measurementMapDao, "measurementMapDao");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * Implements {@link OlisPollIngestionCallback#ingestResponsePage} for scheduled and manual
     * {@code Z04} / {@code Z06} HL7 v2.5.1 polling cycles.
     *
     * @param hl7ResponsePayload String raw HL7 v2.5.1 {@code RSP^K11} / {@code ORU^R01} payload
     * @param target             OlisProviderPollState polling target metadata
     * @param actor              String operator provider number or {@code SYSTEM}
     * @return IngestionPageSummary counts and optional {@code DSC-1} continuation pointer
     */
    @Override
    @Transactional
    @edu.umd.cs.findbugs.annotations.SuppressFBWarnings(
            value = "IMPROPER_UNICODE",
            justification = "HL7 MSH/MSA/QAK protocol codes are strictly ASCII")
    public IngestionPageSummary ingestResponsePage(
            String hl7ResponsePayload, OlisProviderPollState target, String actor) {
        if (hl7ResponsePayload == null || hl7ResponsePayload.isBlank()) {
            return IngestionPageSummary.EMPTY;
        }
        OlisHl7v251ResponseParser.OlisHl7ParseResult parsed = hl7Parser.parse(hl7ResponsePayload);
        String ackCode = parsed.acknowledgementCode().trim().toUpperCase(Locale.ROOT);
        String qakCode = parsed.queryResponseStatus().trim().toUpperCase(Locale.ROOT);
        if ("AE".equals(ackCode) || "AR".equals(ackCode)
                || "AE".equals(qakCode) || "AR".equals(qakCode)) {
            String errorCategory = ("AR".equals(ackCode) || "AR".equals(qakCode))
                    ? "HL7_APP_REJECT" : "HL7_APP_ERROR";
            throw new OlisTransportException(
                    errorCategory,
                    !ackCode.isEmpty() ? ackCode : qakCode,
                    "OLIS HL7 polling response reported an application-level error");
        }
        String targetProviderNo = (target != null
                && OlisProviderPollState.SCOPE_PROVIDER_Z04.equals(target.getScopeType())
                && target.getProviderNo() != null && !target.getProviderNo().isBlank())
                ? target.getProviderNo().trim() : null;

        int received = parsed.reports().size();
        int ingested = 0;
        int duplicates = 0;
        for (OlisNormalizedReport report : parsed.reports()) {
            OlisIngestionResult result = ingestNormalizedReportInternal(report, null, targetProviderNo, actor);
            if (result.status() == OlisIngestionResult.Status.INGESTED) {
                ingested++;
            } else if (result.status() == OlisIngestionResult.Status.DUPLICATE_SKIPPED) {
                duplicates++;
            }
        }
        return new IngestionPageSummary(received, ingested, duplicates, parsed.continuationPointer());
    }

    /**
     * Parses and ingests an OLIS FHIR R4 {@code Bundle} (JSON or XML) imported by a clinician.
     *
     * @param fhirPayload           String FHIR R4 JSON or XML bundle payload
     * @param xml                   boolean {@code true} for XML, {@code false} for JSON
     * @param explicitDemographicNo Integer explicit chart demographic number (nullable)
     * @param explicitProviderNo    String importing clinician provider number (nullable)
     * @param overrideApplied       boolean {@code true} when imported under an audited consent override
     * @param actor                 String importing provider number
     * @return List&lt;OlisIngestionResult&gt; per-report ingestion results
     */
    @Transactional
    public List<OlisIngestionResult> ingestFhirBundle(
            String fhirPayload,
            boolean xml,
            Integer explicitDemographicNo,
            String explicitProviderNo,
            boolean overrideApplied,
            String actor) {
        OlisFhirBundleParser.OlisFhirBundleParseResult parsed = xml
                ? fhirParser.parseXml(fhirPayload, overrideApplied)
                : fhirParser.parseJson(fhirPayload, overrideApplied);
        List<OlisIngestionResult> results = new ArrayList<>(parsed.reports().size());
        for (OlisNormalizedReport report : parsed.reports()) {
            OlisNormalizedReport effective = overrideApplied ? report.withOverrideApplied(true) : report;
            results.add(ingestNormalizedReportInternal(effective, explicitDemographicNo, explicitProviderNo, actor));
        }
        return results;
    }

    /**
     * Persists a single normalized OLIS report into {@code hl7TextMessage} ({@code type = "OLIS_HL7"}),
     * {@code hl7TextInfo}, {@code patientLabRouting} ({@code lab_type = "HL7"}),
     * {@code providerLabRouting} ({@code lab_type = "HL7"}), and discrete {@code measurements} /
     * {@code measurementsExt} rows with idempotent deduplication and Placer Group version chaining.
     *
     * @param report                OlisNormalizedReport canonical normalized report
     * @param explicitDemographicNo Integer optional chart demographic ID override
     * @param explicitProviderNo    String optional target clinician provider number
     * @param actor                 String operator or {@code SYSTEM}
     * @return OlisIngestionResult persisted or deduplicated ingestion result
     */
    @Transactional
    public OlisIngestionResult ingestNormalizedReport(
            OlisNormalizedReport report,
            Integer explicitDemographicNo,
            String explicitProviderNo,
            String actor) {
        return ingestNormalizedReportInternal(report, explicitDemographicNo, explicitProviderNo, actor);
    }

    private OlisIngestionResult ingestNormalizedReportInternal(
            OlisNormalizedReport report,
            Integer explicitDemographicNo,
            String explicitProviderNo,
            String actor) {
        Objects.requireNonNull(report, "report");

        boolean mustRedactStorage = report.containsBlockedData() && !report.overrideApplied();
        String canonicalEr7 = (!mustRedactStorage && report.rawHl7Message() != null && !report.rawHl7Message().isBlank())
                ? report.rawHl7Message()
                : fhirToHl7Converter.toHl7v251OruR01(report);
        String encodedBase64 = Base64.getEncoder().encodeToString(canonicalEr7.getBytes(StandardCharsets.UTF_8));
        String fingerprint = report.contentFingerprint();

        // Parse canonical ER7 through OlisHl7DisplayHandler so stored metadata matches display rendering 100%
        OlisHl7DisplayHandler handler = parseDisplayHandler(canonicalEr7);

        String accessionNum = truncate(
                firstNonBlank(report.accessionNumber(), report.placerGroupNumber(), handler.getAccessionNum()), 255);
        String fillerOrderNum = truncate(
                firstNonBlank(report.fillerOrderNumber(), handler.getFillerOrderNumber(), accessionNum), 50);

        // Resolve patient first so version-chain lookups stay strictly scoped to the same patient and OLIS_HL7 source
        MatchedPatient matchedPatient = resolvePatient(report.patient(), explicitDemographicNo);

        // Locate existing version chain (never overwriting or deleting prior versions)
        List<Hl7TextInfo> existingVersions = findExistingVersionChain(
                accessionNum, fillerOrderNum, matchedPatient.demographicNo(), handler.getHealthNum());
        List<Integer> priorLabNos = extractSortedLabNumbers(existingVersions);

        // Idempotent deduplication across the version chain
        Integer duplicateLabNo = findDuplicateLabNumber(existingVersions, encodedBase64, fingerprint);
        if (duplicateLabNo != null) {
            LOGGER.info("Skipping duplicate OLIS report already stored as lab {}", duplicateLabNo);
            return new OlisIngestionResult(
                    OlisIngestionResult.Status.DUPLICATE_SKIPPED,
                    duplicateLabNo,
                    fingerprint,
                    resolveExistingPatient(duplicateLabNo),
                    List.of(),
                    priorLabNos,
                    false,
                    0,
                    LabAttachmentReference.stored(PatientLabRoutingDao.HL7, duplicateLabNo));
        }

        // 1. Persist Hl7TextMessage with mandatory type = "OLIS_HL7"
        Hl7TextMessage hl7TextMessage = new Hl7TextMessage();
        hl7TextMessage.setFileUploadCheckId(0);
        hl7TextMessage.setType(LabType.OLIS_HL7.name());
        hl7TextMessage.setBase64EncodedeMessage(encodedBase64);
        hl7TextMessage.setServiceName(OLIS_SERVICE_NAME);
        hl7TextMessageDao.persist(hl7TextMessage);

        Integer labNumber = hl7TextMessage.getId();
        if (labNumber == null || labNumber <= 0) {
            throw new IllegalStateException("Hl7TextMessage persistence did not assign a positive lab_id");
        }

        // 2. Persist Hl7TextInfo preserving label history and bounded column widths for MariaDB strict mode
        Hl7TextInfo info = new Hl7TextInfo();
        info.setLabNumber(labNumber);
        info.setLastName(truncate(handler.getLastName(), 30));
        info.setFirstName(truncate(handler.getFirstName(), 30));
        info.setSex(truncate(handler.getSex(), 1));
        info.setHealthNumber(truncate(handler.getHealthNum(), 12));
        info.setResultStatus(MessageHandler.hasCurrentAbnormalResult(handler) ? "A" : "");
        info.setFinalResultCount(handler.getOBXFinalResultCount());
        info.setObrDate(truncate(
                formatObrDateForStorage(firstNonBlank(handler.getServiceDate(), handler.getMsgDate())), 20));
        info.setPriority(truncate(handler.getMsgPriority(), 1));
        info.setRequestingProvider(truncate(handler.getDocName(), 100));
        info.setDiscipline(truncate(resolveDiscipline(report, handler), 100));
        info.setReportStatus(truncate(handler.getOrderStatus(), 20));
        info.setAccessionNumber(accessionNum);
        info.setSendingFacility(truncate(firstNonBlank(handler.getPatientLocation(),
                report.reportingLab() != null ? report.reportingLab().displayLabel() : ""), 50));
        info.setFillerOrderNum(fillerOrderNum);

        List<Hl7TextInfo> labelHistory = hl7TextInfoDao.findLabelHistory(
                accessionNum, LabType.OLIS_HL7.name(), info.getSendingFacility(), info.getHealthNumber());
        String mergedLabel = truncate(mergeLabLabels(labelHistory, ""), 255);
        info.setLabel(mergedLabel);
        hl7TextInfoDao.persist(info);

        // 3. Persist PatientLabRouting with mandatory lab_type = "HL7" (#857)
        int routedDemoNo = matchedPatient.demographicNo() != null
                ? matchedPatient.demographicNo() : PatientLabRoutingDao.UNMATCHED;
        Date now = Date.from(clock.instant());

        PatientLabRouting patientRouting = new PatientLabRouting();
        patientRouting.setLabNo(labNumber);
        patientRouting.setLabType(PatientLabRoutingDao.HL7);
        patientRouting.setDemographicNo(routedDemoNo);
        patientRouting.setCreated(now);
        patientRouting.setDateModified(now);
        patientLabRoutingDao.persist(patientRouting);

        // 4. Resolve providers & reopen acknowledged prior versions on amendment/correction/cancellation
        ProviderRoutingOutcome routingOutcome = routeToProviders(
                labNumber, report, explicitProviderNo, matchedPatient.mrpProviderNo(), priorLabNos, now);

        // 5. Persist discrete measurements + measurementsExt (preserving olis_status & blocking isolation)
        int measurementsFiled = 0;
        if (matchedPatient.demographicNo() != null && matchedPatient.demographicNo() > 0) {
            measurementsFiled = persistMeasurements(
                    labNumber, matchedPatient.demographicNo(), report, handler, now);
        }

        LabAttachmentReference attachmentRef = LabAttachmentReference.stored(PatientLabRoutingDao.HL7, labNumber);

        return new OlisIngestionResult(
                OlisIngestionResult.Status.INGESTED,
                labNumber,
                fingerprint,
                matchedPatient.demographicNo(),
                routingOutcome.routedProviders(),
                priorLabNos,
                routingOutcome.reopenedForAmendmentOrCancellation(),
                measurementsFiled,
                attachmentRef);
    }

    private OlisHl7DisplayHandler parseDisplayHandler(String er7) {
        OlisHl7DisplayHandler handler = new OlisHl7DisplayHandler();
        try {
            handler.init(er7);
            return handler;
        } catch (HL7Exception e) {
            throw new OlisParseException("OLIS_INGEST_HANDLER_INIT_FAILED",
                    "Normalized OLIS_HL7 message failed display handler initialization");
        }
    }

    private List<Hl7TextInfo> findExistingVersionChain(
            String accessionNum, String fillerOrderNum, Integer incomingDemographicNo, String incomingHin) {
        Map<Integer, Hl7TextInfo> candidates = new LinkedHashMap<>();
        if (accessionNum != null && !accessionNum.isBlank()) {
            List<Hl7TextInfo> byAcc = hl7TextInfoDao.searchByAccessionNumber(accessionNum);
            if (byAcc != null) {
                for (Hl7TextInfo item : byAcc) {
                    if (item != null && item.getLabNumber() > 0) {
                        candidates.put(item.getLabNumber(), item);
                    }
                }
            }
        }
        if (fillerOrderNum != null && !fillerOrderNum.isBlank()) {
            List<Hl7TextInfo> byFiller = hl7TextInfoDao.findByFillerOrderNumber(fillerOrderNum);
            if (byFiller != null) {
                for (Hl7TextInfo item : byFiller) {
                    if (item != null && item.getLabNumber() > 0) {
                        candidates.putIfAbsent(item.getLabNumber(), item);
                    }
                }
            }
        }
        if (candidates.isEmpty()) {
            return List.of();
        }
        String normalizedIncomingHin = normalizeHin(incomingHin);
        List<Hl7TextInfo> scoped = new ArrayList<>(candidates.size());
        for (Hl7TextInfo candidate : candidates.values()) {
            Hl7TextMessage stored = hl7TextMessageDao.find(candidate.getLabNumber());
            if (stored == null || !LabType.OLIS_HL7.name().equals(stored.getType())) {
                continue;
            }
            Integer existingDemo = resolveExistingPatient(candidate.getLabNumber());
            if (!isSamePatientCandidate(incomingDemographicNo, normalizedIncomingHin, existingDemo, candidate.getHealthNumber())) {
                continue;
            }
            scoped.add(candidate);
        }
        return scoped;
    }

    private static boolean isSamePatientCandidate(
            Integer incomingDemo, String normalizedIncomingHin, Integer existingDemo, String existingHin) {
        boolean hasIncomingDemo = incomingDemo != null && incomingDemo > 0;
        boolean hasExistingDemo = existingDemo != null && existingDemo > 0;
        if (hasIncomingDemo && hasExistingDemo) {
            return incomingDemo.equals(existingDemo);
        }
        String normalizedExistingHin = normalizeHin(existingHin);
        if (!normalizedIncomingHin.isEmpty() && !normalizedExistingHin.isEmpty()) {
            return normalizedIncomingHin.equals(normalizedExistingHin);
        }
        return false;
    }

    private static String truncate(String value, int maxLen) {
        if (value == null) {
            return "";
        }
        String trimmed = value.trim();
        return trimmed.length() <= maxLen ? trimmed : trimmed.substring(0, maxLen);
    }

    private static String normalizeHin(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        StringBuilder digits = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (Character.isDigit(c)) {
                digits.append(c);
            }
        }
        return digits.length() >= 10 ? digits.substring(0, 10) : digits.toString();
    }

    private static List<Integer> extractSortedLabNumbers(List<Hl7TextInfo> infos) {
        Set<Integer> sorted = new TreeSet<>();
        for (Hl7TextInfo info : infos) {
            if (info != null && info.getLabNumber() > 0) {
                sorted.add(info.getLabNumber());
            }
        }
        return new ArrayList<>(sorted);
    }

    private Integer findDuplicateLabNumber(
            List<Hl7TextInfo> existingVersions, String incomingBase64, String incomingFingerprint) {
        if (existingVersions.isEmpty()) {
            return null;
        }
        for (Hl7TextInfo existing : existingVersions) {
            Hl7TextMessage stored = hl7TextMessageDao.find(existing.getLabNumber());
            if (stored == null || !LabType.OLIS_HL7.name().equals(stored.getType())) {
                continue;
            }
            String storedB64 = stored.getBase64EncodedeMessage();
            if (storedB64 == null || storedB64.isBlank()) {
                continue;
            }
            if (incomingBase64.equals(storedB64)) {
                return existing.getLabNumber();
            }
            try {
                String storedEr7 = new String(Base64.getMimeDecoder().decode(storedB64), StandardCharsets.UTF_8);
                List<OlisNormalizedReport> storedReports = hl7Parser.parse(storedEr7).reports();
                for (OlisNormalizedReport storedReport : storedReports) {
                    if (incomingFingerprint.equals(storedReport.contentFingerprint())) {
                        return existing.getLabNumber();
                    }
                }
            } catch (IllegalArgumentException | OlisParseException ignored) {
                // Skip unreadable historical record during deduplication scan
            }
        }
        return null;
    }

    private Integer resolveExistingPatient(int labNumber) {
        List<PatientLabRouting> routes = patientLabRoutingDao.findByLabNoAndLabType(
                labNumber, PatientLabRoutingDao.HL7);
        if (routes != null) {
            for (PatientLabRouting r : routes) {
                if (r != null && r.getDemographicNo() != null && r.getDemographicNo() > 0) {
                    return r.getDemographicNo();
                }
            }
        }
        return null;
    }

    private record MatchedPatient(Integer demographicNo, String mrpProviderNo) {
    }

    private MatchedPatient resolvePatient(PatientSnapshot patient, Integer explicitDemographicNo) {
        if (explicitDemographicNo != null && explicitDemographicNo > 0) {
            return new MatchedPatient(explicitDemographicNo, null);
        }
        if (patient == null) {
            return new MatchedPatient(null, null);
        }
        String hin = patient.hin();
        String dob = patient.dob().length() >= 10 ? patient.dob().substring(0, 10) : "";
        String sex = patient.sex();
        List<LabRoutingLookupDao.Patient> matches = labRoutingLookupDao.findHl7Patients(
                patient.lastName(), patient.firstName(), sex, dob, hin, true);
        if (matches != null && matches.size() == 1) {
            LabRoutingLookupDao.Patient m = matches.get(0);
            if (m.demographicNo() > 0) {
                String mrp = (m.providerNo() != null && !m.providerNo().isBlank()) ? m.providerNo().trim() : null;
                return new MatchedPatient(m.demographicNo(), mrp);
            }
        }
        return new MatchedPatient(null, null);
    }

    private record ProviderRoutingOutcome(
            List<String> routedProviders, boolean reopenedForAmendmentOrCancellation) {
    }

    private ProviderRoutingOutcome routeToProviders(
            int labNumber,
            OlisNormalizedReport report,
            String explicitProviderNo,
            String mrpProviderNo,
            List<Integer> priorLabNos,
            Date timestamp) {

        Set<String> targetProviders = new LinkedHashSet<>();

        // Match ordering and copied-to providers against Ontario practitioner / OHIP billing numbers
        addMatchedProviders(targetProviders, report.orderingProvider());
        for (PractitionerInfo cc : report.copiedToProviders()) {
            addMatchedProviders(targetProviders, cc);
        }

        if (explicitProviderNo != null && !explicitProviderNo.isBlank()
                && !ProviderLabRoutingDao.UNCLAIMED_PROVIDER.equals(explicitProviderNo.trim())) {
            targetProviders.add(explicitProviderNo.trim());
        }

        // Inspect prior versions in the Placer Group / Filler Order chain for acknowledged routings
        boolean amendmentOrCancellation = report.reportStatus().isAmendmentOrCancellation();
        boolean reopened = false;
        Set<String> priorProviders = new LinkedHashSet<>();
        for (Integer priorLabNo : priorLabNos) {
            List<ProviderLabRoutingModel> priorRoutings = providerLabRoutingDao.findAllLabRoutingByIdandType(
                    priorLabNo, ProviderLabRoutingDao.LAB_TYPE.HL7.name());
            if (priorRoutings == null) {
                continue;
            }
            for (ProviderLabRoutingModel prior : priorRoutings) {
                if (prior == null || prior.getProviderNo() == null || prior.getProviderNo().isBlank()) {
                    continue;
                }
                String pNo = prior.getProviderNo().trim();
                if (!ProviderLabRoutingDao.UNCLAIMED_PROVIDER.equals(pNo)) {
                    priorProviders.add(pNo);
                }
                if (amendmentOrCancellation
                        && prior.getStatus() != null
                        && "A".equals(prior.getStatus().trim().toUpperCase(Locale.ROOT))) {
                    reopened = true;
                }
            }
        }

        // On amendment/correction/cancellation, ensure every provider who saw/acknowledged prior
        // versions gets the new version as unread ("N") so changes are never missed.
        if (amendmentOrCancellation) {
            targetProviders.addAll(priorProviders);
        }

        if (targetProviders.isEmpty() && mrpProviderNo != null && !mrpProviderNo.isBlank()
                && !ProviderLabRoutingDao.UNCLAIMED_PROVIDER.equals(mrpProviderNo.trim())) {
            targetProviders.add(mrpProviderNo.trim());
        }

        if (targetProviders.isEmpty()) {
            targetProviders.add(ProviderLabRoutingDao.UNCLAIMED_PROVIDER);
        }

        String hl7LabType = ProviderLabRoutingDao.LAB_TYPE.HL7.name();
        String newStatus = ProviderLabRoutingDao.STATUS.N.name();
        List<String> routed = new ArrayList<>(targetProviders.size());

        for (String providerNo : targetProviders) {
            List<ProviderLabRoutingModel> existing = providerLabRoutingDao.findByLabNoAndLabTypeAndProviderNo(
                    labNumber, hl7LabType, providerNo);
            if (existing != null && !existing.isEmpty()) {
                routed.add(providerNo);
                continue;
            }
            ProviderLabRoutingModel row = new ProviderLabRoutingModel(
                    providerNo, labNumber, newStatus, "", timestamp, hl7LabType);
            providerLabRoutingDao.persist(row);
            routed.add(providerNo);
        }

        return new ProviderRoutingOutcome(routed, reopened);
    }

    private void addMatchedProviders(Set<String> targetProviders, PractitionerInfo practitioner) {
        if (practitioner == null || practitioner.identifier().isEmpty()) {
            return;
        }
        String id = practitioner.identifier();
        boolean matchedForPractitioner = false;
        List<String> byPractitionerNo = labRoutingLookupDao.findProviders("practitionerno", id, true, null, false);
        if (byPractitionerNo != null) {
            for (String p : byPractitionerNo) {
                if (p != null && !p.isBlank() && !ProviderLabRoutingDao.UNCLAIMED_PROVIDER.equals(p.trim())) {
                    targetProviders.add(p.trim());
                    matchedForPractitioner = true;
                }
            }
        }
        if (!matchedForPractitioner) {
            List<String> byOhip = labRoutingLookupDao.findProviders("ohip_no", id, true, null, false);
            if (byOhip != null) {
                for (String p : byOhip) {
                    if (p != null && !p.isBlank() && !ProviderLabRoutingDao.UNCLAIMED_PROVIDER.equals(p.trim())) {
                        targetProviders.add(p.trim());
                    }
                }
            }
        }
    }

    private int persistMeasurements(
            int labNumber,
            int demographicNo,
            OlisNormalizedReport report,
            OlisHl7DisplayHandler handler,
            Date createDate) {

        int filedCount = 0;
        String labNoStr = String.valueOf(labNumber);
        String labName = firstNonBlank(handler.getPatientLocation(),
                report.reportingLab() != null ? report.reportingLab().displayLabel() : "");
        String accession = handler.getAccessionNum();

        List<TestRequestRecord> requests = report.testRequests();
        for (int obrIdx = 0; obrIdx < requests.size(); obrIdx++) {
            TestRequestRecord req = requests.get(obrIdx);
            List<ObservationRecord> flatObs = new ArrayList<>();
            flattenObservations(req.observations(), flatObs);

            for (int obxIdx = 0; obxIdx < flatObs.size(); obxIdx++) {
                ObservationRecord obs = flatObs.get(obxIdx);

                // Strict blocked-data isolation: never write unoverridden blocked values to measurements
                if ((obs.blocked() || req.testRequestBlocked() || report.patient().patientLevelBlocked())
                        && !(obs.sensitiveOverride() || report.overrideApplied())) {
                    continue;
                }

                String rawValue = obs.value();
                String normalizedValue = rawValue == null ? "" : rawValue.trim().toUpperCase(Locale.ROOT);
                String normalizedStatus = obs.resultStatus().trim().toUpperCase(Locale.ROOT);
                String normalizedType = obs.valueType().trim().toUpperCase(Locale.ROOT);
                if (normalizedValue.isEmpty() || "DNR".equals(normalizedValue)
                        || "DNS".equals(normalizedStatus)
                        || "ED".equals(normalizedType)) {
                    continue;
                }

                String cleanValue = stripBreakMarkers(rawValue).trim();
                if (cleanValue.isEmpty() || cleanValue.codePointCount(0, cleanValue.length())
                        > Measurement.DATA_FIELD_MAX_LENGTH) {
                    continue;
                }

                // When the specimen was collected, or else the day the report itself carries. Never the
                // time of the import: an old value filed as observed today would be read as the newest one.
                String obsTimestamp = "";
                Date observedDate = null;
                for (String stated : List.of(obs.observationTimestamp(), req.specimenCollectedAt(),
                        report.issuedTimestamp())) {
                    observedDate = OlisObservationTime.read(stated);
                    if (observedDate != null) {
                        obsTimestamp = OlisObservationTime.storedText(stated);
                        break;
                    }
                }
                if (observedDate == null) {
                    LOGGER.warn("No readable collection time or report date for OLIS lab {}, OBX {}-{}; "
                            + "the result is not filed as a measurement", LogSafe.sanitize(labNoStr), obrIdx, obxIdx);
                    continue;
                }

                String identifier = obs.observationCode().trim();
                String obsName = !obs.observationName().isEmpty() ? obs.observationName() : identifier;
                String measType = "";
                String measInst = "";
                if (!identifier.isEmpty()) {
                    List<Object[]> mapped = measurementMapDao.findOntarioFlowsheet(identifier, null, true);
                    if (mapped != null && !mapped.isEmpty() && mapped.get(0).length >= 2) {
                        measType = mapped.get(0)[0] == null ? "" : mapped.get(0)[0].toString();
                        measInst = mapped.get(0)[1] == null ? "" : mapped.get(0)[1].toString();
                    } else {
                        List<Object[]> fallback = measurementMapDao.findMeasurements("FLOWSHEET", identifier, "%");
                        if (fallback != null && !fallback.isEmpty() && fallback.get(0).length >= 3) {
                            if (fallback.get(0)[1] instanceof MeasurementMap mm) {
                                measType = mm.getIdentCode() == null ? "" : mm.getIdentCode();
                            }
                            if (fallback.get(0)[2] instanceof MeasurementType mt) {
                                measInst = mt.getMeasuringInstruction() == null ? "" : mt.getMeasuringInstruction();
                            }
                        }
                    }
                }

                String joinedComments = String.join("\n", obs.observationNotes());
                String sanitizedComment = truncateCodePoints(stripBreakMarkers(joinedComments),
                        Measurement.COMMENTS_MAX_LENGTH);

                Measurement measurement = new Measurement();
                measurement.setType(measType);
                measurement.setDemographicId(demographicNo);
                measurement.setProviderNo("0");
                measurement.setDataField(cleanValue);
                measurement.setMeasuringInstruction(measInst);
                measurement.setDateObserved(observedDate);
                measurement.setCreateDate(createDate);
                measurement.setAppointmentNo(0);
                measurement.setComments(sanitizedComment);
                measurementDao.persist(measurement);

                Integer measurementId = measurement.getId();
                if (measurementId == null) {
                    continue;
                }

                Map<String, String> extensions = new LinkedHashMap<>();
                extensions.put("lab_no", labNoStr);
                extensions.put("identifier", identifier);
                extensions.put("name", obsName);
                if (!sanitizedComment.isEmpty()) {
                    extensions.put("comments", sanitizedComment);
                }
                extensions.put("abnormal", MessageHandler.measurementFlag(handler, obrIdx, obxIdx, obs.abnormalFlag()));
                if (!obs.abnormalFlag().isEmpty()) {
                    extensions.put("abnormal_source", obs.abnormalFlag());
                }
                if (!obs.resultStatus().isEmpty()) {
                    extensions.put("olis_status", obs.resultStatus());
                }
                extensions.put("other_id", obrIdx + "-" + obxIdx);
                if (!labName.isEmpty()) {
                    extensions.put("labname", labName);
                }
                if (!accession.isEmpty()) {
                    extensions.put("accession", accession);
                }
                extensions.put("datetime", obsTimestamp);
                if (!req.specimenCollectedAt().isEmpty()) {
                    extensions.put("request_datetime", OlisObservationTime.storedText(req.specimenCollectedAt()));
                }
                if (!obs.units().isEmpty()) {
                    extensions.put("unit", obs.units());
                }
                if (!obs.referenceRange().isEmpty()) {
                    extensions.put("range", obs.referenceRange());
                }
                if (obs.sensitiveOverride() || report.overrideApplied()) {
                    extensions.put("sensitive_override", "true");
                }

                for (Map.Entry<String, String> extEntry : extensions.entrySet()) {
                    MeasurementsExt ext = new MeasurementsExt(measurementId);
                    ext.setKeyVal(extEntry.getKey());
                    ext.setVal(extEntry.getValue());
                    measurementsExtDao.persist(ext);
                }
                filedCount++;
            }
        }
        return filedCount;
    }

    private static void flattenObservations(List<ObservationRecord> source, List<ObservationRecord> target) {
        for (ObservationRecord obs : source) {
            target.add(obs);
            flattenObservations(obs.childObservations(), target);
        }
    }

    private String formatObrDateForStorage(String rawDate) {
        if (rawDate != null && !rawDate.isBlank()) {
            String trimmed = rawDate.trim();
            if (trimmed.matches("^[0-9]{4}-[0-9]{2}-[0-9]{2} [0-9]{2}:[0-9]{2}:[0-9]{2}$")) {
                return trimmed;
            }
            if (trimmed.matches("^[0-9]{4}-[0-9]{2}-[0-9]{2}$")) {
                return trimmed + " 00:00:00";
            }
            Date parsed = ObservationTime.parse(trimmed);
            if (parsed != null) {
                return OBR_DATE_FORMAT.format(LocalDateTime.ofInstant(parsed.toInstant(), ZoneOffset.UTC));
            }
            String digits = trimmed.replaceAll("[^0-9]", "");
            if (digits.length() >= 8) {
                String ymd = digits.substring(0, 4) + "-" + digits.substring(4, 6) + "-" + digits.substring(6, 8);
                if (digits.length() >= 14) {
                    return ymd + " " + digits.substring(8, 10) + ":" + digits.substring(10, 12) + ":"
                            + digits.substring(12, 14);
                }
                return ymd + " 00:00:00";
            }
            if (digits.length() == 6) {
                return digits.substring(0, 4) + "-" + digits.substring(4, 6) + "-01 00:00:00";
            }
            if (digits.length() == 4) {
                return digits + "-01-01 00:00:00";
            }
        }
        Instant now = clock.instant();
        return OBR_DATE_FORMAT.format(LocalDateTime.ofInstant(now, ZoneOffset.UTC));
    }

    private static String resolveDiscipline(OlisNormalizedReport report, OlisHl7DisplayHandler handler) {
        if (report.discipline() != null && !report.discipline().isBlank()) {
            return report.discipline().trim();
        }
        StringJoiner joiner = new StringJoiner("/");
        List<String> headers = handler.getHeaders();
        if (headers != null) {
            for (String h : headers) {
                if (h != null && !h.isBlank()) {
                    joiner.add(h.trim());
                }
            }
        }
        String joined = joiner.toString();
        return joined.isEmpty() ? "OLIS" : joined;
    }

    private static String stripBreakMarkers(String text) {
        if (text == null) {
            return "";
        }
        return text.replaceAll("(?i)<br\\s*/?>", " ");
    }

    private static String truncateCodePoints(String text, int maxCodePoints) {
        if (text == null) {
            return "";
        }
        if (text.codePointCount(0, text.length()) <= maxCodePoints) {
            return text;
        }
        return text.substring(0, text.offsetByCodePoints(0, maxCodePoints));
    }

    private static String mergeLabLabels(List<Hl7TextInfo> history, String incoming) {
        Set<String> merged = labelTokens(incoming);
        if (history != null) {
            for (Hl7TextInfo prior : history) {
                if (prior == null) {
                    continue;
                }
                Set<String> previous = labelTokens(prior.getLabel());
                previous.removeAll(merged);
                previous.addAll(merged);
                merged = previous;
            }
        }
        return String.join(" | ", merged);
    }

    private static Set<String> labelTokens(String label) {
        Set<String> tokens = new LinkedHashSet<>();
        if (label == null || label.isBlank()) {
            return tokens;
        }
        for (String token : label.split("\\|")) {
            String trimmed = token.trim();
            if (!trimmed.isEmpty()) {
                tokens.add(trimmed);
            }
        }
        return tokens;
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()) {
                return v.trim();
            }
        }
        return "";
    }
}
