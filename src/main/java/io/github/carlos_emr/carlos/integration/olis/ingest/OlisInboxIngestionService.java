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
import io.github.carlos_emr.carlos.commn.dao.MeasurementMapDao;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.Hl7TextInfo;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessage;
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
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.PractitionerInfo;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.ReportStatus;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.TestRequestRecord;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisParseException;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisPolledPageParser;
import io.github.carlos_emr.carlos.integration.olis.service.OlisPollIngestionCallback;
import io.github.carlos_emr.carlos.lab.FileUploadCheck;
import io.github.carlos_emr.carlos.lab.ca.all.LabMeasurementFilingService;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.Factory;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.OlisHl7DisplayHandler;
import io.github.carlos_emr.carlos.lab.ca.all.util.LabVersionChain;
import io.github.carlos_emr.carlos.lab.ca.all.util.ObservationTime;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.StringJoiner;
import java.util.TreeSet;
import java.util.concurrent.locks.Lock;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.apache.logging.log4j.Logger;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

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
 *   <li>A report that is already stored is not stored again, but it reaches the inbox and the chart
 *       of whoever fetched it, once. This needs {@code READ_COMMITTED}: after waiting for the routing
 *       lock, the entries that another import just committed must be visible.</li>
 *   <li>Blocked observations without an audited clinician consent override are NEVER written as
 *       raw values into {@code measurements}. {@link OlisReportMeasurements} decides which results
 *       are filed, and {@link LabMeasurementFilingService} replaces the values of earlier copies.</li>
 * </ul>
 *
 * @since 2026-12-20
 */
public class OlisInboxIngestionService implements OlisPollIngestionCallback {

    /** Service name stored on {@code hl7TextMessage.serviceName} for OLIS imports. */
    public static final String OLIS_SERVICE_NAME = "OLIS";

    private static final Logger LOGGER = MiscUtils.getLogger();
    private static final String REJECT_DUPLICATE = "reject duplicate";

    /**
     * What a provider record may state as its licence type, for each licence type of OLIS. A college keeps a member's
     * number when the class of the licence changes, so the record of a nurse practitioner may still say nurse. Many
     * records state no type; their number is taken for one of the College of Physicians and Surgeons only.
     */
    private static final Map<String, Set<String>> PROVIDER_LICENCE_TYPES = Map.of(
            "MDL", Set.of("MDL", "CPSO", ""),
            "NPL", Set.of("NPL", "CNO", "CNORNP", "CNORN", "CNORPN"),
            "ML", Set.of("ML", "CMO"),
            "PHARM", Set.of("PHARM", "OCP"),
            "DDSL", Set.of("DDSL"),
            "NAT", Set.of("NAT"));

    private static final DateTimeFormatter OBR_DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final OlisHl7v251ResponseParser hl7Parser;
    private final OlisFhirBundleParser fhirParser;
    private final OlisFhirToHl7Converter fhirToHl7Converter;
    private final Hl7TextMessageDao hl7TextMessageDao;
    private final Hl7TextInfoDao hl7TextInfoDao;
    private final ProviderLabRoutingDao providerLabRoutingDao;
    private final PatientLabRoutingDao patientLabRoutingDao;
    private final LabRoutingLookupDao labRoutingLookupDao;
    private final OlisPatientResolver patientResolver;
    private final OlisRecipientResolver recipientResolver;
    private final MeasurementMapDao measurementMapDao;
    private final LabMeasurementFilingService measurementFiling;
    private final OscarLogDao auditLog;
    private final Clock clock;
    private final OlisPolledPageParser polledPageParser;
    private final TransactionTemplate perReport;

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
     * @param labRoutingLookupDao   LabRoutingLookupDao provider matcher DAO
     * @param patientResolver       OlisPatientResolver finds the chart of a report that nobody imports into one
     * @param recipientResolver     OlisRecipientResolver finds the inboxes that a report goes to
     * @param measurementMapDao     MeasurementMapDao LOINC-to-flowsheet mapping DAO
     * @param measurementFiling     LabMeasurementFilingService files a report's measurements after its commit
     * @param auditLog              OscarLogDao the audit log, which names each rejected copy once
     * @param clock                 Clock UTC clock
     * @param transactionManager    PlatformTransactionManager commits the reports of a polled page one by one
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
            OlisPatientResolver patientResolver,
            OlisRecipientResolver recipientResolver,
            MeasurementMapDao measurementMapDao,
            LabMeasurementFilingService measurementFiling,
            OscarLogDao auditLog,
            Clock clock,
            PlatformTransactionManager transactionManager) {
        this.hl7Parser = Objects.requireNonNull(hl7Parser, "hl7Parser");
        this.fhirParser = Objects.requireNonNull(fhirParser, "fhirParser");
        this.fhirToHl7Converter = Objects.requireNonNull(fhirToHl7Converter, "fhirToHl7Converter");
        this.hl7TextMessageDao = Objects.requireNonNull(hl7TextMessageDao, "hl7TextMessageDao");
        this.hl7TextInfoDao = Objects.requireNonNull(hl7TextInfoDao, "hl7TextInfoDao");
        this.providerLabRoutingDao = Objects.requireNonNull(providerLabRoutingDao, "providerLabRoutingDao");
        this.patientLabRoutingDao = Objects.requireNonNull(patientLabRoutingDao, "patientLabRoutingDao");
        this.labRoutingLookupDao = Objects.requireNonNull(labRoutingLookupDao, "labRoutingLookupDao");
        this.patientResolver = Objects.requireNonNull(patientResolver, "patientResolver");
        this.recipientResolver = Objects.requireNonNull(recipientResolver, "recipientResolver");
        this.measurementMapDao = Objects.requireNonNull(measurementMapDao, "measurementMapDao");
        this.measurementFiling = Objects.requireNonNull(measurementFiling, "measurementFiling");
        this.auditLog = Objects.requireNonNull(auditLog, "auditLog");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.polledPageParser = new OlisPolledPageParser(hl7Parser);
        this.perReport = new TransactionTemplate(Objects.requireNonNull(transactionManager, "transactionManager"));
        this.perReport.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.perReport.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    /**
     * Implements {@link OlisPollIngestionCallback#ingestResponsePage} for scheduled and manual
     * {@code Z04} / {@code Z06} HL7 v2.5.1 polling cycles. A report that cannot be read or stored is named in the
     * summary and does not keep the others of the page out of the inbox.
     *
     * @param hl7ResponsePayload String raw HL7 v2.5.1 {@code RSP^K11} / {@code ORU^R01} payload
     * @param target             OlisProviderPollState polling target metadata
     * @param actor              String operator provider number or {@code SYSTEM}
     * @return IngestionPageSummary counts and optional {@code DSC-1} continuation pointer
     * @throws OlisTransportException if OLIS did not accept the query, so that the poll keeps its start time
     */
    @Override
    public IngestionPageSummary ingestResponsePage(
            String hl7ResponsePayload, OlisProviderPollState target, String actor) {
        if (hl7ResponsePayload == null || hl7ResponsePayload.isBlank()) {
            throw notAcknowledged();
        }
        OlisPolledPageParser.PolledPage page = polledPageParser.parse(hl7ResponsePayload);
        OlisHl7v251ResponseParser.OlisHl7ParseResult parsed = page.readable();
        requireAcceptedQuery(parsed.acknowledgementCode(), parsed.queryResponseStatus());
        String targetProviderNo = (target != null
                && OlisProviderPollState.SCOPE_PROVIDER_Z04.equals(target.getScopeType())
                && target.getProviderNo() != null && !target.getProviderNo().isBlank())
                ? target.getProviderNo().trim() : null;

        int ingested = 0;
        int duplicates = 0;
        List<MissingReport> missing = new ArrayList<>();
        for (OlisPolledPageParser.UnreadableOrder order : page.unreadable()) {
            missing.add(new MissingReport(order.orderNumber(), changeTime(order.lastUpdatedTimestamp()), false));
        }
        for (OlisNormalizedReport report : parsed.reports()) {
            try {
                OlisIngestionResult result = ingestNormalizedReport(report, null, targetProviderNo, actor);
                if (result.status() == OlisIngestionResult.Status.INGESTED) {
                    ingested++;
                } else if (result.status() == OlisIngestionResult.Status.DUPLICATE_SKIPPED) {
                    duplicates++;
                }
            } catch (OlisParseException unreadable) {
                LOGGER.warn("A polled OLIS report could not be read: {}", unreadable.getErrorCode());
                missing.add(missing(report, false));
            } catch (RuntimeException notStored) {
                // Only the class: the text of the exception can quote what was to be stored.
                LOGGER.error("A polled OLIS report could not be stored: {}", notStored.getClass().getSimpleName());
                missing.add(missing(report, true));
            }
        }
        List<Instant> changeTimes = Stream.concat(
                parsed.reports().stream().map(report -> changeTime(report.lastUpdatedTimestamp())),
                page.unreadable().stream().map(order -> changeTime(order.lastUpdatedTimestamp())))
                .filter(Objects::nonNull).toList();
        return new IngestionPageSummary(parsed.reports().size() + page.unreadable().size(), ingested, duplicates,
                parsed.continuationPointer(), changeTimes, missing);
    }

    private static MissingReport missing(OlisNormalizedReport report, boolean readable) {
        return new MissingReport(
                firstNonBlank(report.placerGroupNumber(), report.accessionNumber(), report.fillerOrderNumber()),
                changeTime(report.lastUpdatedTimestamp()), readable);
    }

    /** {@code OBR-22}, which the parser gives in the clinic's time. In the repeated hour of autumn the earlier one. */
    private static Instant changeTime(String lastUpdatedTimestamp) {
        try {
            return LocalDateTime.parse(lastUpdatedTimestamp, OBR_DATE_FORMAT)
                    .atZone(ZoneId.systemDefault()).toInstant();
        } catch (DateTimeParseException notAFullTime) {
            return null;
        }
    }

    /**
     * OLIS accepted a query only when {@code MSA-1} is {@code AA} and {@code QAK-2} is {@code OK} or {@code NF};
     * warnings such as 320 may come with it. Any other answer says nothing about the period that was asked for,
     * so the poll has to fail and ask for it again.
     */
    private static void requireAcceptedQuery(String acknowledgement, String queryStatus) {
        if ("AA".equals(acknowledgement) && ("OK".equals(queryStatus) || "NF".equals(queryStatus))) {
            return;
        }
        if ("AR".equals(acknowledgement) || "AR".equals(queryStatus)) {
            throw new OlisTransportException("HL7_APP_REJECT", "AR", "OLIS refused the polling query");
        }
        if ("AE".equals(acknowledgement) || "AE".equals(queryStatus)) {
            throw new OlisTransportException("HL7_APP_ERROR", "AE", "OLIS answered the polling query with an error");
        }
        throw notAcknowledged();
    }

    private static OlisTransportException notAcknowledged() {
        return new OlisTransportException("HL7_NOT_ACKNOWLEDGED", "NO_ACKNOWLEDGEMENT",
                "The OLIS answer does not say that the polling query was accepted");
    }

    /**
     * Parses and ingests an OLIS FHIR R4 {@code Bundle} (JSON or XML) imported by a clinician.
     *
     * @param fhirPayload           String FHIR R4 JSON or XML bundle payload
     * @param xml                   boolean {@code true} for XML, {@code false} for JSON
     * @param explicitDemographicNo Integer explicit chart demographic number (nullable); a merged chart leads to
     *                              the one that remains
     * @param explicitProviderNo    String importing clinician provider number (nullable)
     * @param overrideApplied       boolean {@code true} when imported under an audited consent override
     * @param actor                 String importing provider number
     * @return List&lt;OlisIngestionResult&gt; per-report ingestion results
     */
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
            results.add(ingestNormalizedReport(effective, explicitDemographicNo, explicitProviderNo, actor));
        }
        return results;
    }

    /** A merge or a card change has invalidated the chart checked for a search result. */
    public static final class ChartChangedException extends RuntimeException {
        private static final long serialVersionUID = 1L;
    }

    /**
     * Imports one report from a search into the chart authorized for the batch.
     *
     * @param report OlisNormalizedReport report selected for import
     * @param chart int open chart
     * @param approvedDestination int chart checked for access and patient identity after following merges
     * @param providerNo String importing clinician
     * @return OlisIngestionResult persisted or deduplicated report
     * @throws ChartChangedException if the destination changed or the patient's card now conflicts
     */
    public OlisIngestionResult importIntoChart(
            OlisNormalizedReport report, int chart, int approvedDestination, String providerNo) {
        return ingestNormalizedReport(report, chart, providerNo, providerNo, approvedDestination);
    }

    /**
     * Persists a single normalized OLIS report into {@code hl7TextMessage} ({@code type = "OLIS_HL7"}),
     * {@code hl7TextInfo}, {@code patientLabRouting} ({@code lab_type = "HL7"}),
     * {@code providerLabRouting} ({@code lab_type = "HL7"}), and discrete {@code measurements} /
     * {@code measurementsExt} rows with idempotent deduplication and Placer Group version chaining.
     *
     * <p>It opens its own transaction, whatever the caller has open: a second copy that arrives at the same
     * moment waits until this one is committed, and then finds it.</p>
     *
     * @param report                OlisNormalizedReport canonical normalized report
     * @param explicitDemographicNo Integer optional chart demographic ID override; a merged chart leads to the one
     *                              that remains. A report for a chart is one that somebody fetched by hand
     * @param explicitProviderNo    String optional target clinician provider number; whoever fetched the report by
     *                              hand gets it unread, for any other target the forwarding rules apply
     * @param actor                 String operator or {@code SYSTEM}
     * @return OlisIngestionResult persisted or deduplicated ingestion result
     */
    public OlisIngestionResult ingestNormalizedReport(
            OlisNormalizedReport report,
            Integer explicitDemographicNo,
            String explicitProviderNo,
            String actor) {
        return ingestNormalizedReport(report, explicitDemographicNo, explicitProviderNo, actor, null);
    }

    private OlisIngestionResult ingestNormalizedReport(
            OlisNormalizedReport report, Integer explicitDemographicNo, String explicitProviderNo,
            String actor, Integer approvedDestination) {
        // No row exists yet that a first copy could lock in the database.
        Lock sameReport = FileUploadCheck.contentLock(
                firstNonBlank(report.placerGroupNumber(), report.accessionNumber(), report.fillerOrderNumber()));
        sameReport.lock();
        try {
            return perReport.execute(status -> ingestNormalizedReportInternal(
                    report, explicitDemographicNo, explicitProviderNo, actor, approvedDestination));
        } finally {
            sameReport.unlock();
        }
    }

    private OlisIngestionResult ingestNormalizedReportInternal(
            OlisNormalizedReport report,
            Integer explicitDemographicNo,
            String explicitProviderNo,
            String actor,
            Integer approvedDestination) {
        String canonicalEr7 = canonicalEr7(report);
        String encodedBase64 = encodeForStorage(canonicalEr7);
        String fingerprint = report.contentFingerprint();

        // Parse canonical ER7 through OlisHl7DisplayHandler so stored metadata matches display rendering 100%
        OlisHl7DisplayHandler handler = parseDisplayHandler(canonicalEr7);

        String accessionNum = truncate(
                firstNonBlank(report.accessionNumber(), report.placerGroupNumber(), handler.getAccessionNum()), 255);
        String fillerOrderNum = truncate(
                firstNonBlank(report.fillerOrderNumber(), handler.getFillerOrderNumber(), accessionNum), 50);

        // Resolve patient first so version-chain lookups stay strictly scoped to the same patient and OLIS_HL7 source
        OlisPatientResolver.Match matchedPatient = explicitDemographicNo != null && explicitDemographicNo > 0
                ? new OlisPatientResolver.Match(patientResolver.remainingChart(explicitDemographicNo), null)
                : patientResolver.resolve(report.patient());
        // Each report commits separately. A merge or a card edit can invalidate the batch's earlier checks.
        if (approvedDestination != null && (!approvedDestination.equals(matchedPatient.demographicNo())
                || patientResolver.hasConflictingCard(explicitDemographicNo, report.patient()))) {
            throw new ChartChangedException();
        }

        String sourceDate = firstNonBlank(handler.getServiceDate(), handler.getMsgDate());
        String obrDate = truncate(formatObrDateForStorage(sourceDate), 20);
        // Locate existing version chain (never overwriting or deleting prior versions)
        List<Hl7TextInfo> existingVersions = findExistingVersionChain(
                accessionNum, fillerOrderNum, matchedPatient.demographicNo(), handler.getNormalizedReport(), obrDate,
                sourceDate.isEmpty() ? encodedBase64 : null);
        List<Integer> priorLabNos = extractSortedLabNumbers(existingVersions);

        // The forwarding rules are for reports that arrive, not for one that its reader looked for.
        boolean fetchedByHand = explicitDemographicNo != null;

        // Idempotent deduplication across the version chain
        Integer duplicateLabNo = findDuplicateLabNumber(
                existingVersions, encodedBase64, report, handler.getNormalizedReport());
        if (duplicateLabNo != null) {
            LOGGER.info("Skipping duplicate OLIS report already stored as lab {}", duplicateLabNo);
            return deliverStoredReport(report, duplicateLabNo, fingerprint, priorLabNos,
                    matchedPatient.demographicNo(), recipients(Set.of(), explicitProviderNo, fetchedByHand),
                    "already stored", explicitProviderNo, actor);
        }

        // The laboratory may have sent the report over its own connection as well. Its copy also stands for this one
        // when OLIS has corrected the report since: stored now, the old values would look like the newest version.
        Integer laboratoryCopy = matchedPatient.demographicNo() == null ? null
                : findLaboratoryCopy(handler, chartReports(matchedPatient.demographicNo()));
        if (laboratoryCopy != null && (priorLabNos.isEmpty() || isSuperseded(handler, priorLabNos))
                && saysNothingNew(handler, laboratoryCopy)) {
            LOGGER.info("Skipping OLIS report that its laboratory has sent as lab {}", laboratoryCopy);
            return deliverStoredReport(report, laboratoryCopy, fingerprint, priorLabNos,
                    matchedPatient.demographicNo(),
                    recipients(namedProviders(report), explicitProviderNo, fetchedByHand),
                    "received from the laboratory", explicitProviderNo, actor);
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
        info.setObrDate(obrDate);
        info.setPriority(truncate(handler.getMsgPriority(), 1));
        info.setRequestingProvider(truncate(handler.getDocName(), 100));
        info.setDiscipline(truncate(resolveDiscipline(report, handler), 100));
        info.setReportStatus(truncate(handler.getOrderStatus(), 20));
        info.setAccessionNumber(accessionNum);
        info.setSendingFacility(truncate(firstNonBlank(handler.getPatientLocation(),
                report.reportingLab() != null ? report.reportingLab().displayLabel() : ""), 50));
        info.setFillerOrderNum(fillerOrderNum);

        // Labels of the versions of this report only: a report number is unique within its laboratory, so
        // another patient's report can carry the same one.
        List<Hl7TextInfo> labelHistory = existingVersions.stream()
                .sorted(Comparator.comparingInt(Hl7TextInfo::getLabNumber).reversed()).toList();
        String mergedLabel = truncate(mergeLabLabels(labelHistory, ""), 255);
        info.setLabel(mergedLabel);
        hl7TextInfoDao.persist(info);

        // 3. Persist PatientLabRouting with mandatory lab_type = "HL7" (#857)
        Date now = Date.from(clock.instant());
        persistPatientRouting(labNumber, matchedPatient.demographicNo() != null
                ? matchedPatient.demographicNo() : PatientLabRoutingDao.UNMATCHED, now);

        // 4. Resolve providers & reopen acknowledged prior versions on amendment/correction/cancellation
        ProviderRoutingOutcome routingOutcome = routeToProviders(
                labNumber, report, explicitProviderNo, fetchedByHand, matchedPatient.mrpProviderNo(),
                laboratoryCopy != null && priorLabNos.isEmpty() ? List.of(laboratoryCopy) : priorLabNos, now);

        // 5. File the measurements once this import has committed; they replace those of earlier copies
        int measurementsFiled = 0;
        if (matchedPatient.demographicNo() != null && matchedPatient.demographicNo() > 0) {
            var filing = OlisReportMeasurements.filing(report, handler, String.valueOf(labNumber),
                    matchedPatient.demographicNo(), accessionNum, fillerOrderNum, now, measurementMapDao,
                    measurementFiling::measurementValue);
            measurementFiling.fileAfterCommit(filing);
            measurementsFiled = filing.measurements().size();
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

    /**
     * Handles a report that is already stored. It is not stored again, but the recipients still
     * get it: it goes to their inbox once, and into the chart when the stored copy has none yet.
     * Entries that exist, unread or signed off, stay as they are.
     *
     * @param duplicateLabNo Integer the stored copy that says the same, from OLIS or from the laboratory
     * @param olisVersions   List&lt;Integer&gt; the stored copies from OLIS, in the order of their arrival
     */
    private OlisIngestionResult deliverStoredReport(
            OlisNormalizedReport report,
            Integer duplicateLabNo,
            String fingerprint,
            List<Integer> olisVersions,
            Integer demographicNo,
            Map<String, String> recipients,
            String reason,
            String explicitProviderNo,
            String actor) {
        // An older release fetched from a search page can have a higher lab number than its
        // correction. Put all later releases after it before choosing which copies to deliver.
        List<Integer> storedLabNos = new ArrayList<>(OlisNormalizedReport.orderedOlisVersions(olisVersions, this::releaseTime));
        // The laboratory's copy stands for the first one from OLIS, whenever it arrived.
        if (!storedLabNos.contains(duplicateLabNo)) {
            storedLabNos.addFirst(duplicateLabNo);
        }
        // Acknowledging, matching and filing hold the same locks; every caller takes them in this order.
        storedLabNos.stream().sorted().forEach(providerLabRoutingDao::lockRoutingReport);
        Date now = Date.from(clock.instant());

        int measurementsFiled = 0;
        if (demographicNo != null && demographicNo > 0 && linkUnmatchedCopies(olisVersions, demographicNo, now)) {
            measurementsFiled = measurementFiling.fileCurrentOlisCopyAfterCommit(olisVersions, demographicNo);
        }
        List<String> routed = recipients.entrySet().stream()
                .filter(recipient -> addToInbox(
                        storedLabNos, duplicateLabNo, recipient.getKey(), recipient.getValue(), now))
                .map(Map.Entry::getKey).toList();
        Integer chart = resolveExistingPatient(duplicateLabNo);
        logRejectedCopy(report, reason, duplicateLabNo, chart, explicitProviderNo, actor);

        return new OlisIngestionResult(
                OlisIngestionResult.Status.DUPLICATE_SKIPPED,
                duplicateLabNo,
                fingerprint,
                chart,
                routed,
                storedLabNos,
                false,
                measurementsFiled,
                LabAttachmentReference.stored(PatientLabRoutingDao.HL7, duplicateLabNo));
    }

    /** Links every copy that no chart holds yet, as matching the report by hand does. */
    private boolean linkUnmatchedCopies(List<Integer> storedLabNos, int demographicNo, Date now) {
        boolean linked = false;
        for (int labNo : storedLabNos) {
            List<PatientLabRouting> links = patientLabRoutingDao.findByLabNoAndLabTypeForUpdate(
                    labNo, PatientLabRoutingDao.HL7);
            if (links.stream().noneMatch(link -> link.getDemographicNo() != null && link.getDemographicNo() > 0)) {
                links.forEach(unmatched -> patientLabRoutingDao.remove(unmatched.getId()));
                persistPatientRouting(labNo, demographicNo, now);
                linked = true;
            }
        }
        return linked;
    }

    private void persistPatientRouting(int labNo, int demographicNo, Date now) {
        PatientLabRouting routing = new PatientLabRouting();
        routing.setLabNo(labNo);
        routing.setLabType(PatientLabRoutingDao.HL7);
        routing.setDemographicNo(demographicNo);
        routing.setCreated(now);
        routing.setDateModified(now);
        patientLabRoutingDao.persist(routing);
    }

    /**
     * Gives the provider an inbox entry for the fetched copy and for each copy listed after it, down
     * from the newest and only as far as the provider has none. A copy that OLIS released before the
     * fetched one but that was stored after it is left out. An unread entry of the unclaimed list goes,
     * because the report now has an owner; one that somebody already dealt with stays.
     */
    private boolean addToInbox(
            List<Integer> storedLabNos, int fetchedLabNo, String providerNo, String status, Date now) {
        boolean added = false;
        Date fetchedRelease = releaseTime(fetchedLabNo);
        for (int labNo : storedLabNos.subList(storedLabNos.indexOf(fetchedLabNo), storedLabNos.size()).reversed()) {
            Date release = releaseTime(labNo);
            if (release != null && fetchedRelease != null && release.before(fetchedRelease)) {
                continue;
            }
            List<ProviderLabRoutingModel> entries = providerLabRoutingDao.findAllLabRoutingByIdandType(
                    labNo, ProviderLabRoutingDao.LAB_TYPE.HL7.name());
            if (entries.stream().anyMatch(entry -> isFor(entry, providerNo))) {
                break;
            }
            persistInboxEntry(labNo, providerNo, status, now);
            for (ProviderLabRoutingModel entry : entries) {
                if (isFor(entry, ProviderLabRoutingDao.UNCLAIMED_PROVIDER)
                        && ProviderLabRoutingDao.STATUS.N.name().equals(entry.getStatus())) {
                    providerLabRoutingDao.remove(entry.getId());
                }
            }
            added = true;
        }
        return added;
    }

    /** Whether OLIS released a stored copy together with the arrived one or after it. */
    private boolean isSuperseded(OlisHl7DisplayHandler arrived, List<Integer> olisVersions) {
        Date release = ObservationTime.parse(arrived.getMsgDate());
        return release != null && olisVersions.stream().map(this::releaseTime)
                .anyMatch(stored -> stored != null && !stored.before(release));
    }

    /** When OLIS released a stored copy, or {@code null} when the copy does not say it or is not from OLIS. */
    private Date releaseTime(int labNo) {
        Hl7TextMessage stored = hl7TextMessageDao.find(labNo);
        if (stored == null || !LabType.OLIS_HL7.name().equals(stored.getType())) {
            return null;
        }
        try {
            return ObservationTime.parse(parseDisplayHandler(decode(stored)).getMsgDate());
        } catch (IllegalArgumentException | OlisParseException e) {
            return null;
        }
    }

    private static boolean isFor(ProviderLabRoutingModel entry, String providerNo) {
        return entry.getProviderNo() != null && providerNo.equals(entry.getProviderNo().trim());
    }

    private static boolean isRealProvider(String providerNo) {
        return providerNo != null && !providerNo.isBlank()
                && !ProviderLabRoutingDao.UNCLAIMED_PROVIDER.equals(providerNo.trim());
    }

    private void persistInboxEntry(int labNo, String providerNo, String status, Date now) {
        providerLabRoutingDao.persist(new ProviderLabRoutingModel(
                providerNo, labNo, status, "", now, ProviderLabRoutingDao.LAB_TYPE.HL7.name()));
    }

    /**
     * Records the copy that was not stored (OntarioMD OLIS06.03: who asked for it, for whom, why it was
     * rejected, and the order group, test request, collection and last update times that identify it).
     * The query itself is in the OLIS transaction log. A poll starts at the newest report it has, so that one comes
     * back every time; it is recorded once for each requesting provider.
     */
    private void logRejectedCopy(
            OlisNormalizedReport report, String reason, Integer storedLabNo, Integer demographicNo,
            String requestingProviderNo, String actor) {
        StringJoiner details = new StringJoiner("; ");
        details.add("reason=" + reason).add("removal=system").add("downloaded from=OLIS")
                .add("transport=" + report.sourceTransport())
                .add("requesting provider=" + (isRealProvider(requestingProviderNo) ? requestingProviderNo.trim() : "none"))
                .add("ORC.4=" + report.placerGroupNumber());
        for (TestRequestRecord request : report.testRequests()) {
            details.add("OBR.4=" + request.requestCode() + " OBR.7=" + request.specimenCollectedAt());
        }
        details.add("OBR.22=" + firstNonBlank(report.lastUpdatedTimestamp(), report.issuedTimestamp()));
        if (!auditLog.findByActionAndData(REJECT_DUPLICATE, details.toString()).isEmpty()) {
            return;
        }
        LogAction.addLog(actor, REJECT_DUPLICATE, LogConst.CON_HL7_LAB, String.valueOf(storedLabNo), null,
                demographicNo == null ? null : String.valueOf(demographicNo), details.toString());
    }

    private String canonicalEr7(OlisNormalizedReport report) {
        boolean mustRedactStorage = report.containsBlockedData() && !report.overrideApplied();
        return (!mustRedactStorage && report.rawHl7Message() != null && !report.rawHl7Message().isBlank())
                ? report.rawHl7Message()
                : fhirToHl7Converter.toHl7v251OruR01(report);
    }

    /**
     * Finds the reports that the laboratory has already sent to this chart over its own connection, so that whoever
     * looks at an OLIS search sees that the chart has them.
     *
     * @param reports List&lt;OlisNormalizedReport&gt; reports of the chart's patient
     * @param demographicNo int the chart
     * @return List&lt;OlisNormalizedReport&gt; those of them whose laboratory copy says the same
     */
    public List<OlisNormalizedReport> findReceivedFromLaboratory(List<OlisNormalizedReport> reports, int demographicNo) {
        List<Object[]> chartReports = chartReports(demographicNo);
        return reports.stream().filter(report -> {
            try {
                OlisHl7DisplayHandler handler = parseDisplayHandler(canonicalEr7(report));
                Integer laboratoryCopy = findLaboratoryCopy(handler, chartReports);
                return laboratoryCopy != null && saysNothingNew(handler, laboratoryCopy);
            } catch (OlisParseException unreadable) {
                return false; // The search still shows the report; an import says what is wrong with it.
            }
        }).toList();
    }

    /** The stored reports of the chart's patient, those in charts that are merged with it included. */
    private List<Object[]> chartReports(int demographicNo) {
        return patientResolver.chartsOfPatient(demographicNo).stream()
                .flatMap(chart -> hl7TextInfoDao.findByDemographicId(chart).stream()).toList();
    }

    /**
     * The newest copy of this report that its laboratory sent over its own connection to the same chart, whatever it
     * says. It stands for an earlier copy from OLIS that was not stored because of it: a correction from OLIS reaches
     * everyone who has it.
     */
    private Integer findLaboratoryCopy(OlisHl7DisplayHandler incoming, List<Object[]> chartReports) {
        String number = incoming.getNormalizedReport().placerGroupNumber();
        // Without a collection time the stored form would be the present time.
        String collected = incoming.getServiceDate().isBlank() ? "" : formatObrDateForStorage(incoming.getServiceDate());
        return chartReports.stream().map(row -> (Hl7TextInfo) row[0])
                .filter(info -> OlisLaboratoryCopy.isSameReport(
                        number, collected, info.getAccessionNumber(), info.getObrDate()))
                .map(Hl7TextInfo::getLabNumber).sorted(Comparator.reverseOrder())
                .filter(labNo -> {
                    Hl7TextMessage stored = hl7TextMessageDao.find(labNo);
                    return stored != null && !LabType.OLIS_HL7.name().equals(stored.getType());
                }).findFirst().orElse(null);
    }

    private boolean saysNothingNew(OlisHl7DisplayHandler incoming, int laboratoryCopy) {
        Hl7TextMessage stored = hl7TextMessageDao.find(laboratoryCopy);
        try {
            MessageHandler copy = Factory.getHandler(stored.getType(), decode(stored));
            return copy != null && OlisLaboratoryCopy.saysNothingNew(incoming, copy);
        } catch (IllegalArgumentException unreadable) {
            return false;
        }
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
            String accessionNum, String fillerOrderNum, Integer incomingDemographicNo,
            OlisNormalizedReport order, String obrDate, String undatedCopy) {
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
        // An undated report is indexed by receipt time. Reopening the very same copy months
        // later must use its original window, without admitting unrelated recycled numbers.
        String versionDate = undatedCopy == null ? obrDate : candidates.values().stream()
                .filter(info -> {
                    var message = hl7TextMessageDao.find(info.getLabNumber());
                    if (message == null || !undatedCopy.equals(message.getBase64EncodedeMessage())) return false;
                    var candidate = orderCandidate(incomingDemographicNo, info.getLabNumber(), order);
                    return candidate != null && candidate.eligible();
                })
                .map(Hl7TextInfo::getObrDate).filter(Objects::nonNull).min(String::compareTo).orElse(obrDate);
        Map<Integer, OlisNormalizedReport> patientReports = new LinkedHashMap<>();
        Set<Integer> issuerOnly = new HashSet<>();
        Consumer<Collection<Hl7TextInfo>> loadForPatient = rows -> {
            for (var candidate : rows) {
                if (!LabVersionChain.withinVersionWindow(candidate.getObrDate(), versionDate)) continue;
                int id = candidate.getLabNumber();
                var copy = orderCandidate(incomingDemographicNo, id, order);
                if (copy == null) continue;
                patientReports.put(id, copy.report());
                if (!copy.eligible()) issuerOnly.add(id);
            }
        };
        loadForPatient.accept(candidates.values());
        OlisOrderEvidence.checkIssuers(hl7TextInfoDao, order, accessionNum, fillerOrderNum,
                candidates.values(), patientReports, loadForPatient);
        if (incomingDemographicNo != null && incomingDemographicNo > 0) {
            OlisOrderEvidence.checkChartIssuers(order, patientReports, issuerOnly,
                    () -> patientResolver.conflictsWithCardHistory(incomingDemographicNo));
        }
        return order.matchingOrderVersions(patientReports, issuerOnly).stream()
                .filter(candidates::containsKey).map(candidates::get).toList();
    }

    /** A conflicting card can rule out a link to a third copy without an issuer, but cannot itself be linked. */
    private record OrderCandidate(OlisNormalizedReport report, boolean eligible) { }

    private OrderCandidate orderCandidate(
            Integer incomingDemo, int labNumber, OlisNormalizedReport incoming) {
        Hl7TextMessage stored = hl7TextMessageDao.find(labNumber);
        if (stored == null || !LabType.OLIS_HL7.name().equals(stored.getType())) return null;
        Integer existingDemo = resolveExistingPatient(labNumber);
        boolean bothFiled = incomingDemo != null && incomingDemo > 0 && existingDemo != null && existingDemo > 0;
        try {
            List<OlisNormalizedReport> reports = hl7Parser.parse(decode(stored)).reports();
            if (reports.size() != 1) {
                return null;
            }
            OlisNormalizedReport copy = reports.getFirst();
            boolean samePatient = bothFiled
                    ? incomingDemo.equals(existingDemo) || patientResolver.chartsOfPatient(incomingDemo).contains(existingDemo)
                    : OlisPatientIdentity.sameReportedPatient(copy.patient(), incoming.patient());
            if (!samePatient) {
                return OlisPatientIdentity.suppliesCardIssuer(incoming.patient(), copy.patient())
                        ? new OrderCandidate(copy, false) : null;
            }
            if (bothFiled) return new OrderCandidate(copy, true);
            // Before joining a version chain, check the unmatched copy against the other copy's
            // chart. Duplicate delivery can link every unmatched version and file its measurements.
            boolean conflict = (incomingDemo != null && incomingDemo > 0
                    && patientResolver.hasConflictingCard(incomingDemo, copy.patient()))
                    || (existingDemo != null && existingDemo > 0
                    && patientResolver.hasConflictingCard(existingDemo, incoming.patient()));
            return new OrderCandidate(copy, !conflict);
        } catch (IllegalArgumentException | OlisParseException unreadable) {
            return null;
        }
    }

    private static String decode(Hl7TextMessage stored) {
        return new String(Base64.getMimeDecoder().decode(
                Objects.toString(stored.getBase64EncodedeMessage(), "")), StandardCharsets.UTF_8);
    }

    private static String truncate(String value, int maxLen) {
        if (value == null) {
            return "";
        }
        String trimmed = value.trim();
        return trimmed.length() <= maxLen ? trimmed : trimmed.substring(0, maxLen);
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

    private static String encodeForStorage(String er7) {
        return Base64.getEncoder().encodeToString(er7.getBytes(StandardCharsets.UTF_8));
    }

    private Integer findDuplicateLabNumber(
            List<Hl7TextInfo> existingVersions,
            String incomingBase64,
            OlisNormalizedReport incoming,
            OlisNormalizedReport readBack) {
        if (existingVersions.isEmpty()) {
            return null;
        }
        // A stored copy is compared as it reads now. A report that came with others in one answer was stored as
        // the converter wrote it, and comes back as OLIS wrote it when it is alone in a later answer. Copies from
        // earlier builds use other field positions (see OlisHl7Layout), times in UTC and no status of the whole
        // report, so their text differs.
        Set<String> incomingFingerprints = new HashSet<>();
        incomingFingerprints.add(incoming.contentFingerprint());
        incomingFingerprints.add(readBack.contentFingerprint());
        for (String storedForm : List.of(fhirToHl7Converter.toHl7v251OruR01(incoming),
                fhirToHl7Converter.toHl7v251OruR01AsEarlierBuilds(incoming))) {
            try {
                for (OlisNormalizedReport asStored : hl7Parser.parse(storedForm).reports()) {
                    // An old copy lacks the report-level status. It can make a withdrawal look
                    // identical to the final report whose readings it must replace.
                    if (asStored.reportStatus().toHl7Code().equals(readBack.reportStatus().toHl7Code())) {
                        incomingFingerprints.add(asStored.contentFingerprint());
                    }
                }
            } catch (IllegalArgumentException | OlisParseException ignored) {
                // The other fingerprints still recognise the copies they stand for
            }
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
                List<OlisNormalizedReport> storedReports = hl7Parser.parse(decode(stored)).reports();
                for (OlisNormalizedReport storedReport : storedReports) {
                    // The first copy naming a card issuer adds patient identity evidence. Keep it as
                    // a version so a later correction from another province cannot claim this order.
                    String issuer = readBack.patient().hinProvince();
                    if (!issuer.isEmpty() && !issuer.equals(storedReport.patient().hinProvince())) {
                        continue;
                    }
                    if (incomingFingerprints.contains(storedReport.contentFingerprint())) {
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

    private record ProviderRoutingOutcome(
            List<String> routedProviders, boolean reopenedForAmendmentOrCancellation) {
    }

    /** The clinicians whom the report names. */
    private Set<String> namedProviders(OlisNormalizedReport report) {
        Set<String> named = new LinkedHashSet<>();
        addMatchedProviders(named, report.orderingProvider());
        for (PractitionerInfo cc : report.copiedToProviders()) {
            addMatchedProviders(named, cc);
        }
        addMatchedProviders(named, report.attendingProvider());
        addMatchedProviders(named, report.admittingProvider());
        return named;
    }

    /** Whose inboxes a report goes to, each with the status of the entry. */
    private Map<String, String> recipients(Set<String> clinicians, String requester, boolean fetchedByHand) {
        Set<String> concerned = new LinkedHashSet<>(clinicians);
        if (isRealProvider(requester) && !fetchedByHand) {
            concerned.add(requester.trim());
        }
        Map<String, String> recipients = new LinkedHashMap<>(recipientResolver.resolve(concerned));
        if (isRealProvider(requester) && fetchedByHand) {
            recipients.put(requester.trim(), ProviderLabRoutingDao.STATUS.N.name());
        }
        return recipients;
    }

    private ProviderRoutingOutcome routeToProviders(
            int labNumber,
            OlisNormalizedReport report,
            String explicitProviderNo,
            boolean fetchedByHand,
            String mrpProviderNo,
            List<Integer> priorLabNos,
            Date timestamp) {

        Set<String> concerned = namedProviders(report);

        // A stale search can deliver an earlier release for the first time. Only releases
        // preceding it can be reopened. Its recipients must also learn of any later releases.
        List<Integer> copies = new ArrayList<>(priorLabNos);
        copies.add(labNumber);
        List<Integer> releases = OlisNormalizedReport.orderedOlisVersions(copies, this::releaseTime);
        int arrived = releases.indexOf(labNumber);
        List<Integer> later = releases.subList(arrived + 1, releases.size());
        if (!later.isEmpty()) {
            // Follow the numeric lock order of duplicate delivery and acknowledgement.
            copies.stream().sorted().forEach(providerLabRoutingDao::lockRoutingReport);
        }

        // A final report can still withdraw or correct a single request. Notify the people
        // who saw the earlier version, including a copy received directly from the lab.
        boolean amendmentOrCancellation = report.reportStatus().isAmendmentOrCancellation()
                || report.hasOnlyCancelledResults()
                || report.testRequests().stream().anyMatch(request ->
                        ReportStatus.fromHl7Status(request.resultStatus()).isAmendmentOrCancellation());
        boolean reopened = false;
        Set<String> priorProviders = new LinkedHashSet<>();
        for (Integer priorLabNo : releases.subList(0, arrived)) {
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
        // versions gets the new version as unread ("N") so changes are never missed. The same goes for
        // further results of a request that OLIS sends in parts (status A).
        if (amendmentOrCancellation
                || report.testRequests().stream().anyMatch(request -> "A".equals(request.resultStatus()))) {
            concerned.addAll(priorProviders);
        }

        Map<String, String> recipients = recipients(concerned, explicitProviderNo, fetchedByHand);
        if (recipients.isEmpty() && isRealProvider(mrpProviderNo)) {
            recipients = recipientResolver.resolve(List.of(mrpProviderNo.trim()));
        }
        if (recipients.isEmpty()) {
            recipients = Map.of(ProviderLabRoutingDao.UNCLAIMED_PROVIDER, ProviderLabRoutingDao.STATUS.N.name());
        }

        recipients.forEach((providerNo, status) -> {
            // Keep the new report's ordinary status, even when its correction is already in the inbox.
            persistInboxEntry(labNumber, providerNo, status, timestamp);
            if (!later.isEmpty() && isRealProvider(providerNo)) {
                addToInbox(later, later.getFirst(), providerNo, status, timestamp);
            }
        });

        return new ProviderRoutingOutcome(List.copyOf(recipients.keySet()), reopened);
    }

    /**
     * Adds the clinicians whose provider record holds this licence number. Each college numbers its own members, and
     * OLIS never sends a billing number here. A practitioner without a stated type is a physician.
     */
    private void addMatchedProviders(Set<String> targetProviders, PractitionerInfo practitioner) {
        if (practitioner == null || practitioner.identifier().isEmpty()
                || !(practitioner.jurisdiction().isEmpty() || "ON".equals(practitioner.jurisdiction()))) {
            return;
        }
        Set<String> recordTypes = PROVIDER_LICENCE_TYPES.get(firstNonBlank(practitioner.identifierType(), "MDL"));
        if (recordTypes == null) {
            return;
        }
        for (String providerNo : labRoutingLookupDao.findProvidersByLicence(practitioner.identifier(), recordTypes)) {
            if (isRealProvider(providerNo)) {
                targetProviders.add(providerNo.trim());
            }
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
                return OBR_DATE_FORMAT.format(LocalDateTime.ofInstant(parsed.toInstant(), ZoneId.systemDefault()));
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
        return OBR_DATE_FORMAT.format(LocalDateTime.ofInstant(now, ZoneId.systemDefault()));
    }

    private static String resolveDiscipline(OlisNormalizedReport report, OlisHl7DisplayHandler handler) {
        if (report.discipline() != null && !report.discipline().isBlank()) {
            return report.discipline().trim();
        }
        // Not the page headings: those also name the organism of a sensitivity panel.
        Set<String> requestNames = new LinkedHashSet<>();
        for (TestRequestRecord req : handler.getNormalizedReport().testRequests()) {
            requestNames.add(firstNonBlank(req.requestName(), req.requestCode()));
        }
        StringJoiner joiner = new StringJoiner("/");
        for (String name : requestNames) {
            if (!name.isBlank()) {
                joiner.add(name.trim());
            }
        }
        String joined = joiner.toString();
        return joined.isEmpty() ? "OLIS" : joined;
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
