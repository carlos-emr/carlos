/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.lab.ca.all;

import com.google.common.collect.Lists;
import io.github.carlos_emr.carlos.util.NativeQueryValues;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Objects;
import java.util.Optional;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.function.IntPredicate;
import java.util.function.IntFunction;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.commn.dao.ConsultDocsDao;
import io.github.carlos_emr.carlos.commn.dao.ConsultResponseDocDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDocsDao;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao.VersionCandidate;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao.ChartVersion;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao;
import io.github.carlos_emr.carlos.commn.dao.LabRoutingLookupDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementMapDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.ConsultDocs;
import io.github.carlos_emr.carlos.commn.model.ConsultResponseDoc;
import io.github.carlos_emr.carlos.commn.model.EFormDocs;
import io.github.carlos_emr.carlos.commn.model.Hl7TextInfo;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessage;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.MeasurementMap;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.demographic.data.DemographicMergeResolver;
import io.github.carlos_emr.carlos.integration.olis.ingest.OlisOrderEvidence;
import io.github.carlos_emr.carlos.integration.olis.ingest.OlisPatientIdentity;
import io.github.carlos_emr.carlos.integration.olis.ingest.OlisPatientResolver;
import io.github.carlos_emr.carlos.integration.olis.ingest.OlisReportMeasurements;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.ExcellerisOntarioHandler;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.Factory;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.OlisHl7DisplayHandler;
import io.github.carlos_emr.carlos.lab.ca.all.util.LabVersionChain;
import io.github.carlos_emr.carlos.lab.ca.all.util.ReferenceRange;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.util.ConversionUtils;

public class Hl7textResultsData {

    private static Logger logger = MiscUtils.getLogger();
    private static ConsultDocsDao consultDocsDao = SpringUtils.getBean(ConsultDocsDao.class);
    private static ConsultResponseDocDao consultResponseDocDao = SpringUtils.getBean(ConsultResponseDocDao.class);
    private static Hl7TextInfoDao hl7TxtInfoDao = SpringUtils.getBean(Hl7TextInfoDao.class);
    private static PatientLabRoutingDao patientLabRoutingDao = SpringUtils.getBean(PatientLabRoutingDao.class);
    private static EFormDocsDao eformDocsDao = SpringUtils.getBean(EFormDocsDao.class);

    private Hl7textResultsData() {
        // no one should instantiate this
    }

    // The reads that decide what a report files look their DAO up here, when they run, and not in the
    // static fields above: the report's own row, the chain reader (getMatchingLabs and its CLS twin,
    // which the display code shares: same bean, same behaviour), the stored source of a CML version
    // and the measurement mapping. A static field is bound when this class loads, which in a test JVM
    // may be in another class's mocked or different Spring context, and a DAO of another context cannot
    // see the row the current transaction has just written (#6391: "Lab report is not stored" in an
    // unrelated test class). The display and list readers further down keep their static fields.
    private static Hl7TextInfoDao currentInfoDao() {
        return SpringUtils.getBean(Hl7TextInfoDao.class);
    }

    private static Hl7TextMessageDao currentMessageDao() {
        return SpringUtils.getBean(Hl7TextMessageDao.class);
    }

    private static MeasurementMapDao currentMeasurementMapDao() {
        return SpringUtils.getBean(MeasurementMapDao.class);
    }

    private static PatientLabRoutingDao currentPatientLabRoutingDao() {
        return SpringUtils.getBean(PatientLabRoutingDao.class);
    }

    /**
     * Parses a handler-formatted observation time, accepting a missing seconds, minutes or time
     * component so a result observed in the past is never re-dated to the moment it was filed
     * (issue #4619). Each layout must match the whole value and be a real calendar time, so a short
     * layout can never silently swallow the date prefix of a longer or malformed value.
     *
     * @param observationDate the handler's formatted timestamp, may be null
     * @return the parsed instant, or {@code null} when no supported layout matches
     */
    public static Date parseObservationDate(String observationDate) {
        return io.github.carlos_emr.carlos.lab.ca.all.util.ObservationTime.parse(observationDate);
    }

    /**
     * Files a report's results as the patient's measurements when the report is the current version
     * of its accession, and archives the measurements of every other version, so the chart holds
     * exactly one version's values.
     *
     * <p>Which version is current depends on what the source tells us (see
     * {@link #currentVersion(String[], boolean)}). A report that is not current is a late delivery of
     * history: nothing is archived and nothing is filed for it.</p>
     *
     * <p>The filing is {@link LabMeasurementFilingService}'s (#6391): one transaction, serialized per
     * lab chain by row locks, that archives every version's values (this report's own included) and
     * writes one complete set. Called inside a transaction, as every upload entry does, it files
     * after that transaction commits, in one of its own; a failure then is retried, logged and
     * audited, and does not undo the upload. Called with no transaction it files at once and
     * throws.</p>
     *
     * @param lab_no the report to file: at upload, the report just received
     * @param demographic_no the patient the report was matched to
     * @throws IllegalStateException if the report cannot be read or stored; with no transaction
     *                               around the call also if it is missing from its own chain.
     *                               Nothing has been archived when it is thrown
     */
    public static void populateMeasurementsTable(String lab_no, String demographic_no) {
        LabMeasurementFilingDto filing = readMeasurementFiling(lab_no.trim(), demographic_no);
        // Looked up here, in the method, never held in a static field: a static field would resolve at
        // class load, before the Spring context exists in tests and with more than one context.
        SpringUtils.getBean(LabMeasurementFilingService.class).fileAfterCommit(filing);
    }

    /** Builds filing data from the stored report, including when an upload is recovered after restart. */
    static LabMeasurementFilingDto readMeasurementFiling(String labNo, String demographicNo) {
        MessageHandler h = Factory.getHandler(labNo);
        if (h == null) {
            // Refuse before the previous version's measurements are archived: with nothing
            // readable to file in their place, the chart would be left with neither.
            throw new IllegalStateException("Lab report could not be read; its measurements were not filed");
        }
        // The report's own row names the accession and filler order number that lock its chain.
        Hl7TextInfo own = currentInfoDao().findLabId(Integer.parseInt(labNo));
        if (own == null) {
            throw new IllegalStateException("Lab report is not stored; its measurements were not filed");
        }
        if (h instanceof OlisHl7DisplayHandler olis) {
            Integer patient = patientNumber(demographicNo);
            return OlisReportMeasurements.filing(olis.getNormalizedReport(), olis, labNo, patient == null ? 0 : patient,
                    own.getAccessionNumber(), own.getFillerOrderNum(), new Date(), currentMeasurementMapDao(),
                    Hl7textResultsData::projectableValue);
        }
        // The service validates the chain, archives and files under its row locks after upload.
        // It rereads a Dynacare projection there because the chart ownership of a prior part can change.
        boolean gdml = h instanceof io.github.carlos_emr.carlos.lab.ca.all.parsers.GDMLHandler;
        return new LabMeasurementFilingDto(
                labNo,
                patientNumber(demographicNo),
                h instanceof io.github.carlos_emr.carlos.lab.ca.all.parsers.CMLHandler,
                "ExcellerisON".equals(h.getMsgType()),
                gdml,
                gdml && MessageHandler.hasCurrentAbnormalResult(h),
                own.getAccessionNumber(),
                own.getFillerOrderNum(),
                buildFiledMeasurements(h, labNo, demographicNo));
    }

    /** The matched patient's number, or {@code null} when the caller supplied none that can be compared. */
    private static Integer patientNumber(String demographicNo) {
        try {
            int number = Integer.parseInt(demographicNo == null ? "" : demographicNo.trim());
            return number > 0 ? number : null;
        } catch (NumberFormatException notANumber) {
            return null;
        }
    }

    /**
     * Files the current version of a report, whichever of its versions
     * the caller names. A patient match made after upload uses this: the version to file is decided
     * here, by the same rule as at upload, not by the caller's position in the display order.
     *
     * @param lab_no any version of the report
     * @param demographic_no the patient the report was matched to
     * @throws IllegalStateException if the report cannot be read; nothing has been archived
     */
    public static void populateCurrentVersionMeasurements(String lab_no, String demographic_no) {
        MessageHandler named = requireMeasurementHandler(lab_no);
        String[] matchingLabs = getMatchingLabs(lab_no).split(",");
        populateMeasurementsTable(named instanceof OlisHl7DisplayHandler ? currentOlisVersion(matchingLabs)
                : currentVersion(matchingLabs, named instanceof io.github.carlos_emr.carlos.lab.ca.all.parsers.CMLHandler,
                        usesFirstDelivery(named.getMsgType())),
                demographic_no);
    }

    /** Finds the measurement version of the chain already resolved and locked by patient matching. */
    public static String currentMeasurementVersion(String[] versions) {
        Hl7TextMessage first = versions.length > 1 ? currentMessageDao().find(Integer.parseInt(versions[0])) : null;
        if (first != null && OlisHl7DisplayHandler.MSG_TYPE.equals(first.getType())) return currentOlisVersion(versions);
        boolean revisionOrdered = first != null && "CML".equals(first.getType());
        return currentVersion(versions, revisionOrdered, first != null && usesFirstDelivery(first.getType()));
    }

    /** Returns only readable OLIS reports. A direct laboratory feed can reuse the accession. */
    private static OlisNormalizedReport olisReport(Hl7TextMessage message) {
        if (message == null || !OlisHl7DisplayHandler.MSG_TYPE.equals(message.getType())) return null;
        return Factory.getHandler(message) instanceof OlisHl7DisplayHandler olis ? olis.getNormalizedReport() : null;
    }

    /** Every chart of the patient. A copy that was filed before a merge has its readings in the old one. */
    static Set<Integer> chartsOfPatient(int chart) {
        return new DemographicMergeResolver(SpringUtils.getBean(DemographicMergedDao.class)).chartsOf(chart);
    }

    /**
     * The current copy of an OLIS report. OLIS states when it released each copy, and an older copy can
     * be stored after a newer one (from a search result that was left open), so the latest release is
     * current. When a copy states no readable release time, or is not from OLIS, the one received last is.
     */
    static String currentOlisVersion(String[] chain) {
        if (chain.length < 2) return currentVersion(chain, false);
        List<Integer> versions = Arrays.stream(chain).map(Hl7textResultsData::chainLabNumber).toList();
        return OlisNormalizedReport.orderedOlisVersions(versions, id -> {
            MessageHandler copy = Factory.getHandler(id.toString());
            return copy instanceof OlisHl7DisplayHandler ? parseObservationDate(copy.getMsgDate()) : null;
        }).getLast().toString();
    }

    private static boolean usesFirstDelivery(String feed) {
        return "ExcellerisON".equals(feed) || "GDML".equals(feed);
    }

    /**
     * Keep all deliveries in the audit trail. A re-enveloped or resent copy must never replace a
     * later correction: each distinct report (see {@link #storedReportIdentity}) counts from its
     * first delivery, and the newest such first delivery is current.
     */
    static String currentVersion(String[] chain, boolean revisionOrdered, boolean firstDelivery) {
        if (!firstDelivery || chain.length < 2) return currentVersion(chain, revisionOrdered);
        return Collections.max(firstReportDeliveries(chain).values()).toString();
    }

    private static java.util.Map<String, Integer> firstReportDeliveries(String[] chain) {
        var ids = Arrays.stream(chain).map(Hl7textResultsData::chainLabNumber).distinct().toList();
        var reports = currentMessageDao().findByIds(ids);
        if (reports.size() != ids.size()) throw new IllegalStateException("Missing report in version history");
        var firstDeliveries = new java.util.HashMap<String, Integer>();
        String feed = reports.getFirst().getType();
        if (!usesFirstDelivery(feed)) throw new IllegalStateException("Unexpected lab source in version history");
        for (var report : reports) {
            String body = report.getBase64EncodedeMessage();
            if (!feed.equals(report.getType()) || StringUtils.isBlank(body)) {
                throw new IllegalStateException("Inconsistent report in version history");
            }
            firstDeliveries.merge(storedReportIdentity(body), report.getId(), Math::min);
        }
        return firstDeliveries;
    }

    /**
     * What makes two Ontario or Dynacare deliveries the same report: the message with its transmission fields
     * cleared. A laboratory resends a report with a new message time (MSH-7) and control ID
     * (MSH-10); counted as a new version, that resend would become current and put the original
     * results back over a later correction. Every other byte, results and statuses included,
     * still distinguishes a version. Segment terminators are normalized for the same reason.
     *
     * @param base64Body the stored, Base64-encoded HL7 message
     * @return the comparison key; never the message itself in a log
     */
    static String storedReportIdentity(String base64Body) {
        byte[] decoded;
        try {
            decoded = java.util.Base64.getMimeDecoder().decode(base64Body);
        } catch (IllegalArgumentException malformed) {
            throw new IllegalStateException("Unreadable report in version history", malformed);
        }
        // ISO-8859-1 maps every byte to one character, so no content is lost or merged.
        return io.github.carlos_emr.carlos.lab.ca.all.util.Hl7Utils.reportContentIdentity(
                new String(decoded, java.nio.charset.StandardCharsets.ISO_8859_1));
    }

    private static Integer chainLabNumber(String version) {
        try {
            return Integer.valueOf(version.trim());
        } catch (NumberFormatException malformed) {
            throw new IllegalStateException("Malformed lab number in version history", malformed);
        }
    }

    private static MessageHandler requireMeasurementHandler(String labNo) {
        MessageHandler handler = Factory.getHandler(labNo);
        if (handler == null) {
            throw new IllegalStateException("Lab report could not be read; its measurements were not filed");
        }
        return handler;
    }

    /**
     * The version of a report whose results are the patient's measurements.
     *
     * <p>A CML chain is ordered by the lab's own revision evidence ({@code CmlVersionPolicy}), so
     * its last version is current even when an older version was delivered after it (#5820).</p>
     *
     * <p>No other source gives CARLOS revision evidence. Their chain is ordered for display by the
     * count of final results, the report date and the lab number, and that order must not decide
     * which version is current: a correction commonly reports fewer "final" results than the
     * report it corrects (a corrected result has status C, which most handlers do not count), so
     * it sorts before the original, and treating it as history left the uncorrected values on
     * flowsheets, graphs and decision support. For these sources the current version is the one
     * received last, which is the one with the highest lab number: lab numbers are assigned in the
     * order reports arrive, and the newest delivery for an accession is the lab's latest word on
     * it. This is the rule CARLOS applied to every source before the CML protection was added,
     * with one difference: every other version is superseded, so two versions' values never stay
     * on the chart together.</p>
     *
     * @param chain the report's versions as {@link #getMatchingLabs(String)} resolved them
     * @param revisionOrdered true when the chain's order is the source's revision order (CML)
     * @return the lab number of the current version
     */
    static String currentVersion(String[] chain, boolean revisionOrdered) {
        if (revisionOrdered) {
            return chain[chain.length - 1];
        }
        String newest = chain[0];
        for (String version : chain) {
            if (Integer.parseInt(version.trim()) > Integer.parseInt(newest.trim())) {
                newest = version;
            }
        }
        return newest;
    }

    /**
     * When a result was observed: its own time or, when it has none that can be read (Epsilon's
     * general results have no time at all), the date that the chart lists for the whole report.
     *
     * <p>Never the date the report was received: an old value filed as observed today would look like
     * the newest one on flowsheets and graphs and in decision support.</p>
     *
     * @return {@code null} when the report gives no date that can be read; the result is then not
     *         filed as a measurement and stays readable in the report itself
     */
    private static Date dateObserved(MessageHandler h, String observationDate, String lab_no, int i, int j) {
        // The local string loses the source offset during the autumn clock change.
        var instant = h.getObservationInstant(i, j);
        if (instant != null) {
            return Date.from(instant);
        }
        Date observed = parseObservationDate(observationDate);
        if (observed == null) {
            observed = parseObservationDate(h.getServiceDate());
        }
        if (observed == null) {
            logger.warn("No readable observation time or report date for lab " + LogSafe.sanitize(lab_no)
                    + ", OBX " + i + "-" + j + "; the result is not filed as a measurement");
        }
        return observed;
    }

    /**
     * Builds every viewable result of one report as a measurement to file, with its extension
     * values. Reads the report and the measurement map only; nothing is stored here.
     */
    static List<FiledMeasurementDto> buildFiledMeasurements(MessageHandler h, String lab_no, String demographic_no) {
        SimpleDateFormat simpleDateFormat = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
        Calendar calender = Calendar.getInstance();
        String day = Integer.toString(calender.get(Calendar.DAY_OF_MONTH));
        String month = Integer.toString(calender.get(Calendar.MONTH) + 1);
        String year = Integer.toString(calender.get(Calendar.YEAR));
        String hour = Integer.toString(calender.get(Calendar.HOUR_OF_DAY));
        String min = Integer.toString(calender.get(Calendar.MINUTE));
        String second = Integer.toString(calender.get(Calendar.SECOND));
        String dateEntered = year + "-" + month + "-" + day + " " + hour + ":" + min + ":" + second + ":";

        /*
         * find a regex filter in properties -or- set default to find everything
         * This OSCAR property determines what is allowed to be written to the measurements
         * table.  No more entire PDF documents written into measurements.
         */

        /*
         * Setting in OSCAR properties that toggles if a code
         * should be mapped to a measurement by Name AND identifier.
         * Excelleris uses only LOINC identifiers for the most part.
         */
        boolean isSearchName = Boolean.parseBoolean(CarlosProperties.getInstance().getProperty("MAP_BY_IDENTIFIER_AND_NAME", "false"));

        boolean ontario = "ExcellerisON".equals(h.getMsgType());
        List<FiledMeasurementDto> filed = new ArrayList<>();
        for (int i = 0; i < h.getOBRCount(); i++) {
            for (int j = 0; j < h.getOBXCount(i); j++) {
                if (!MessageHandler.isCurrentMeasurement(h, i, j)) continue;
                String result = h.getOBXResult(i, j);

                if (result == null) {
                    continue;
                }

                // only add if there is a result and it is supposed to be viewed
                String identifier = h.getOBXIdentifier(i, j);
                String name = h.getOBXName(i, j);
                // A test code without a name still says which test it is; a row that the parser hides is no result.
                boolean missingName = name != null && name.isEmpty() && (StringUtils.isBlank(identifier)
                        || MessageHandler.displayName(h, i, j, "").isEmpty());
                if (result.isEmpty() || "DNR".equals(result) || missingName
                        || "DNS".equals(h.getOBXResultStatus(i, j))) {
                    continue;
                }

                logger.debug("obx(" + j + ") should be added");
                String unit = h.getOBXUnits(i, j);
                String labname = h.getPatientLocation();
                String accession = h.getAccessionNum();
                String req_datetime = h.getRequestDate(i);
                String observationDate = MessageHandler.measurementTime(h, i, j);

                String olis_status = h.getOBXResultStatus(i, j);
                String sourceFlag = h.getOBXAbnormalFlag(i, j);
                String[] refRange = ReferenceRange.split(h.getOBXReferenceRange(i, j));
                String blocked = h.isTestResultBlocked(i, j) ? "BLOCKED" : null;
                String comments = "";
                for (int l = 0; l < h.getOBXCommentCount(i, j); l++) {
                    comments += comments.length() > 0 ? "\n" + h.getOBXComment(i, j, l) : h.getOBXComment(i, j, l);
                }

                String measType = "";
                String measInst = "";

                identifier = StringUtils.trimToEmpty(identifier);
                name = StringUtils.trimToEmpty(name);

                if (!identifier.isEmpty() && ontario) {
                    boolean shared = h instanceof ExcellerisOntarioHandler on
                            && on.permitsSharedLoinc(i, j);
                    List<Object[]> target = currentMeasurementMapDao().findOntarioFlowsheet(identifier, isSearchName ? name : null, shared);
                    if (!target.isEmpty()) {
                        measType = (String) target.getFirst()[0];
                        measInst = (String) target.getFirst()[1];
                    }
                } else if (!identifier.isEmpty()) {
                    List<Object[]> measurements = currentMeasurementMapDao().findMeasurements("FLOWSHEET", identifier, isSearchName ? name : "%");
                    for (Object[] row : measurements) {
                        measType = ((MeasurementMap) row[1]).getIdentCode();
                        measInst = ((MeasurementType) row[2]).getMeasuringInstruction();
                    }
                }

                String value = projectableValue(result, lab_no, i, j);
                Date observed = value == null ? null : dateObserved(h, observationDate, lab_no, i, j);
                if (observed != null) {
                    Measurement m = new Measurement();
                    m.setType(measType);
                    m.setDemographicId(Integer.parseInt(demographic_no));
                    m.setProviderNo("0");
                    m.setDataField(value);
                    m.setMeasuringInstruction(measInst);
                    try {
                        m.setCreateDate(simpleDateFormat.parse(dateEntered));
                    } catch (Exception e) {
                        m.setCreateDate(new Date());
                    }

                    m.setDateObserved(observed);

                    m.setAppointmentNo(0);

                    /*
                     * Remove HTML
                     */
                    m.setComments(measurementComment(comments));

                    // The extension values in the order they are written. "blocked" is in the same list
                    // as the rest, so one failure rolls back all of them (it used to be persisted alone).
                    java.util.Map<String, String> extensions = new java.util.LinkedHashMap<>();
                    extensions.put("lab_no", lab_no);
                    extensions.put("abnormal", MessageHandler.measurementFlag(h, i, j, sourceFlag));
                    if (StringUtils.isNotBlank(sourceFlag)) extensions.put("abnormal_source", sourceFlag);
                    extensions.put("identifier", identifier);
                    extensions.put("name", name);
                    extensions.put("labname", labname);
                    if (StringUtils.isNotBlank(accession)) extensions.put("accession", accession);
                    extensions.put("request_datetime", req_datetime);
                    extensions.put("datetime", observationDate);
                    if (olis_status != null && olis_status.length() > 0) {
                        extensions.put("olis_status", olis_status);
                    }
                    if (unit != null && unit.length() > 0) {
                        extensions.put("unit", unit);
                    }
                    if (refRange[0].length() > 0) {
                        extensions.put("range", refRange[0]);
                    } else {
                        if (refRange[1].length() > 0) {
                            extensions.put("minimum", refRange[1]);
                        }
                        if (refRange[2].length() > 0) {
                            extensions.put("maximum", refRange[2]);
                        }
                    }
                    if (blocked != null) {
                        extensions.put("blocked", blocked);
                    }
                    extensions.put("other_id", i + "-" + j);
                    filed.add(new FiledMeasurementDto(m, extensions));
                }
            }
        }
        return filed;
    }

    /**
     * Preserve line breaks in the joined comment so adjacent numbers cannot merge. The comment is
     * cut to the column width, which the packaged database would otherwise do silently and a
     * strict one would refuse. The full comment remains in the report.
     */
    private static String measurementComment(String joinedComments) {
        String comment = joinedComments.replaceAll("<br\\s?/?>", "\n");
        if (comment.codePointCount(0, comment.length()) <= Measurement.COMMENTS_MAX_LENGTH) {
            return comment;
        }

        int end = comment.offsetByCodePoints(0, Measurement.COMMENTS_MAX_LENGTH);
        String prefix = comment.substring(0, end);
        if (joinedComments.startsWith(prefix)) {
            return prefix; // No break marker changed the stored prefix.
        }

        // A preserved break can push the last digit of a value out of the column.
        // Replace the entire last token (or just the trailing space) with an ellipsis.
        return prefix.replaceFirst("(?:\\S+|\\s)\\z", "\u2026");
    }

    /**
     * The value a result is filed as: the text {@code HL7_LAB_MEASUREMENT_FILTER} matches, in the
     * lab's own case. {@code null} when the filter does not match the first line or the match is longer
     * than a measurement holds; the full result stays in the report.
     */
    static String projectableValue(String result, String lab, int obr, int obx) {
        return projectableValue(result, "lab " + LogSafe.sanitize(lab) + ", OBX " + obr + "-" + obx);
    }

    @edu.umd.cs.findbugs.annotations.SuppressFBWarnings(value = "IMPROPER_UNICODE",
            justification = "Locale.ROOT shadow matches the clinic's result filter; not an identity or authorization decision")
    // Locale.ROOT folding is only for the clinic's result filter, never identity or authorization.
    private static String projectableValue(String result, String context) {
        if (result == null || result.isEmpty() || "DNR".equals(result)) return null;
        // The next line of a result is a new word: "5.5" above "6.1" must not be filed as 5.56.1. Only a ruled
        // block stays in one piece, which is too long for a measurement.
        List<String> lines = Stream.of(StringUtils.trimToEmpty(result)
                        .replaceAll("(?<=[-=.]{2})<br\\s?/?>(?=[-=.]{2})", "").split("<br\\s?/?>"))
                .map(String::trim).filter(line -> !line.isEmpty()).toList();
        String trimmed = String.join(" ", lines);
        Locale locale = Locale.ROOT;
        String shadow = trimmed.toLowerCase(locale);
        Matcher match = Pattern.compile(CarlosProperties.getInstance()
                .getProperty("HL7_LAB_MEASUREMENT_FILTER", ".*")).matcher(shadow);
        if (!match.find()) return null;
        if (lines.size() > 1 && match.end() - match.start() < shadow.length()) {
            // The value stands on the first line. What the filter finds in a remark below it, such as
            // "recollected 2026-03-11", is no value; only a filter that takes the whole result files every line.
            trimmed = lines.getFirst();
            shadow = trimmed.toLowerCase(locale);
            if (!match.reset(shadow).find()) return null;
        }
        int start = originalBoundary(trimmed, shadow, match.start(), locale);
        int end = originalBoundary(trimmed, shadow, match.end(), locale);
        if (start < 0 || end < 0) {
            if (context != null) logger.warn("Result filter split a Unicode case mapping; not filed as a measurement ({})", context);
            return null;
        }
        String value = trimmed.substring(start, end);
        int characters = value.codePointCount(0, value.length());
        if (characters > Measurement.DATA_FIELD_MAX_LENGTH) {
            if (context != null) logger.warn("A result of {} characters matched HL7_LAB_MEASUREMENT_FILTER but is longer than a measurement holds; original remains in the source report ({})", characters, context);
            return null;
        }
        return value;
    }

    /** Map a lowercase-shadow boundary without cutting a source character in half. */
    @edu.umd.cs.findbugs.annotations.SuppressFBWarnings(value = "IMPROPER_UNICODE",
            justification = "Maps the Locale.ROOT filter shadow back onto original result text; not an identity or authorization decision")
    // This fold maps the Locale.ROOT filter shadow to original text, never identity or authorization.
    private static int originalBoundary(String source, String shadow, int boundary, Locale locale) {
        if (boundary == 0) return 0;
        if (boundary == shadow.length()) return source.length();
        if (source.length() == shadow.length()) return boundary;
        int original = 0, folded = 0;
        while (original < source.length()) {
            int next = original + Character.charCount(source.codePointAt(original));
            folded += source.substring(original, next).toLowerCase(locale).length();
            if (folded == boundary) return next;
            if (folded > boundary) return -1;
            original = next;
        }
        return -1;
    }

    public static String getMatchingLabs_CLS(String lab_no) {
        return getMatchingLabs_CLS(lab_no, ignored -> true, (candidate, selected) -> true);
    }

    private static String getMatchingLabs_CLS(String lab_no, IntPredicate includeReport,
                                              BiPredicate<Hl7TextInfo, Hl7TextInfo> sourceMatches) {
        Hl7TextInfo self = null;
        List<Integer> idList = new ArrayList<>();
        var rows = currentInfoDao().findByLabIdViaMagic(ConversionUtils.fromIntString(lab_no));
        var matches = sourceMatches.and((candidate, selected) -> includeReport.test(candidate.getLabNumber()));
        var accessionMatches = matches.and(patientFilter(rows));

        for (Object[] o : rows) {
            Hl7TextInfo a = (Hl7TextInfo) o[0];
            int labNo = a.getLabNumber();
            if (lab_no.equals(String.valueOf(labNo))) {
                self = a;
            }
            if (accessionMatches.test(a, (Hl7TextInfo) o[1])) idList.add(labNo);
        }

        // Glucose tolerance reports can share a filler order number across different accessions.
        if (idList.size() == 1 && self != null && StringUtils.isNotBlank(self.getFillerOrderNum())) {
            var siblings = currentInfoDao().findByFillerOrderNumber(self.getFillerOrderNum());
            var selected = self;
            var fillerMatches = matches.and(patientFilter(siblings.stream()
                    .map(info -> new Object[]{info, selected}).toList()));
            for (Hl7TextInfo info : siblings) {
                // Copies from another feed have their own corrections, even with the same filler number.
                if (!fillerMatches.test(info, self)) continue;
                if (info.getLabNumber() != self.getLabNumber()) {
                    Hl7TextMessage message = currentMessageDao().find(info.getLabNumber());
                    if (message != null && !"CLS".equals(message.getType())) continue;
                }
                idList.add(info.getLabNumber());
            }
        }

        int selectedLab = Integer.parseInt(lab_no);
        if (idList.isEmpty() && includeReport.test(selectedLab)) {
            idList.add(selectedLab);
        }

        Collections.sort(idList);

        StringBuilder sb = new StringBuilder();
        for (Integer id : idList) {
            if (sb.length() > 0) {
                sb.append(",");
            }
            sb.append(String.valueOf(id));
        }

        return sb.toString();
    }

    /** Missing CML source evidence prevents chain-dependent writes, but not viewing the selected report. */
    public static final class IncompleteCmlVersionChainException extends IllegalStateException {
        private static final long serialVersionUID = 1L;

        private IncompleteCmlVersionChainException(String message) {
            super(message);
        }
    }

    /** A display fallback never certifies the complete chain for a mutation. */
    public record DisplayLabVersions(String labIds, boolean reliable) { }

    /**
     * Retains the selected report when a related CML source is unavailable.
     * Callers must explain the incomplete history and disable mutation controls.
     * Database failures and invalid source identifiers still propagate.
     */
    public static DisplayLabVersions getMatchingLabsForDisplay(String labNo) {
        try {
            // Opening a report needs its message. Reuse it for CML and OLIS history parsing.
            Hl7TextMessage message = currentMessageDao().find(Integer.parseInt(labNo));
            // A null preloaded type requests another lookup. A missing type uses ordinary matching.
            String type = message == null ? "" : Objects.toString(message.getType(), "");
            String versions = getMatchingLabs(labNo, ignored -> true, (candidate, selected) -> true,
                    OlisPatientScope.ROUTING, type, message);
            return new DisplayLabVersions(versions, true);
        } catch (IncompleteCmlVersionChainException incomplete) {
            logger.warn("CML version chain is incomplete; only the selected report may be displayed read-only");
            return new DisplayLabVersions(labNo, false);
        }
    }

    public static String getMatchingLabs(String lab_no) {
        return getMatchingLabsForListing(lab_no, null);
    }

    /** Applies all display matching rules using the stored type read for this list, if available. */
    private static String getMatchingLabsForListing(String labNo, String storedType) {
        return getMatchingLabs(labNo, ignored -> true, (candidate, selected) -> true,
                OlisPatientScope.ROUTING, storedType, null);
    }

    // A type is a single short value per ID. An accession lookup can fan out to many siblings.
    private static final int TYPE_BATCH_SIZE = 2_000;
    private static final int LISTING_BATCH_SIZE = 500;

    // These feeds have additional matching rules in getMatchingLabs, beyond accession and date.
    private static final Set<String> SPECIAL_VERSION_SOURCES =
            Set.of("CML", "CLS", "GDML", "ExcellerisON", OlisHl7DisplayHandler.MSG_TYPE);

    /** Keep the accession rows shared, including across listing batches. */
    public record OrdinaryHistory(VersionCandidate selected, List<VersionCandidate> candidates,
                                  Map<Integer, Set<Integer>> routes) {
        private static final OrdinaryHistory SINGLE = new OrdinaryHistory(null, List.of(), Map.of());

        @Override
        public String toString() {
            return "OrdinaryHistory[selected=" + selected + ", candidates=" + candidates.size() + "]";
        }

        List<Integer> ids(int id) {
            if (selected == null) return List.of(id);
            var window = candidates.stream()
                    .filter(row -> LabVersionChain.withinVersionWindow(row.obrDate(), selected.obrDate())).toList();
            var matches = patientFilter(selected, window, routes);
            List<Integer> ids = window.stream().filter(row -> matches.test(row.labNumber()))
                    .map(VersionCandidate::labNumber).toList();
            return ids.isEmpty() ? List.of(id) : ids;
        }
    }

    /** Only shared accessions need a routing read. Include off-page siblings in the same batch. */
    private static Map<Integer, Set<Integer>> versionRoutes(Set<Integer> ids) {
        return ids.size() < 2 ? Map.of()
                : currentPatientLabRoutingDao().findDemographicNosByLabTypeAndLabNos(PatientLabRoutingDao.HL7, ids);
    }

    private static VersionCandidate versionRow(Hl7TextInfo info) {
        return new VersionCandidate(info.getLabNumber(), info.getObrDate(), null,
                info.getHealthNumber(), info.getSendingFacility());
    }

    private static BiPredicate<Hl7TextInfo, Hl7TextInfo> patientFilter(List<Object[]> rows) {
        var ids = rows.stream().flatMap(row -> Stream.of((Hl7TextInfo) row[0], (Hl7TextInfo) row[1]))
                .map(Hl7TextInfo::getLabNumber).collect(Collectors.toSet());
        var routes = versionRoutes(ids);
        var filters = new HashMap<Hl7TextInfo, IntPredicate>();
        return (candidate, selected) -> filters.computeIfAbsent(selected, source -> patientFilter(versionRow(source),
                rows.stream().filter(row -> source.equals(row[1])).map(row -> versionRow((Hl7TextInfo) row[0])).toList(),
                routes)).test(candidate.getLabNumber());
    }

    /** A common chart or a common HIN is required. Neither can override a conflict in the other.
     * An unmatched correction must not bridge two different charts with the same HIN. */
    private static IntPredicate patientFilter(VersionCandidate selected, List<VersionCandidate> candidates,
                                              Map<Integer, Set<Integer>> routes) {
        int id = selected.labNumber();
        int chart = chartFor(id, routes);
        String hin = normalizedHin(selected);
        Set<Integer> matches = new java.util.HashSet<>();
        int matchedChart = chart;
        String matchedHin = hin;
        for (var row : candidates) {
            if (row.labNumber() == id || !Objects.equals(row.sendingFacility(), selected.sendingFacility())) continue;
            int other = chartFor(row.labNumber(), routes);
            if (chart < 0 || other < 0 || (chart > 0 && other > 0 && chart != other)) continue;
            String otherHin = normalizedHin(row);
            if (!hin.isEmpty() && !otherHin.isEmpty()) {
                if (!hin.equals(otherHin)) continue;
            } else if (chart == 0 || other == 0) {
                continue;
            }
            if (other > 0) {
                if (matchedChart > 0 && matchedChart != other) return number -> number == id;
                matchedChart = other;
            }
            if (!otherHin.isEmpty()) {
                if (!matchedHin.isEmpty() && !matchedHin.equals(otherHin)) return number -> number == id;
                matchedHin = otherHin;
            }
            matches.add(row.labNumber());
        }
        return number -> number == id || matches.contains(number);
    }

    private static String normalizedHin(VersionCandidate row) {
        return LabRoutingLookupDao.hl7HealthNumber(StringUtils.trimToEmpty(row.healthNumber()));
    }

    private static int chartFor(int id, Map<Integer, Set<Integer>> routes) {
        Set<Integer> owners = routes.get(id);
        if (owners == null || owners.isEmpty()) return PatientLabRoutingDao.UNMATCHED;
        if (owners.size() != 1) return -1;
        return Objects.requireNonNullElse(owners.iterator().next(), -1);
    }

    /** Page-local version histories and the stored types needed by the source-specific readers. */
    public record ListingVersions(Map<Integer, OrdinaryHistory> ordinary, Map<Integer, String> specializedTypes,
                                  Map<Integer, String> inboxHistories) {
        public ListingVersions(Map<Integer, OrdinaryHistory> ordinary, Map<Integer, String> specializedTypes) {
            this(ordinary, specializedTypes, Map.of());
        }

        public static final ListingVersions EMPTY = new ListingVersions(Map.of(), Map.of());

        /** Return null when the source needs its own resolver. */
        public List<Integer> ordinaryIds(int id) {
            OrdinaryHistory history = ordinary.get(id);
            return history == null ? null : history.ids(id);
        }

        /** Resolve a visible chart report with the same chain and fallback as getMatchingLabs. */
        public String history(String labNo) {
            int id = Integer.parseInt(labNo);
            List<Integer> chain = ordinaryIds(id);
            if (chain != null) {
                return chain.stream().map(String::valueOf).collect(Collectors.joining(","));
            }
            String specialized = specializedHistory(id);
            return specialized == null ? getMatchingLabs(labNo) : specialized;
        }

        /**
         * A chart only needs chains restricted to visible reports. The inbox and filing
         * paths need complete histories, so they must never use this shortcut.
         * For more than 30,000 IDs or a failed chart lookup, use the ordinary listing
         * histories and the original individual readers for specialized reports.
         *
         * @param visible {@code Set<Integer>} of visible HL7 IDs used to preload this listing
         * @return {@code Function<String, String>} from a segment ID to comma-separated
         *         version IDs in display order. Batched routed feeds include visible IDs only.
         * @since 2026-12-29
         */
        public Function<String, String> forChart(Set<Integer> visible) {
            if (visible.size() < 2) return this::history;
            // Keep the whole window together. Beyond the bind limit use the original readers.
            if (ordinary.size() == visible.size() || visible.size() > 30_000) return this::history;
            try {
                return chartHistories(currentInfoDao().findChartVersions(visible));
            } catch (RuntimeException unavailable) {
                logger.warn("Unable to batch chart histories, using individual readers: {}", LogSafe.exceptionTrace(unavailable));
                return this::history;
            }
        }

        private Function<String, String> chartHistories(List<ChartVersion> rows) {
            Map<Integer, ChartVersion> selected = new HashMap<>();
            var groups = rows.stream().collect(Collectors.groupingBy(ChartVersion::feedGroup));
            Set<Integer> ambiguous = new java.util.HashSet<>();
            Set<Long> routed = new java.util.HashSet<>();
            for (ChartVersion row : rows) {
                int id = row.info().getLabNumber();
                if (selected.put(id, row) != null) ambiguous.add(id);
                if (groups.get(row.feedGroup()).size() > 1 && isRoutedFeed(specializedTypes.get(id))) {
                    routed.add(row.feedGroup());
                }
            }
            // Include spelling variants that compared equal in SQL, even if the other row
            // would itself use the legacy resolver. Never infer ownership from the URL.
            var ids = rows.stream().filter(row -> routed.contains(row.feedGroup()))
                    .map(row -> row.info().getLabNumber()).collect(Collectors.toSet());
            Map<Integer, Set<Integer>> owners = ids.isEmpty() ? Map.of()
                    : currentPatientLabRoutingDao().findDemographicNosByLabTypeAndLabNos(PatientLabRoutingDao.HL7, ids);
            return labNo -> {
                int id = Integer.parseInt(labNo);
                ChartVersion row = selected.get(id);
                if (row == null || ambiguous.contains(id) || ordinary.containsKey(id)) return history(labNo);
                // Even a source with special ordering cannot replace the only visible copy.
                if (row.accessionCount() == 1 && row.fillerCount() == 1) return labNo;
                String type = specializedTypes.get(id);
                if (!isRoutedFeed(type)) return history(labNo);
                Hl7TextInfo source = row.info();
                boolean gdml = "GDML".equals(type);
                if (gdml && solePatient(owners.get(id)).isEmpty()) return labNo;
                String chain = groups.get(row.feedGroup()).stream().map(ChartVersion::info)
                        .filter(candidate -> matchesRoutedFeed(candidate, source, gdml,
                                number -> solePatient(owners.get(number))))
                        .filter(candidate -> LabVersionChain.withinVersionWindow(candidate.getObrDate(), source.getObrDate()))
                        .map(candidate -> Integer.toString(candidate.getLabNumber())).collect(Collectors.joining(","));
                // An unusable OBR date excludes even the selected report from its own window.
                return chain.isEmpty() ? labNo : chain;
            };
        }

        private static boolean isRoutedFeed(String type) {
            return "GDML".equals(type) || "ExcellerisON".equals(type);
        }

        private static Optional<Integer> solePatient(Set<Integer> patients) {
            if (patients == null || patients.size() != 1) return Optional.empty();
            return Optional.ofNullable(patients.iterator().next()).filter(id -> id > 0);
        }

        /** Return a completed inbox chain or resolve the source inside the caller's per-report error handling. */
        public String specializedHistory(int id) {
            String history = inboxHistories.get(id);
            if (history != null) return history;
            String type = specializedTypes.get(id);
            if (type == null) return null;
            return getMatchingLabsForListing(Integer.toString(id), type);
        }
    }

    /**
     * Resolves ordinary HL7 histories for the chart and inbox display lists. The join
     * applies the same source restrictions as a single lookup. Check dates against each
     * selected report separately, since labs can reuse an accession.
     *
     * @param labNos distinct reports on this page needing a history
     * @return ordered version ids for ordinary reports and the types of specialized reports.
     *         Missing or blank types require the single-report resolver.
     */
    public static ListingVersions preloadListingVersions(Set<Integer> labNos) {
        return preloadListingVersions(labNos, false);
    }

    /** Inbox histories include off-page reports, even for a single visible row.
     * The chart has its own visible-only batch resolver. */
    public static ListingVersions preloadInboxVersions(Set<Integer> labNos) {
        return preloadListingVersions(labNos, true);
    }

    private static ListingVersions preloadListingVersions(Set<Integer> labNos, boolean inbox) {
        if (labNos.isEmpty() || (!inbox && labNos.size() == 1)) return ListingVersions.EMPTY;
        try {
            return loadListingVersions(labNos, inbox);
        } catch (RuntimeException failure) {
            logger.warn("Unable to preload HL7 histories, retrying per report: {}", LogSafe.exceptionTrace(failure));
            return ListingVersions.EMPTY;
        }
    }

    private static ListingVersions loadListingVersions(Set<Integer> labNos, boolean inbox) {
        Set<Integer> ordinary = new java.util.LinkedHashSet<>();
        Map<Integer, String> specializedTypes = new HashMap<>();
        for (var batch : Lists.partition(List.copyOf(labNos), TYPE_BATCH_SIZE)) {
            var types = currentMessageDao().findTypesByIds(Set.copyOf(batch));
            for (Integer id : batch) {
                String type = types.get(id);
                if (StringUtils.isBlank(type)) continue;
                // MariaDB compares these source names without regard to case or trailing
                // spaces. Route spelling variants through the same single-report resolver
                // as the canonical names, retaining the raw type for its exact Java checks.
                if (SPECIAL_VERSION_SOURCES.stream().anyMatch(type.strip()::equalsIgnoreCase)) {
                    specializedTypes.put(id, type);
                } else {
                    ordinary.add(id);
                }
            }
        }
        Map<Integer, OrdinaryHistory> histories = loadOrdinaryHistories(ordinary);
        if (!inbox) return new ListingVersions(histories, specializedTypes);
        if (labNos.size() > 1) settleLoneReports(specializedTypes, histories);
        return new ListingVersions(histories, specializedTypes, loadRoutedInboxHistories(specializedTypes));
    }

    private record InboxCandidate(int labNo, FeedMatch match) { }

    /**
     * Keep the full ordered join for each selected report, including off-page siblings and
     * repeated rows. Retain only IDs and matching decisions while collecting routing keys.
     * Only the completed histories leave this method, never the patient assignments.
     */
    private static Map<Integer, String> loadRoutedInboxHistories(Map<Integer, String> types) {
        Map<Integer, List<InboxCandidate>> histories = new HashMap<>();
        Set<Integer> routed = new java.util.HashSet<>();
        types.forEach((id, type) -> {
            if (!ListingVersions.isRoutedFeed(type)) return;
            List<InboxCandidate> chain = new ArrayList<>();
            for (Object[] row : currentInfoDao().findByLabIdViaMagic(id)) {
                var candidate = (Hl7TextInfo) row[0];
                var selected = (Hl7TextInfo) row[1];
                if (!LabVersionChain.withinVersionWindow(candidate.getObrDate(), selected.getObrDate())) continue;
                FeedMatch match = classifyFeed(candidate, selected, "GDML".equals(type));
                if (match == FeedMatch.REJECT) continue;
                if (match == FeedMatch.CHECK_ROUTING) {
                    routed.add(id);
                    routed.add(candidate.getLabNumber());
                }
                chain.add(new InboxCandidate(candidate.getLabNumber(), match));
            }
            histories.put(id, chain);
        });

        Map<Integer, Set<Integer>> owners = routed.isEmpty() ? Map.of()
                : currentPatientLabRoutingDao().findDemographicNosByLabTypeAndLabNos(PatientLabRoutingDao.HL7, routed);
        IntFunction<Optional<Integer>> patientFor = number -> ListingVersions.solePatient(owners.get(number));
        Map<Integer, String> resolved = new HashMap<>();
        histories.forEach((id, chain) -> {
            String matches = chain.stream()
                    .filter(row -> row.match().accepts(id, row.labNo(), patientFor))
                    .map(row -> Integer.toString(row.labNo())).collect(Collectors.joining(","));
            resolved.put(id, matches.isEmpty() ? id.toString() : matches);
        });
        return resolved;
    }

    // The source-specific rules only choose between reports sharing an accession. A report that shares
    // its accession with no other stored row is its own history whatever they say.
    private static void settleLoneReports(Map<Integer, String> specializedTypes, Map<Integer, OrdinaryHistory> histories) {
        List<Integer> candidates = specializedTypes.entrySet().stream()
                .filter(entry -> ListingVersions.isRoutedFeed(entry.getValue()))
                .map(Map.Entry::getKey).toList();
        for (var batch : Lists.partition(candidates, LISTING_BATCH_SIZE)) {
            Set<Integer> related = Set.copyOf(currentInfoDao().findLabIdsWithRelatedRows(batch));
            for (Integer id : batch) {
                if (!related.contains(id)) {
                    specializedTypes.remove(id);
                    histories.put(id, OrdinaryHistory.SINGLE);
                }
            }
        }
    }

    private static Map<Integer, OrdinaryHistory> loadOrdinaryHistories(Set<Integer> ordinary) {
        Map<Integer, OrdinaryHistory> versions = new HashMap<>();
        Set<Integer> multiple = new java.util.HashSet<>();
        for (var batch : Lists.partition(List.copyOf(ordinary), LISTING_BATCH_SIZE)) {
            // An earlier accession query may already have returned this entire batch as siblings.
            // Only those siblings need a separate check for another, as yet unseen accession.
            var reused = batch.stream().filter(versions::containsKey).toList();
            var pending = new java.util.HashSet<>(batch);
            if (!reused.isEmpty()) {
                multiple.addAll(currentInfoDao().findLabIdsWithMultipleVersionRows(reused));
                pending.removeAll(reused);
            }
            if (pending.isEmpty()) continue;
            var candidates = currentInfoDao().findVersionCandidatesByLabIds(pending);
            var byAccession = candidates.stream().collect(Collectors.groupingBy(VersionCandidate::accessionGroup));
            var routes = versionRoutes(byAccession.values().stream().filter(group -> group.size() > 1)
                    .flatMap(List::stream).map(VersionCandidate::labNumber).collect(Collectors.toSet()));
            for (VersionCandidate row : candidates) {
                if (ordinary.contains(row.labNumber())) {
                    OrdinaryHistory history = new OrdinaryHistory(row, byAccession.get(row.accessionGroup()), routes);
                    if (versions.putIfAbsent(row.labNumber(), history) != null) multiple.add(row.labNumber());
                }
            }
        }
        for (Integer id : ordinary) versions.putIfAbsent(id, OrdinaryHistory.SINGLE);
        // Multiple rows can mean different dates or accessions. Keep the original join for them.
        multiple.forEach(versions::remove);
        return versions;
    }

    private enum OlisPatientScope { ROUTING, PATIENT_MATCH, FILING }

    /** Resolve the patient before counting assigning labs. Filing already checked its eligible
     * reports under lock, including a legacy unlink that left readings on this chart. */
    private static void retainOlisPatient(int selected, java.util.Map<Integer, OlisNormalizedReport> reports,
                                          Set<Integer> confirmed, Set<Integer> issuerOnly) {
        if (reports.size() < 2) return;
        var routes = SpringUtils.getBean(PatientLabRoutingDao.class).findRoutesByLabNos(reports.keySet());
        var patients = new HashMap<Integer, Integer>();
        for (PatientLabRouting route : routes) {
            if (PatientLabRoutingDao.HL7.equals(route.getLabType())) {
                // Distinguish an unmatched report (0) from conflicting chart assignments (-1).
                patients.merge(route.getLabNo(), Objects.requireNonNullElse(route.getDemographicNo(), -1),
                        (first, next) -> first.equals(next) ? first : -1);
            }
        }
        int patient = patients.getOrDefault(selected, PatientLabRoutingDao.UNMATCHED);
        Set<Integer> charts = patient > 0 ? chartsOfPatient(patient) : Set.of();
        var source = reports.get(selected);
        var cards = new OlisOrderEvidence.CardHistory(chart -> OlisPatientResolver.conflictsWithCardHistory(
                chart, SpringUtils.getBean(DemographicDao.class),
                new DemographicMergeResolver(SpringUtils.getBean(DemographicMergedDao.class))));
        reports.entrySet().removeIf(entry -> {
            if (entry.getKey() == selected) return false;
            int other = patients.getOrDefault(entry.getKey(), PatientLabRoutingDao.UNMATCHED);
            if (patient < 0 || other < 0 || source == null) return true;
            var candidate = entry.getValue().patient();
            boolean samePatient = confirmed.contains(entry.getKey()) || (patient > 0 && other > 0
                    ? charts.contains(other) : OlisPatientIdentity.sameReportedPatient(source.patient(), candidate));
            if (samePatient) {
                if (cards.conflicts(patient, source.patient(), other, candidate)) issuerOnly.add(entry.getKey());
                return false;
            }
            if (!OlisPatientIdentity.suppliesCardIssuer(source.patient(), candidate)) return true;
            issuerOnly.add(entry.getKey());
            return false;
        });
    }

    /**
     * Resolve the review history independently of display order. A generic correction replaces
     * a final observation with a corrected one, so its count of final observations may go down.
     * Like measurement filing, use the delivery order unless the source supplies revision evidence.
     * The caller must still check the chart assignments under the routing locks before filing.
     *
     * @param labNo the report that was opened
     * @return a chain up to the reviewed report, or the CML or OLIS history in revision order.
     *         The caller takes only the versions preceding the reviewed one.
     */
    public static String getMatchingLabsForReview(String labNo) {
        int reviewed = Integer.parseInt(labNo);
        var messages = currentMessageDao();
        var selected = messages.find(reviewed);
        if (selected == null || StringUtils.isBlank(selected.getType())) return labNo;
        boolean cml = "CML".equals(selected.getType());
        boolean olis = OlisHl7DisplayHandler.MSG_TYPE.equals(selected.getType());
        String chain = getMatchingLabs(labNo, ignored -> true, (candidate, source) -> {
            int id = candidate.getLabNumber();
            if (id == reviewed) return true;
            if (!Objects.equals(candidate.getSendingFacility(), source.getSendingFacility())) return false;
            String health = LabRoutingLookupDao.hl7HealthNumber(source.getHealthNumber());
            String other = LabRoutingLookupDao.hl7HealthNumber(candidate.getHealthNumber());
            if (StringUtils.isNotBlank(health) && StringUtils.isNotBlank(other) && !health.equals(other)) return false;
            // A later delivery can be an earlier release or identify a second issuing lab.
            // Resolve the complete history first. LabVersionChain.olderThan stops at the reviewed copy.
            if (cml || olis) return true;
            if (id > reviewed) return false;
            var message = messages.find(id);
            return message != null && selected.getType().equals(message.getType());
        }, OlisPatientScope.ROUTING, selected.getType(), selected);
        if (cml || olis || !chain.contains(",")) return chain;
        String[] deliveries = Arrays.stream(chain.split(",")).map(Integer::valueOf).distinct().sorted()
                .map(String::valueOf).toArray(String[]::new);
        // A retransmitted original may be the last delivery but still older than a correction.
        // Reviewing it must not file that correction, even on feeds that resend whole panels.
        if (usesFirstDelivery(selected.getType())) {
            var first = firstReportDeliveries(deliveries);
            String reviewedReport = storedReportIdentity(selected.getBase64EncodedeMessage());
            return Collections.max(first.values()).equals(first.get(reviewedReport)) ? String.join(",", deliveries) : labNo;
        }
        return labNo.equals(currentMeasurementVersion(deliveries)) ? String.join(",", deliveries) : labNo;
    }

    /**
     * Narrow the proposed filing set after taking all report locks. A reused accession or a
     * changed patient match cannot confirm a review of a report in another chart. For two
     * unmatched reports require the same nonblank source health number.
     *
     * @param reviewed the selected lab number, always retained
     * @param versions proposed report ids, in lock order, narrowed in place
     * @param routes current chart assignment reader
     * @return all positive patient IDs on the locked reviewed report. Every other retained
     *         report has the same single assignment or belongs to the same unmatched chain.
     */
    public static List<Integer> retainReviewedPatient(int reviewed, java.util.SortedSet<Integer> versions,
                                                      PatientLabRoutingDao routes) {
        var assignments = new java.util.HashMap<Integer, List<Integer>>();
        for (int version : versions) {
            var assigned = routes.findByLabNoAndLabTypeForUpdate(version, PatientLabRoutingDao.HL7)
                    .stream().map(PatientLabRouting::getDemographicNo).distinct().toList();
            assignments.put(version, assigned.isEmpty() ? List.of(PatientLabRoutingDao.UNMATCHED) : assigned);
        }
        List<Integer> reviewedPatients = assignments.get(reviewed);
        Integer patient = reviewedPatients.size() == 1 ? reviewedPatients.getFirst() : null;
        versions.removeIf(id -> id != reviewed && (patient == null || patient < 0
                || !reviewedPatients.equals(assignments.get(id))));
        if (versions.size() > 1 && PatientLabRoutingDao.UNMATCHED.equals(patient)) {
            String health = reviewHealthNumber(reviewed);
            versions.removeIf(id -> id != reviewed && (StringUtils.isBlank(health) || !health.equals(reviewHealthNumber(id))));
        }
        return reviewedPatients.stream().filter(id -> id != null && id > 0).toList();
    }

    private static String reviewHealthNumber(int labNo) {
        var info = currentInfoDao().findLabId(labNo);
        return info == null ? null : LabRoutingLookupDao.hl7HealthNumber(info.getHealthNumber());
    }

    /** A manual patient match may move sibling reports only when their source identifies the same patient. */
    public static String getMatchingLabsForPatientMatch(String labNo) {
        return getMatchingLabs(labNo, ignored -> true, (candidate, selected) -> {
            if (candidate.getLabNumber() == selected.getLabNumber()) return true;
            String selectedHin = LabRoutingLookupDao.hl7HealthNumber(selected.getHealthNumber());
            return StringUtils.isNotBlank(selectedHin)
                    && selectedHin.equals(LabRoutingLookupDao.hl7HealthNumber(candidate.getHealthNumber()));
        }, OlisPatientScope.PATIENT_MATCH);
    }

    /** The HL7 index treats the last two characters of a 12-digit number as a version code.
     * OLIS already separates version codes, so require the whole number before moving another report. */
    private static boolean sameOlisPatientForMatch(OlisNormalizedReport selected, OlisNormalizedReport candidate) {
        String hin = OlisPatientIdentity.healthNumber(selected.patient().hin());
        return !hin.isBlank() && !"UNKNOWN".equals(hin)
                && hin.equals(OlisPatientIdentity.healthNumber(candidate.patient().hin()))
                && OlisPatientIdentity.sameReportedPatient(selected.patient(), candidate.patient());
    }

    static String getMatchingLabs(String lab_no, IntPredicate includeReport) {
        return getMatchingLabs(lab_no, includeReport, (candidate, selected) -> true, OlisPatientScope.FILING);
    }

    private enum FeedMatch {
        ACCEPT, REJECT, CHECK_ROUTING;

        boolean accepts(int selected, int candidate, IntFunction<Optional<Integer>> patientFor) {
            if (this != CHECK_ROUTING) return this == ACCEPT;
            var patient = patientFor.apply(selected);
            return patient.isPresent() && patient.equals(patientFor.apply(candidate));
        }
    }

    private static boolean matchesRoutedFeed(Hl7TextInfo candidate, Hl7TextInfo selected, boolean gdml,
                                              IntFunction<Optional<Integer>> patientFor) {
        return classifyFeed(candidate, selected, gdml)
                .accepts(selected.getLabNumber(), candidate.getLabNumber(), patientFor);
    }

    private static FeedMatch classifyFeed(Hl7TextInfo candidate, Hl7TextInfo selected, boolean gdml) {
        if (candidate.getLabNumber() == selected.getLabNumber()) return FeedMatch.ACCEPT;
        if (!Objects.equals(selected.getSendingFacility(), candidate.getSendingFacility())) return FeedMatch.REJECT;
        if (gdml && !Objects.equals(selected.getAccessionNumber(), candidate.getAccessionNumber())) return FeedMatch.REJECT;
        String health = LabRoutingLookupDao.hl7HealthNumber(selected.getHealthNumber());
        String other = LabRoutingLookupDao.hl7HealthNumber(candidate.getHealthNumber());
        if (StringUtils.isNotBlank(health) && StringUtils.isNotBlank(other)) {
            // Two different source health numbers are two patients, whatever chart they reached.
            if (!health.equals(other)) return FeedMatch.REJECT;
            if (!gdml) return FeedMatch.ACCEPT;
        }
        // GDML always requires a common chart. ExcellerisON needs it when either
        // health number is missing, so a correction can still join the original.
        return FeedMatch.CHECK_ROUTING;
    }

    private static Optional<Integer> routedPatient(int labNo) {
        var patients = SpringUtils.getBean(PatientLabRoutingDao.class).findByLabNoAndLabType(labNo, PatientLabRoutingDao.HL7)
                .stream().map(PatientLabRouting::getDemographicNo).distinct().toList();
        return patients.size() == 1 && patients.getFirst() != null && patients.getFirst() > 0
                ? Optional.of(patients.getFirst()) : Optional.empty();
    }

    /** OLIS can supply an accession on one copy and use the placer group on another. The
     * inbox searches by both accession and filler. These are candidates only, still subject
     * to the same order, date and patient checks below. Filing locks both sets before reading. */
    private static List<Object[]> versionCandidates(int labNo, boolean olis) {
        Hl7TextInfoDao dao = currentInfoDao();
        List<Object[]> byAccession = dao.findByLabIdViaMagic(labNo);
        if (!olis || byAccession.isEmpty()) return byAccession;
        Hl7TextInfo selected = (Hl7TextInfo) byAccession.getFirst()[1];
        if (StringUtils.isBlank(selected.getFillerOrderNum())) return byAccession;

        List<Object[]> candidates = new ArrayList<>(byAccession);
        for (Hl7TextInfo candidate : dao.findByFillerOrderNumber(selected.getFillerOrderNum())) {
            if (!Objects.equals(selected.getAccessionNumber(), candidate.getAccessionNumber())) {
                candidates.add(new Object[]{candidate, selected});
            }
        }
        return candidates;
    }

    /** Other identifiers on an unnamed copy may disclose another issuer. These additional reports
     * never enter the eligible set: filing only locks the original accession and filler. */
    private static void checkOtherOlisIssuers(OlisNormalizedReport order, List<Object[]> candidates,
                                             java.util.Map<Integer, OlisNormalizedReport> reports, Set<Integer> issuerOnly) {
        if (reports.size() < 2) return;
        var selected = (Hl7TextInfo) candidates.getFirst()[1];
        var direct = candidates.stream().map(row -> (Hl7TextInfo) row[0]).toList();
        OlisOrderEvidence.checkIssuers(currentInfoDao(), order, selected.getAccessionNumber(),
                selected.getFillerOrderNum(), direct, reports, others -> {
                    var confirmed = Set.copyOf(reports.keySet());
                    for (var other : others) {
                        if (!LabVersionChain.withinVersionWindow(other.getObrDate(), selected.getObrDate())) continue;
                        var copy = olisReport(currentMessageDao().find(other.getLabNumber()));
                        if (copy != null) reports.put(other.getLabNumber(), copy);
                    }
                    retainOlisPatient(selected.getLabNumber(), reports, confirmed, issuerOnly);
                });
    }

    private static String getMatchingLabs(String lab_no, IntPredicate includeReport,
                                          BiPredicate<Hl7TextInfo, Hl7TextInfo> sourceMatches, OlisPatientScope scope) {
        return getMatchingLabs(lab_no, includeReport, sourceMatches, scope, null, null);
    }

    private static String getMatchingLabs(String lab_no, IntPredicate includeReport,
                                          BiPredicate<Hl7TextInfo, Hl7TextInfo> sourceMatches, OlisPatientScope scope,
                                          String preloadedType, Hl7TextMessage selectedMessage) {
        String ret = "";
        int requestedLabNo = Integer.parseInt(lab_no);
        String msgType = preloadedType;
        if (msgType == null) {
            var source = currentMessageDao().findVersionSourceById(requestedLabNo);
            if (source != null) {
                msgType = source.type();
                selectedMessage = source.message();
            }
        }
        if ("CLS".equals(msgType)) {
            return getMatchingLabs_CLS(lab_no, includeReport, sourceMatches);
        }

        boolean olis = OlisHl7DisplayHandler.MSG_TYPE.equals(msgType);
        OlisNormalizedReport order = olis
                ? olisReport(selectedMessage != null ? selectedMessage : currentMessageDao().find(requestedLabNo)) : null;
        if (olis && order == null) return lab_no;
        var olisVersions = new java.util.LinkedHashMap<Integer, OlisNormalizedReport>();
        Set<Integer> eligibleOlis = olis ? new java.util.HashSet<>() : Set.of();

        boolean gdml = "GDML".equals(msgType);
        var candidates = versionCandidates(ConversionUtils.fromIntString(lab_no), olis);
        if (gdml || "ExcellerisON".equals(msgType)) {
            sourceMatches = sourceMatches.and((candidate, selected) ->
                    matchesRoutedFeed(candidate, selected, gdml, Hl7textResultsData::routedPatient));
        } else if (!olis) {
            sourceMatches = sourceMatches.and(patientFilter(candidates.stream().filter(row ->
                    LabVersionChain.withinVersionWindow(((Hl7TextInfo) row[0]).getObrDate(),
                            ((Hl7TextInfo) row[1]).getObrDate())).toList()));
        }
        boolean cml = "CML".equals(msgType);
        java.util.Map<Integer, io.github.carlos_emr.carlos.lab.ca.all.parsers.CMLHandler> cmlVersions = new java.util.LinkedHashMap<>();
        java.util.Set<Integer> seenVersions = new java.util.HashSet<>();

        for (Object[] o : candidates) {
            Hl7TextInfo a = (Hl7TextInfo) o[0];
            Hl7TextInfo b = (Hl7TextInfo) o[1];

            int labNo = a.getLabNumber();

            if (LabVersionChain.withinVersionWindow(a.getObrDate(), b.getObrDate())) {
                boolean eligible = sourceMatches.test(a, b) && includeReport.test(labNo);
                if (olis) {
                    // An unlinked report for the same patient can identify a second laboratory
                    // using this number. It cannot supply or replace the chart's measurements.
                    OlisNormalizedReport copy = labNo == b.getLabNumber()
                            ? order : olisReport(currentMessageDao().find(labNo));
                    if (copy == null) continue;
                    olisVersions.put(labNo, copy);
                    if (scope == OlisPatientScope.PATIENT_MATCH && labNo != b.getLabNumber()
                            && !sameOlisPatientForMatch(order, copy)) continue;
                    if (eligible) eligibleOlis.add(labNo);
                } else if (!eligible) {
                    continue;
                } else if (cml) {
                    if (!seenVersions.add(labNo)) continue;
                    Hl7TextMessage version = labNo == requestedLabNo && selectedMessage != null
                            ? selectedMessage : currentMessageDao().find(labNo);
                    if (version == null) throw new IncompleteCmlVersionChainException("A CML version has no stored source message");
                    if ("CML".equals(version.getType())) {
                        MessageHandler parser = Factory.getHandler(version);
                        if (!(parser instanceof io.github.carlos_emr.carlos.lab.ca.all.parsers.CMLHandler cmlHandler)) {
                            throw new IncompleteCmlVersionChainException("A stored CML version cannot be parsed");
                        }
                        // Order by the lab's revision evidence, never stale persisted completeness.
                        cmlVersions.put(labNo, cmlHandler);
                    }
                } else {
                    if (ret.equals("")) ret = "" + labNo;
                    else ret = ret + "," + labNo;
                }
            }
        }

        if (olis) {
            Set<Integer> issuerOnly = new java.util.HashSet<>();
            retainOlisPatient(Integer.parseInt(lab_no), olisVersions,
                    scope == OlisPatientScope.FILING ? eligibleOlis : Set.of(), issuerOnly);
            checkOtherOlisIssuers(order, candidates, olisVersions, issuerOnly);
            List<Integer> matches = order.matchingOrderVersions(olisVersions, issuerOnly).stream()
                    .filter(eligibleOlis::contains).toList();
            ret = OlisNormalizedReport.orderedOlisVersions(matches, id -> parseObservationDate(olisVersions.get(id).issuedTimestamp()))
                    .stream().map(String::valueOf).collect(Collectors.joining(","));
        } else if (cml) {
            ret = io.github.carlos_emr.carlos.lab.service.CmlVersionPolicy.order(cmlVersions).stream()
                    .map(String::valueOf).collect(java.util.stream.Collectors.joining(","));
        }
        if (ret.equals("")) return (lab_no);
        else return (ret);
    }

    static String filterMatchingLabs(String labs, IntPredicate includeReport) {
        return Arrays.stream(labs.split(","))
                .map(String::trim)
                .filter(lab -> includeReport.test(Integer.parseInt(lab)))
                .collect(Collectors.joining(","));
    }

    /**
     * Populates ArrayList with labs attached to a consultation request
     */
    // Populates labs to consult request
    public static ArrayList<LabResultData> populateHL7ResultsData(String demographicNo, String consultationId, boolean attached) {
        List<LabResultData> attachedLabs = new ArrayList<LabResultData>();
        for (Object[] o : consultDocsDao.findLabs(ConversionUtils.fromIntString(consultationId))) {
            if (!"HL7".equals(((PatientLabRouting) o[1]).getLabType())) continue;
            ConsultDocs c = (ConsultDocs) o[0];
            LabResultData lbData = new LabResultData(LabResultData.HL7TEXT);
            lbData.labPatientId = ConversionUtils.toIntString(c.getDocumentNo());
            attachedLabs.add(lbData);
        }
        List<Object[]> labsHl7 = hl7TxtInfoDao.findByDemographicId(ConversionUtils.fromIntString(demographicNo));
        return populateHL7ResultsData(attachedLabs, labsHl7, attached);
    }

    public static ArrayList<LabResultData> populateHL7ResultsDataEForm(String demographicNo, String fdid, boolean attached) {
        List<LabResultData> attachedLabs = new ArrayList<LabResultData>();
        for (Object[] o : eformDocsDao.findLabs(ConversionUtils.fromIntString(fdid))) {
            if (!"HL7".equals(((PatientLabRouting) o[1]).getLabType())) continue;
            EFormDocs c = (EFormDocs) o[0];
            LabResultData lbData = new LabResultData(LabResultData.HL7TEXT);
            lbData.labPatientId = ConversionUtils.toIntString(c.getDocumentNo());
            attachedLabs.add(lbData);
        }
        List<Object[]> labsHl7 = hl7TxtInfoDao.findByDemographicId(ConversionUtils.fromIntString(demographicNo));
        return populateHL7ResultsData(attachedLabs, labsHl7, attached);
    }

    // Populates labs to consult response
    public static ArrayList<LabResultData> populateHL7ResultsDataConsultResponse(String demographicNo, String consultationId, boolean attached) {
        List<LabResultData> attachedLabs = new ArrayList<LabResultData>();
        for (Object[] o : consultResponseDocDao.findLabs(ConversionUtils.fromIntString(consultationId))) {
            if (!"HL7".equals(((PatientLabRouting) o[1]).getLabType())) continue;
            ConsultResponseDoc c = (ConsultResponseDoc) o[0];
            LabResultData lbData = new LabResultData(LabResultData.HL7TEXT);
            lbData.labPatientId = ConversionUtils.toIntString(c.getDocumentNo());
            attachedLabs.add(lbData);
        }
        List<Object[]> labsHl7 = hl7TxtInfoDao.findByDemographicId(ConversionUtils.fromIntString(demographicNo));
        return populateHL7ResultsData(attachedLabs, labsHl7, attached);
    }

    // Populates labs private shared method
    private static ArrayList<LabResultData> populateHL7ResultsData(List<LabResultData> attachedLabs, List<Object[]> labsHl7, boolean attached) {
        ArrayList<LabResultData> labResults = new ArrayList<LabResultData>();

        LabResultData lbData = new LabResultData(LabResultData.HL7TEXT);
        LabResultData.CompareId c = lbData.getComparatorId();
        for (Object[] o : labsHl7) {
            Hl7TextInfo i = (Hl7TextInfo) o[0];
            PatientLabRouting p = (PatientLabRouting) o[1];

            lbData.segmentID = ConversionUtils.toIntString(i.getLabNumber());
            lbData.labPatientId = ConversionUtils.toIntString(p.getLabNo());
            lbData.dateTime = i.getObrDate();
            lbData.discipline = i.getDiscipline();
            lbData.accessionNumber = i.getAccessionNumber();
            lbData.finalResultsCount = i.getFinalResultCount();
            lbData.label = i.getLabel();

            if (attached && Collections.binarySearch(attachedLabs, lbData, c) >= 0) labResults.add(lbData);
            else if (!attached && Collections.binarySearch(attachedLabs, lbData, c) < 0) labResults.add(lbData);

            lbData = new LabResultData(LabResultData.HL7TEXT);
        }

        return labResults;
    }

    /**
     * End Populates labs attached to consultation
     */


    public static ArrayList<LabResultData> getNotAckLabsFromLabNos(List<String> labNos) {
        ArrayList<LabResultData> ret = new ArrayList<LabResultData>();
        LabResultData lrd = new LabResultData();
        for (String labNo : labNos) {
            lrd = getNotAckLabResultDataFromLabNo(labNo);
            ret.add(lrd);
        }
        return ret;
    }

    public static LabResultData getNotAckLabResultDataFromLabNo(String labNo) {
        LabResultData lbData = new LabResultData(LabResultData.HL7TEXT);
        // note to self: lab reports not found in the providerLabRouting table will not show up - need to ensure every lab is entered in providerLabRouting, with '0'
        // for the providers number if unable to find correct providers

        List<Hl7TextInfo> infos = hl7TxtInfoDao.findByLabId(ConversionUtils.fromIntString(labNo));
        if (infos.isEmpty()) return lbData;

        Hl7TextInfo info = infos.get(0);

        lbData.labType = LabResultData.HL7TEXT;
        lbData.segmentID = "" + info.getLabNumber();
        //check if any demographic is linked to this lab
        if (lbData.isMatchedToPatient()) {
            //get matched demographic no
            List<PatientLabRouting> rs = patientLabRoutingDao.findByLabNoAndLabType(Integer.parseInt(lbData.segmentID), lbData.labType);
            if (!rs.isEmpty()) {
                lbData.setLabPatientId("" + rs.get(0).getDemographicNo());
            } else {
                lbData.setLabPatientId("-1");
            }
        } else {
            lbData.setLabPatientId("-1");
        }
        lbData.acknowledgedStatus = "U";
        lbData.accessionNumber = info.getAccessionNumber();
        lbData.healthNumber = info.getHealthNumber();
        lbData.patientName = info.getLastName() + ", " + info.getFirstName();
        lbData.sex = info.getSex();

        lbData.resultStatus = info.getResultStatus();
        if (lbData.resultStatus != null && lbData.resultStatus.equals("A")) {
            lbData.abn = true;
        }

        lbData.dateTime = info.getObrDate();

        //priority
        String priority = info.getPriority();

        if (priority != null && !priority.equals("")) {
            switch (priority.charAt(0)) {
                case 'C':
                    lbData.priority = "Critical";
                    break;
                case 'S':
                    lbData.priority = "Stat/Urgent";
                    break;
                case 'U':
                    lbData.priority = "Unclaimed";
                    break;
                case 'A':
                    lbData.priority = "ASAP";
                    break;
                case 'L':
                    lbData.priority = "Alert";
                    break;
                default:
                    lbData.priority = "Routine";
                    break;
            }
        } else {
            lbData.priority = "----";
        }

        lbData.requestingClient = info.getRequestingProvider();
        lbData.applyListingReportStatus(info.getReportStatus());
        lbData.discipline = info.getDiscipline();
        lbData.finalResultsCount = info.getFinalResultCount();

        return lbData;
    }

    public static ArrayList<LabResultData> populateHl7ResultsData(String providerNo, String demographicNo, String patientFirstName, String patientLastName, String patientHealthNumber, String status, Integer labNo) {

        if (providerNo == null) {
            providerNo = "";
        }
        if (patientFirstName == null) {
            patientFirstName = "";
        }
        if (patientLastName == null) {
            patientLastName = "";
        }
        if (status == null) {
            status = "";
        }

        patientHealthNumber = StringUtils.trimToNull(patientHealthNumber);

        ArrayList<LabResultData> labResults = new ArrayList<LabResultData>();

        List<Object[]> routings = null;

        if (labNo != null && labNo.intValue() > 0) {
            routings = new ArrayList<Object[]>();
            for (Hl7TextInfo info : hl7TxtInfoDao.findByLabId(labNo)) {
                routings.add(new Object[]{info});
            }
        } else if (demographicNo == null) {
            // note to self: lab reports not found in the providerLabRouting table will not show up -
            // need to ensure every lab is entered in providerLabRouting, with '0'
            // for the providers number if unable to find correct providers
            routings = hl7TxtInfoDao.findLabsViaMagic(status, providerNo, patientFirstName, patientLastName, patientHealthNumber);
        } else {
            routings = hl7TxtInfoDao.findByDemographicId(ConversionUtils.fromIntString(demographicNo));
        }

        java.util.Map<Integer, Integer> firstDemoByLabNo = Collections.emptyMap();
        if (demographicNo == null && !routings.isEmpty()) {
            List<Integer> labNos = new ArrayList<>(routings.size());
            for (Object[] o : routings) {
                Hl7TextInfo hl7 = (Hl7TextInfo) o[0];
                if (hl7 != null) {
                    labNos.add(hl7.getLabNumber());
                }
            }
            java.util.Map<Integer, Integer> loaded =
                    currentPatientLabRoutingDao().findFirstDemographicNosByLabTypeAndLabNos(
                            LabResultData.HL7TEXT, labNos);
            if (loaded != null) {
                firstDemoByLabNo = loaded;
            }
        }

        for (Object[] o : routings) {
            Hl7TextInfo hl7 = (Hl7TextInfo) o[0];
            //PatientLabRouting p = (PatientLabRouting) o[1];

            LabResultData lbData = new LabResultData(LabResultData.HL7TEXT);
            lbData.labType = LabResultData.HL7TEXT;
            lbData.segmentID = "" + hl7.getLabNumber();

            //if the demographic number is null find a matching demo
            if (demographicNo == null) {
                Integer demoNo = firstDemoByLabNo.get(hl7.getLabNumber());
                boolean matched = (demoNo != null && demoNo.intValue() != 0);
                lbData.isMatchedToPatient = matched;
                lbData.setLabPatientId(matched ? demoNo.toString() : "-1");
            } else {
                lbData.setLabPatientId(demographicNo);
            }

            if (o.length == 1) {
                lbData.acknowledgedStatus = "U";
            } else {
                if (demographicNo == null && !providerNo.equals("0")) {
                    lbData.acknowledgedStatus = hl7.getResultStatus();
                } else {
                    lbData.acknowledgedStatus = "U";
                }
            }

            lbData.accessionNumber = hl7.getAccessionNumber();
            lbData.healthNumber = hl7.getHealthNumber();
            lbData.patientName = hl7.getLastName() + ", " + hl7.getFirstName();
            lbData.sex = hl7.getSex();
            lbData.label = hl7.getLabel();

            lbData.resultStatus = hl7.getResultStatus();
            if (lbData.resultStatus != null && lbData.resultStatus.equals("A")) {
                lbData.abn = true;
            }

            lbData.dateTime = hl7.getObrDate();

            //priority
            String priority = hl7.getPriority();

            if (priority != null && !priority.equals("")) {
                switch (priority.charAt(0)) {
                    case 'C':
                        lbData.priority = "Critical";
                        break;
                    case 'S':
                        lbData.priority = "Stat/Urgent";
                        break;
                    case 'U':
                        lbData.priority = "Unclaimed";
                        break;
                    case 'A':
                        lbData.priority = "ASAP";
                        break;
                    case 'L':
                        lbData.priority = "Alert";
                        break;
                    default:
                        lbData.priority = "Routine";
                        break;
                }
            } else {
                lbData.priority = "----";
            }

            lbData.requestingClient = hl7.getRequestingProvider();
            lbData.applyListingReportStatus(hl7.getReportStatus());
            lbData.discipline = hl7.getDiscipline();
            lbData.finalResultsCount = hl7.getFinalResultCount();
            labResults.add(lbData);
        }

        return labResults;
    }

    public static ArrayList<LabResultData> populateHl7ResultsData(String providerNo, String demographicNo, String patientFirstName, String patientLastName, String patientHealthNumber,
                                                                  String status, boolean isPaged, Integer page, Integer pageSize, boolean mixLabsAndDocs, Boolean isAbnormal) {
        return populateHl7ResultsData(providerNo, demographicNo, patientFirstName, patientLastName, patientHealthNumber, status, isPaged, page, pageSize, mixLabsAndDocs, isAbnormal, null, null);
    }

    public static ArrayList<LabResultData> populateHl7ResultsData(String providerNo, String demographicNo, String patientFirstName, String patientLastName, String patientHealthNumber, String status, boolean isPaged, Integer page, Integer pageSize, boolean mixLabsAndDocs, Boolean isAbnormal, Date startDate, Date endDate) {
        return new ArrayList<>(populateHl7ResultsData(providerNo, demographicNo, patientFirstName, patientLastName, patientHealthNumber, status, isPaged, page, pageSize, mixLabsAndDocs, isAbnormal, startDate, endDate, null));
    }

    /**
     * As above, additionally keeping only labs whose routing row changed at or after
     * {@code acknowledgedSince}; see {@link Hl7TextInfoDao#findLabAndDocsViaMagic}.
     *
     * @param acknowledgedSince inclusive lower bound on the routing row's timestamp, or null for none
     */
    public static List<LabResultData> populateHl7ResultsData(String providerNo, String demographicNo, String patientFirstName, String patientLastName, String patientHealthNumber, String status, boolean isPaged, Integer page, Integer pageSize, boolean mixLabsAndDocs, Boolean isAbnormal, Date startDate, Date endDate, Date acknowledgedSince) {

        if (providerNo == null) {
            providerNo = "";
        }
        boolean searchProvider = !"-1".equals(providerNo) && !"".equals(providerNo);
        if (patientFirstName == null) {
            patientFirstName = "";
        }
        if (patientLastName == null) {
            patientLastName = "";
        }
        if (patientHealthNumber == null) {
            patientHealthNumber = "";
        }
        if (status == null || "U".equals(status)) {
            status = "";
        }

        boolean patientSearch = !"".equals(patientFirstName) || !"".equals(patientLastName) || !"".equals(patientHealthNumber);

        ArrayList<LabResultData> labResults = new ArrayList<LabResultData>();
        // note to self: lab reports not found in the providerLabRouting table will not show up - need to ensure every lab is entered in providerLabRouting, with '0'
        // for the providers number if unable to find correct providers

        for (Object[] i : hl7TxtInfoDao.findLabAndDocsViaMagic(providerNo, demographicNo, patientFirstName, patientLastName, patientHealthNumber, status, isPaged, page, pageSize, mixLabsAndDocs, isAbnormal, searchProvider, patientSearch, startDate, endDate, acknowledgedSince)) {

            String label = String.valueOf(i[0]);
            String lab_no = String.valueOf(i[1]);
            String sex = String.valueOf(i[2]);
            String health_no = String.valueOf(i[3]);
            String result_status = String.valueOf(i[4]);
            String observationDate = String.valueOf(NativeQueryValues.asString(i[5]));
            String priority = String.valueOf(i[6]);
            String requesting_client = String.valueOf(i[7]);
            String discipline = String.valueOf(i[8]);
            String last_name = String.valueOf(i[9]);
            String first_name = String.valueOf(i[10]);
            String report_status = String.valueOf(i[11]);
            String accessionNum = String.valueOf(i[12]);
            String final_result_count = String.valueOf(i[13]);
            String routingStatus = String.valueOf(i[14]);

            LabResultData lbData = new LabResultData(LabResultData.HL7TEXT);
            lbData.labType = LabResultData.HL7TEXT;
            lbData.segmentID = lab_no;

            if (demographicNo == null && !providerNo.equals("0")) {
                lbData.acknowledgedStatus = routingStatus;
            } else {
                lbData.acknowledgedStatus = "U";
            }

            lbData.accessionNumber = accessionNum;
            if (health_no != null && health_no.equals("null")) {
                health_no = "";
            }
            lbData.healthNumber = StringUtils.trimToEmpty(health_no);
            lbData.patientName = last_name + ", " + first_name;
            lbData.sex = sex;
            lbData.label = label;

            lbData.resultStatus = result_status;
            if (lbData.resultStatus != null && lbData.resultStatus.equals("A")) {
                lbData.abn = true;
            }

            lbData.dateTime = observationDate;

            if (priority != null && !priority.equals("")) {
                switch (priority.charAt(0)) {
                    case 'C':
                        lbData.priority = "Critical";
                        break;
                    case 'S':
                        lbData.priority = "Stat/Urgent";
                        break;
                    case 'U':
                        lbData.priority = "Unclaimed";
                        break;
                    case 'A':
                        lbData.priority = "ASAP";
                        break;
                    case 'L':
                        lbData.priority = "Alert";
                        break;
                    default:
                        lbData.priority = "Routine";
                        break;
                }
            } else {
                lbData.priority = "----";
            }

            lbData.requestingClient = requesting_client;
            lbData.applyListingReportStatus(report_status);
            lbData.cancelledReport = "X".equals(report_status);
            lbData.discipline = discipline;
            lbData.finalResultsCount = ConversionUtils.fromIntString(final_result_count);
            labResults.add(lbData);
        }

        return labResults;
    }
}
