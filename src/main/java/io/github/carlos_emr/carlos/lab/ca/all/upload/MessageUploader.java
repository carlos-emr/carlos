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
 * Modifications by CARLOS Contributors, 2026.
 */


/*
 * MessageUploader.java
 *
 * Created on June 18, 2007, 1:53 PM
 *
 * To change this template, choose Tools | Template Manager
 * and open the template in the editor.
 */

package io.github.carlos_emr.carlos.lab.ca.all.upload;

import java.sql.SQLException;
import java.util.*;
import io.github.carlos_emr.carlos.commn.dao.*;
import io.github.carlos_emr.carlos.commn.model.*;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.*;
import java.util.Base64;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.UnexpectedRollbackException;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.OtherIdManager;
import io.github.carlos_emr.carlos.integration.olis.ingest.OlisLaboratoryCopy;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.commn.dao.LabRoutingLookupDao;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.OscarAuditLogger;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.demographic.data.DemographicMergeResolver;
import io.github.carlos_emr.carlos.demographic.data.DemographicMerged;
import io.github.carlos_emr.carlos.lab.ca.all.Hl7textResultsData;
import io.github.carlos_emr.carlos.lab.service.MrpRoutingService;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import org.springframework.stereotype.Service;

/** Stores and routes uploaded HL7 laboratory reports using Spring-injected DAOs and services. */
@Service
public class MessageUploader {

    private static final Logger logger = MiscUtils.getLogger();

    private final PatientLabRoutingDao patientLabRoutingDao;
    private final ProviderLabRoutingDao providerLabRoutingDao;
    private final RecycleBinDao recycleBinDao;
    private final Hl7TextInfoDao hl7TextInfoDao;
    private final Hl7TextMessageDao hl7TextMessageDao;
    private final MeasurementsExtDao measurementsExtDao;
    private final MeasurementDao measurementDao;
    private final FileUploadCheckDao fileUploadCheckDao;
    private final DemographicManager demographicManager;
    private final DemographicMergedDao demographicMergedDao;
    private final MrpRoutingService mrpRoutingService;
    private final ProviderDao providerDao;
    private final LabRoutingLookupDao labRoutingLookupDao;
    private final PlatformTransactionManager transactionManager;
    private final OscarAuditLogger auditLogger;

    /**
     * Creates a MessageUploader backed by Spring-managed DAOs and services.
     *
     * @param patientLabRoutingDao PatientLabRoutingDao patient routing DAO
     * @param providerLabRoutingDao ProviderLabRoutingDao provider routing DAO
     * @param recycleBinDao RecycleBinDao recycle bin archive DAO
     * @param hl7TextInfoDao Hl7TextInfoDao lab info DAO
     * @param hl7TextMessageDao Hl7TextMessageDao lab message DAO
     * @param measurementsExtDao MeasurementsExtDao measurement extension DAO
     * @param measurementDao MeasurementDao measurement DAO
     * @param fileUploadCheckDao FileUploadCheckDao upload checksum DAO
     * @param demographicManager DemographicManager patient manager
     * @param demographicMergedDao DemographicMergedDao merged-chart DAO
     * @param mrpRoutingService MrpRoutingService MRP routing rules service
     * @param providerDao ProviderDao provider lookup DAO
     * @param labRoutingLookupDao LabRoutingLookupDao lab routing lookup DAO
     * @param transactionManager PlatformTransactionManager transaction manager
     * @param auditLogger OscarAuditLogger audit logger for skipped duplicates
     */
    public MessageUploader(PatientLabRoutingDao patientLabRoutingDao,
                           ProviderLabRoutingDao providerLabRoutingDao,
                           RecycleBinDao recycleBinDao,
                           Hl7TextInfoDao hl7TextInfoDao,
                           Hl7TextMessageDao hl7TextMessageDao,
                           MeasurementsExtDao measurementsExtDao,
                           MeasurementDao measurementDao,
                           FileUploadCheckDao fileUploadCheckDao,
                           DemographicManager demographicManager,
                           DemographicMergedDao demographicMergedDao,
                           MrpRoutingService mrpRoutingService,
                           ProviderDao providerDao,
                           LabRoutingLookupDao labRoutingLookupDao,
                           PlatformTransactionManager transactionManager,
                           OscarAuditLogger auditLogger) {
        this.patientLabRoutingDao = patientLabRoutingDao;
        this.providerLabRoutingDao = providerLabRoutingDao;
        this.recycleBinDao = recycleBinDao;
        this.hl7TextInfoDao = hl7TextInfoDao;
        this.hl7TextMessageDao = hl7TextMessageDao;
        this.measurementsExtDao = measurementsExtDao;
        this.measurementDao = measurementDao;
        this.fileUploadCheckDao = fileUploadCheckDao;
        this.demographicManager = demographicManager;
        this.demographicMergedDao = demographicMergedDao;
        this.mrpRoutingService = mrpRoutingService;
        this.providerDao = providerDao;
        this.labRoutingLookupDao = labRoutingLookupDao;
        this.transactionManager = transactionManager;
        this.auditLogger = auditLogger;
    }

    public String routeReport(LoggedInInfo loggedInInfo, String serviceName, String type, String hl7Body, int fileId) throws Exception {
        return routeReport(loggedInInfo, serviceName, type, hl7Body, fileId, null);
    }

    /**
     * Insert the lab into the proper tables of the database
     */
    public String routeReport(LoggedInInfo loggedInInfo, String serviceName, String type, String hl7Body, int fileId, RouteReportResults results) throws Exception {
        return routeReport(loggedInInfo, serviceName, Factory.getHandler(type, hl7Body), hl7Body, fileId, results, type);
    }

    public String routeReport(LoggedInInfo loggedInInfo, String serviceName, MessageHandler h, String hl7Body, int fileId, RouteReportResults results, String type) throws Exception {

        String retVal = "";

        if (h == null) {
            throw new Exception("Unabled to continue. No valid handler found.");
        }
        if (("PATHL7".equals(type) || "ALPHA".equals(type) || "CDL".equals(type)) && h.getOBRCount() == 0) {
            throw new IllegalArgumentException("A " + type + " report must contain an order");
        }
        if (h instanceof io.github.carlos_emr.carlos.lab.ca.all.parsers.ExcellerisOntarioHandler ontario) {
            // New Ontario uploads only; stored reports are read without these checks.
            ontario.requireUploadableReport();
        }
        if (carriesResults(hl7Body) && showsNoResults(h)) {
            // Stored, it would look like a report without results, with no abnormal flag. Refused, it
            // leaves no checksum either, so the same file can be sent again under the right type.
            throw new IllegalArgumentException(
                    "The reader of this laboratory type found none of the results in the message");
        }
        
        String firstName = h.getFirstName();
        String lastName = h.getLastName();
        String dob = h.getDOB();
        String sex = h.getSex();
        String hin = h.getHealthNum();
        String priority = h.getMsgPriority();
        String requestingClient = h.getDocName();
        String reportStatus = h.getOrderStatus();
        String accessionNum = h.getAccessionNum();
        String fillerOrderNum = h.getFillerOrderNumber();
        String sendingFacility = h.getPatientLocation();
        ArrayList<String> docNums = h.getDocNums();
        int finalResultCount = h.getOBXFinalResultCount();

        /*
         * Temporary test for Excelleris labs.  This method should be added to the
         * interface if useful with other HL7 labs.
         */
        String label = "";
        if (h instanceof PATHL7Handler) {
            label = ((PATHL7Handler) h).getLabel();
        }

        if (h instanceof HHSEmrDownloadHandler) {
            try {
                String chartNo = ((HHSEmrDownloadHandler) h).getPatientIdByType("MR");
                if (chartNo != null) {
                    //let's get the hin
                    List<Demographic> clients = demographicManager.getDemosByChartNo(loggedInInfo, chartNo);
                    if (clients != null && clients.size() > 0) {
                        hin = clients.get(0).getHin();
                    }
                }
            } catch (Exception e) {
                logger.error("HHS ERROR: {}", LogSafe.exceptionTrace(e));
            }
        }

        // get actual ohip numbers based on doctor first and last name for spire lab
        if (h instanceof SpireHandler spire) {
            docNums = findProvidersForSpireLab(spire.getDocNames());
        }

        String obrDate = observationDateForStorage(h);
        Integer limit = null;
        boolean orderByLength = false;
        String search = null;
        if ("Spire".equals(type)) {
            limit = Integer.valueOf(1);
            orderByLength = true;
            search = "provider_no";
        }

        if ( "MEDITECH".equals(type) || "ExcellerisON".equals(type) ) {
            search = "practitionerNo"; // ie the college number <oscarDB>.Provider.practitionerNo
        }

        if ("IHAPOI".equals(type)) {
            search = "hso_no";
        }

        PatientLabRoutingResult patient = matchPatient(loggedInInfo, lastName, firstName, sex, dob, hin);
        Integer olisCopy = patient == null ? null : findOlisCopy(h, accessionNum, obrDate, patient.getDemographicNo());
        if (olisCopy != null) {
            routeStoredCopy(olisCopy, findProviders(docNums, search, limit, orderByLength), patient.getProviderNo(),
                    loggedInInfo == null ? null : loggedInInfo.getLoggedInProviderNo());
            auditLogger.log(loggedInInfo, "Lab", "Skip",
                    "reason=received from OLIS as lab " + olisCopy + "; removal=system; downloaded from=" + type
                            + "; accession=" + accessionNum + "; collected=" + obrDate);
            if (results != null) {
                results.segmentId = olisCopy;
            }
            return h.audit();
        }

        String discipline = disciplineForStorage(h);
        Hl7TextMessage hl7TextMessage = new Hl7TextMessage();
        Hl7TextInfo hl7TextInfo = new Hl7TextInfo();
        int insertID = 0;
        hl7TextMessage.setFileUploadCheckId(fileId);
        hl7TextMessage.setType(type);
        hl7TextMessage.setBase64EncodedeMessage(new String(Base64.getEncoder().encode(hl7Body.getBytes(MiscUtils.DEFAULT_UTF8_ENCODING)), MiscUtils.DEFAULT_UTF8_ENCODING));
        hl7TextMessage.setServiceName(serviceName);
        hl7TextMessageDao.persist(hl7TextMessage);

        insertID = hl7TextMessage.getId();
        hl7TextInfo.setLabNumber(insertID);
        hl7TextInfo.setLastName(lastName);
        hl7TextInfo.setFirstName(firstName);
        hl7TextInfo.setSex(sex);
        hl7TextInfo.setHealthNumber(hin);
        hl7TextInfo.setResultStatus(MessageHandler.hasCurrentAbnormalResult(h) ? "A" : "");
        hl7TextInfo.setFinalResultCount(finalResultCount);
        hl7TextInfo.setObrDate(obrDate);
        hl7TextInfo.setPriority(priority);
        hl7TextInfo.setRequestingProvider(requestingClient);
        if ("ExcellerisON".equals(type)) hl7TextInfo.setReportedDiscipline(discipline);
        else hl7TextInfo.setDiscipline(discipline);
        hl7TextInfo.setReportStatus(reportStatus);
        hl7TextInfo.setAccessionNumber(accessionNum);
        hl7TextInfo.setSendingFacility(sendingFacility);
        hl7TextInfo.setFillerOrderNum(fillerOrderNum);

        label = mergeLabLabels(hl7TextInfoDao.findLabelHistory(accessionNum, type, sendingFacility, hin), label);
        hl7TextInfo.setLabel(label);

        hl7TextInfoDao.persist(hl7TextInfo);

        String demProviderNo = null;

        demProviderNo = patientRouteReport(insertID, patient);

        providerRouteReport(String.valueOf(insertID), docNums, demProviderNo, type, search, limit, orderByLength,
                loggedInInfo == null ? null : loggedInInfo.getLoggedInProviderNo());
        retVal = h.audit();
        if (results != null) {
            results.segmentId = insertID;
        }

        return (retVal);

    }

    /**
     * The same report as OLIS delivered it to this chart, or {@code null}. OLIS and the laboratory can both send a
     * report, and it is shown once (OntarioMD OLIS04.04). The newest copy from OLIS decides, and only when it says all
     * that this one says. The laboratory's next version of a stored report is always stored, because nothing else
     * replaces that report and its measurements.
     */
    private Integer findOlisCopy(MessageHandler report, String accession, String collected, Integer demographicNo) {
        // A report that was filed before a merge of charts is still linked to the old one.
        var merges = new DemographicMergeResolver(demographicMergedDao);
        Set<Integer> charts = merges.chartsOf(demographicNo);
        String day = StringUtils.left(collected, 10);
        if (StringUtils.length(day) != 10) return null;
        List<Integer> sameDay = charts.stream()
                .flatMap(chart -> hl7TextInfoDao.findByDemographicId(chart).stream())
                .map(row -> (Hl7TextInfo) row[0])
                .filter(info -> day.equals(StringUtils.left(info.getObrDate(), 10)))
                .map(Hl7TextInfo::getLabNumber).distinct().toList();
        if (sameDay.isEmpty()) return null;
        Map<Integer, OlisHl7DisplayHandler> copies = new HashMap<>();
        Map<Integer, OlisNormalizedReport> reports = new HashMap<>();
        for (Hl7TextMessage stored : hl7TextMessageDao.findByIds(sameDay)) {
            if (!OlisHl7DisplayHandler.MSG_TYPE.equals(stored.getType())) continue;
            if (!(Factory.getHandler(stored) instanceof OlisHl7DisplayHandler olis)) return null;
            // The indexed accession can change between releases. ORC-4 is the report number.
            OlisNormalizedReport copy = olis.getNormalizedReport();
            if (OlisLaboratoryCopy.includesReportNumber(copy.placerGroupNumber(), accession)) {
                copies.put(stored.getId(), olis);
                reports.put(stored.getId(), copy);
            }
        }
        if (copies.isEmpty()) return null;
        // A partial number can match several orders. None can safely stand in for the direct report.
        List<Integer> versions = reports.values().iterator().next().matchingOrderVersions(reports);
        if (versions.size() != copies.size()) return null;
        int current = OlisNormalizedReport.orderedOlisVersions(versions,
                id -> Hl7textResultsData.parseObservationDate(copies.get(id).getMsgDate())).getLast();
        return OlisLaboratoryCopy.saysNothingNew(report, copies.get(current))
                && !hasEarlierVersion(accession, charts) ? current : null;
    }

    /** Whether a laboratory has sent a report with this number before, for this patient or for one not matched yet. */
    private boolean hasEarlierVersion(String accession, Set<Integer> charts) {
        return hl7TextInfoDao.searchByAccessionNumber(accession).stream().map(Hl7TextInfo::getLabNumber)
                .filter(labNo -> {
                    Hl7TextMessage stored = hl7TextMessageDao.find(labNo);
                    return stored != null && !"OLIS_HL7".equals(stored.getType());
                })
                .anyMatch(labNo -> patientLabRoutingDao.findByLabNoAndLabType(labNo, "HL7").stream()
                        .map(PatientLabRouting::getDemographicNo)
                        .allMatch(chart -> chart == null || chart <= 0 || charts.contains(chart)));
    }

    /**
     * Gives a stored report to those whom its second copy names. When the clinic knows none of them, nothing changes:
     * somebody has the report already, or it waits in the unclaimed list.
     */
    private void routeStoredCopy(int labNo, Set<String> named, String altProviderNo, String uploaderProviderNo)
            throws SQLException {
        named.removeIf(providerNo -> !mrpRoutingService.reachesActiveInbox(providerNo, "HL7"));
        if (named.isEmpty()) {
            return;
        }
        routeToProviders(String.valueOf(labNo), named, altProviderNo,
                new ProviderLabRouting(providerLabRoutingDao, transactionManager), mrpRoutingService, uploaderProviderNo);
        for (ProviderLabRoutingModel unclaimed : providerLabRoutingDao.findByLabNoAndLabTypeAndProviderNo(
                labNo, "HL7", ProviderLabRoutingDao.UNCLAIMED_PROVIDER)) {
            if (ProviderLabRoutingDao.STATUS.N.name().equals(unclaimed.getStatus())) {
                providerLabRoutingDao.remove(unclaimed.getId());
            }
        }
    }

    /** The time a report is stored under in {@code hl7TextInfo.obr_date}. */
    static String observationDateForStorage(MessageHandler h) throws Exception {
        /*
         * start with OBR date because the date in the MSH segment may not be related to
         * when the actual lab result was observed.
         * Sometimes the "message date" is altered in data transfers or HL7 re-issues.
         */
        String obrDate = h.getServiceDate();
        if (obrDate == null || obrDate.isEmpty()) {
            obrDate = h.getMsgDate();
        }
        try {
            // reformat date
            String format = "yyyy-MM-dd HH:mm:ss".substring(0, obrDate.length() - 1);
            return UtilDateUtilities.DateToString(UtilDateUtilities.StringToDate(obrDate, format), "yyyy-MM-dd HH:mm:ss").trim();
        } catch (Exception e) {
            logger.error("Error parsing obr date: {}", LogSafe.exceptionTrace(e));
            throw e;
        }
    }

    /** Whether the message as sent has an OBX segment with a value (OBX-5). A pending test may have an empty one. */
    private static boolean carriesResults(String hl7Body) {
        int header = hl7Body.indexOf("MSH");
        if (header < 0 || hl7Body.length() < header + 4) return false;
        String separator = java.util.regex.Pattern.quote(hl7Body.substring(header + 3, header + 4));
        for (String segment : hl7Body.split("[\\r\\n]+")) {
            String[] fields = segment.stripLeading().split(separator, 7);
            if ("OBX".equals(fields[0]) && fields.length > 5 && !fields[5].isBlank()) return true;
        }
        return false;
    }

    private static boolean showsNoResults(MessageHandler h) {
        for (int i = 0; i < h.getOBRCount(); i++) {
            if (h.getOBXCount(i) > 0) return false;
        }
        return true;
    }

    static String disciplineForStorage(MessageHandler handler) {
        if (handler instanceof io.github.carlos_emr.carlos.lab.ca.all.parsers.ExcellerisOntarioHandler ontario) {
            return ontario.getDiscipline();
        }
        if (handler instanceof MEDITECHHandler meditech) return meditech.getDiscipline();
        java.util.StringJoiner sections = new java.util.StringJoiner("/");
        List<String> headers = handler.getHeaders();
        if (headers != null) {
            for (String header : headers) {
                if (header == null) continue;
                int end = header.indexOf("<br />");
                if (end < 0) end = header.indexOf(' ');
                String section = (end < 0 ? header : header.substring(0, end)).trim();
                if (!section.isEmpty()) sections.add(section);
            }
        }
        return sections.toString();
    }

    /**
     * Method findProvidersForSpireLab
     * Finds the providers that are associated with a spire lab.  (need to do this using doctor names, as
     * spire labs don't have a valid ohip number associated with them).
     */
    ArrayList<String> findProvidersForSpireLab(List<String> docNames) {
        var docNums = new java.util.LinkedHashSet<String>();
        if (docNames == null) return new ArrayList<>();
        for (String group : docNames) {
            if (group == null) continue;
            for (String name : group.split(",")) {
                String[] parts = name.strip().split("\\s+");
                int first = parts[0].matches("(?i)Dr\\.?") ? 1 : 0;
                int last = parts.length - 1;
                if (parts[last].matches("(?i)M\\.?D\\.?")) last--;
                if (first >= last) continue;

                List<Provider> matches = providerDao.getProviderLikeFirstLastName(
                        "%" + parts[first] + "%", parts[last]);
                int index = findProviderWithShortestFirstName(matches);
                if (index >= 0 && !"0".equals(matches.get(index).getProviderNo())) {
                    docNums.add(matches.get(index).getProviderNo());
                } else {
                    matches = providerDao.getProviderLikeFirstLastName("dr " + parts[first], parts[last]);
                    if (matches != null && matches.size() == 1 && !"0".equals(matches.getFirst().getProviderNo())) {
                        docNums.add(matches.getFirst().getProviderNo());
                    }
                }
            }
        }
        return new ArrayList<>(docNums);
    }

    /**
     * Method findProviderWithShortestFirstName
     * Finds the providers with the shortest first name in a list of providers.
     */
    private static int findProviderWithShortestFirstName(List<Provider> provList) {
        if (provList == null || provList.isEmpty())
            return -1;

        int index = 0;
        int shortestLength = provList.get(0).getFirstName().length();
        for (int i = 1; i < provList.size(); i++) {
            int curLength = provList.get(i).getFirstName().length();
            if (curLength < shortestLength) {
                index = i;
                shortestLength = curLength;
            }
        }

        return index;
    }

    /**
     * Attempt to match the doctors from the lab to a providers
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private void providerRouteReport(String labId, ArrayList<String> docNums, String altProviderNo, String labType, String search_on, Integer limit, boolean orderByLength, String uploaderProviderNo) throws Exception {
        routeToProviders(labId, findProviders(docNums, search_on, limit, orderByLength), altProviderNo,
                new ProviderLabRouting(providerLabRoutingDao, transactionManager),
                mrpRoutingService, uploaderProviderNo);
    }

    /** The providers whom the numbers in the message belong to, in match order. */
    private Set<String> findProviders(ArrayList<String> docNums, String search_on, Integer limit, boolean orderByLength) throws SQLException {
        // Using HashSet to avoid duplicate providers numbers
        LinkedHashSet<String> providerNums = new LinkedHashSet<>();

        if (docNums != null) {
            for (int i = 0; i < docNums.size(); i++) {

                if (docNums.get(i) != null && !((String) docNums.get(i)).trim().equals("")) {
                    providerNums.addAll(labRoutingLookupDao.findProviders(search_on, docNums.get(i),
                            "ON".equals(CarlosProperties.getInstance().getProperty("billregion", "ON")),
                            limit, orderByLength));

                    String otherIdMatchKey = CarlosProperties.getInstance().getProperty("lab.other_id_matching", "");
                    if (otherIdMatchKey.length() > 0) {
                        OtherId otherId = OtherIdManager.searchTable(OtherIdManager.PROVIDER, otherIdMatchKey, (String) docNums.get(i));
                        if (otherId != null) {
                            providerNums.add(otherId.getTableId());
                        }
                    }

                }
            }
        }
        return providerNums;
    }

    /**
     * Routes an uploaded HL7 lab to the providers matched from the message.
     *
     * <p>A matched provider counts only when routing to them reaches an inbox someone opens: their
     * record is active, or their forwarding rules lead to a provider whose record is
     * ({@link MrpRoutingService#reachesActiveInbox}). A deactivated provider with no such rule never
     * opens the inbox, so a result routed only to them was seen by nobody (#7112); one whose rule
     * forwards to a covering physician is still routed, because the router applies that rule only
     * when the lab is routed to them. When no matched provider counts, the lab goes to the matched patient's
     * MRP ({@code altProviderNo}), or to the unassigned inbox ({@code 0}) when no patient matched
     * either. When providers did match and the clinic has Provider Linking Rules on, the lab goes
     * to the MRP as well, so the family physician sees a result a specialist or locum ordered.
     * The router is idempotent and applies each recipient's forwarding rules.</p>
     *
     * @param labId the uploaded lab segment
     * @param providerNums providers matched from the message, in match order
     * @param altProviderNo the matched patient's MRP, or {@code 0} / {@code null}
     * @param routing the lab router
     * @param mrpRouting the Provider Linking Rules decision
     * @param uploaderProviderNo the uploading provider for the audit log, or {@code null}
     * @throws SQLException if a lab identifier is not numeric
     */
    static void routeToProviders(String labId, Set<String> providerNums, String altProviderNo,
                                 ProviderLabRouting routing, MrpRoutingService mrpRouting,
                                 String uploaderProviderNo) throws SQLException {
        Set<String> activeProviders = new LinkedHashSet<>();
        for (String providerNo : providerNums) {
            if (mrpRouting.reachesActiveInbox(providerNo, "HL7")) {
                activeProviders.add(providerNo);
            }
        }
        if (activeProviders.size() < providerNums.size()) {
            logger.info("Lab {} matched {} provider(s) who are not active and forward to no active provider; they are not routed",
                    LogSafe.sanitize(labId), providerNums.size() - activeProviders.size());
        }
        if (!activeProviders.isEmpty()) {
            for (String provider_no : activeProviders) {
                routing.route(labId, provider_no, "HL7");
            }
            if (mrpRouting.shouldRouteUploadToMrp(altProviderNo)) {
                String mrp = altProviderNo.trim();
                // An MRP who ordered the test was routed above; this is not a linking-rule routing.
                if (!activeProviders.contains(mrp)) {
                    mrpRouting.routeUploadedLabToMrp(labId, uploaderProviderNo);
                }
            }
        } else {
            if (altProviderNo == null || "0".equals(altProviderNo)
                    || !mrpRouting.routeUploadedFallbackToMrp(labId, uploaderProviderNo)) {
                routing.route(labId, "0", "HL7");
            }
        }
    }

    /** Attempt to match the patient from the lab to a demographic; {@code null} when none or more than one matches. */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private PatientLabRoutingResult matchPatient(LoggedInInfo loggedInInfo, String lastName, String firstName, String sex, String dob, String hin) throws SQLException {
        PatientLabRoutingResult result = null;

        List<LabRoutingLookupDao.Patient> matches = labRoutingLookupDao
                .findHl7Patients(lastName, firstName, sex, dob, hin,
                        CarlosProperties.getInstance().getBooleanProperty("LAB_NOMATCH_NAMES", "yes"));
        // Merged records are one patient only when every matching row resolves to the same head.
        DemographicMerged mergeChain = new DemographicMerged();
        Set<Integer> matchedHeads = new HashSet<>();
        boolean unresolvedChain = false;
        for (LabRoutingLookupDao.Patient match : matches) {
            result = new PatientLabRoutingResult();
            result.setDemographicNo(match.demographicNo());
            result.setProviderNo(match.providerNo());
            Integer head = mergeChain.findHead(match.demographicNo());
            if (head == null) unresolvedChain = true;
            else matchedHeads.add(head);
        }
        if (unresolvedChain || matchedHeads.size() > 1) result = null;

        if (result != null) {
            Integer headDemo = new DemographicMerged().getHead(result.getDemographicNo());
            if (headDemo != null && headDemo.intValue() != result.getDemographicNo()) {
                Demographic demoTmp = demographicManager.getDemographic(loggedInInfo, headDemo);
                if (demoTmp != null) {
                    result.setDemographicNo(demoTmp.getDemographicNo());
                    result.setProviderNo(demoTmp.getProviderNo());
                } else {
                    logger.info("Unable to load the head record of this patient record. (" + result.getDemographicNo() + ")");
                    result = null;
                }
            }
        }
        return result;
    }

    /**
     * Files the lab in the matched patient's chart and returns that patient's provider, who is used when no other provider can be found.
     */
    private String patientRouteReport(int labId, PatientLabRoutingResult result) {
        if (result == null) {
            logger.info("Could not find patient for lab: " + labId);
        } else {
            PatientLabRouting patientLabRouting = new PatientLabRouting();
            String demographicNo = result.getDemographicNo() != null ? result.getDemographicNo().toString() : "0";

            patientLabRouting.setDemographicNo(Integer.parseInt(demographicNo));
            patientLabRouting.setLabNo(labId);
            patientLabRouting.setLabType("HL7");
            patientLabRouting.setDateModified(new Date());
            patientLabRouting.setCreated(new Date());

            patientLabRoutingDao.persist(patientLabRouting);
            Hl7textResultsData.populateMeasurementsTable(Integer.toString(labId), demographicNo);
        }

        return (result != null) ? result.getProviderNo() : "0";
    }

    /**
     * Used when errors occur to clean the database of labs that have not been inserted into all of the necessary tables.
     *
     * <p>Every upload entry point runs the handlers inside {@code FileUploadCheck.storeIfNew}'s
     * transaction, which rolls back on an exception or a rejected parse, and a handler calls this from
     * its {@code catch} block. When the failure was a rejected insert, Hibernate has already marked that
     * transaction rollback-only and left the failed entity in the session with no id, so the first query
     * here threw {@code AssertionFailure} (HHH000099, which Hibernate itself logs at ERROR) out of the
     * handler before it logged the real cause (#4436). Nothing a rollback-only transaction wrote can
     * commit, so there is nothing to clean: this returns without touching the session.</p>
     *
     * <p>A transaction that is still healthy is cleaned as before, and so is a call with no transaction
     * at all. ({@code IHAPOIHandler} no longer relies on this: since #7113 it rejects the whole file when
     * any message fails, and the enclosing transaction's rollback removes its rows.) A failing cleanup is logged at WARN rather
     * than thrown, so it cannot replace the failure that brought the caller here. It does mark the
     * enclosing transaction rollback-only, because a half-finished cleanup that the caller then commits
     * would leave some rows removed and others stored; only if the transaction cannot be marked is the
     * failure rethrown, so that it still rolls back. A call with no transaction runs the cleanup in one of
     * its own, for the same all-or-nothing reason.</p>
     *
     * @param fileId the id of the {@code fileUploadCheck} row that the failed upload's rows reference
     */
    public void clean(int fileId) {
        if (isEnclosingTransactionRollbackOnly()) {
            logger.info("Not cleaning up a failed lab upload: its transaction is already rollback-only, so nothing it wrote can commit");
            return;
        }
        try {
            if (TransactionSynchronizationManager.isActualTransactionActive()) {
                removeStoredRows(fileId);
            } else {
                // Without a caller transaction every DAO call commits on its own, so a failure part-way would
                // leave some rows recycled and removed and the rest stored. One transaction makes it all or nothing.
                new TransactionTemplate(transactionManager)
                        .executeWithoutResult(status -> removeStoredRows(fileId));
            }
        } catch (RuntimeException cleanupFailure) {
            // exceptionTrace, like the upload pages: a persistence failure's nested causes can carry row content.
            logger.warn("Could not clean up the rows of lab upload {}: {}", fileId, LogSafe.exceptionTrace(cleanupFailure));
            if (TransactionSynchronizationManager.isActualTransactionActive() && !markEnclosingTransactionRollbackOnly()) {
                throw cleanupFailure;
            }
        }
    }

    /**
     * Makes the calling thread's Spring transaction unable to commit, without throwing.
     *
     * <p>Joins the transaction as a participant and marks that participant rollback-only, which is what a
     * failing participating {@code @Transactional} method does: the transaction manager then marks the
     * transaction itself, and a participant's completion neither commits nor rolls anything back.</p>
     *
     * @return {@code true} if the transaction was marked; {@code false} if it could not be, so the caller
     *         must propagate its failure instead
     */
    private boolean markEnclosingTransactionRollbackOnly() {
        try {
            joinEnclosingTransaction().executeWithoutResult(TransactionStatus::setRollbackOnly);
            return true;
        } catch (RuntimeException unmarkable) {
            logger.warn("Could not mark the transaction rollback-only: {}", LogSafe.exceptionTrace(unmarkable));
            return false;
        }
    }

    /**
     * Reports whether the calling thread's Spring transaction exists and can no longer commit.
     *
     * <p>Asks the transaction manager, as a participant, whether the transaction is rollback-only: the
     * same question it asks at commit, so it sees Hibernate's own mark after a failed insert as well as
     * one left by a failing transactional DAO. A manager configured to fail early answers by throwing
     * {@code UnexpectedRollbackException} when the probe completes, which also means rollback-only. Never
     * throws: if the state cannot be read, the transaction is treated as usable and {@link #clean(int)}
     * attempts the cleanup.</p>
     */
    private boolean isEnclosingTransactionRollbackOnly() {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(joinEnclosingTransaction().execute(TransactionStatus::isRollbackOnly));
        } catch (UnexpectedRollbackException alreadyRollbackOnly) {
            // A manager set to fail early on global rollback-only reports it this way when the probe completes.
            return true;
        } catch (RuntimeException unreadable) {
            logger.debug("Could not read the transaction's rollback state: {}", LogSafe.exceptionTrace(unreadable));
            return false;
        }
    }

    /** A template that only joins the calling thread's transaction; it throws if there is none to join. */
    private TransactionTemplate joinEnclosingTransaction() {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_MANDATORY);
        return template;
    }

    private void removeStoredRows(int fileId) {

        List<Hl7TextMessage> results = hl7TextMessageDao.findByFileUploadCheckId(fileId);


        for (Hl7TextMessage result : results) {
            int lab_id = result.getId();

            Hl7TextInfo hti = hl7TextInfoDao.findLabId(lab_id);
            if (hti != null) {
                RecycleBin rb = new RecycleBin();
                rb.setProviderNo("0");
                rb.setUpdateDateTime(new Date());
                rb.setTableName("hl7TextInfo");
                rb.setKeyword(String.valueOf(lab_id));
                rb.setTableContent("<id>" + hti.getId() + "</id>" + "<lab_no>" + lab_id + "</lab_no>" + "<sex>" + hti.getSex() + "</sex>" + "<health_no>" + hti.getHealthNumber() + "</health_no>" + "<result_status>"
                        + hti.getResultStatus() + "</result_status>" + "<final_result_count>" + hti.getFinalResultCount() + "</final_result_count>" + "<obr_date>" + hti.getObrDate() + "</obr_date>" + "<priority>" + hti.getPriority() + "</priority>" + "<requesting_client>" + hti.getRequestingProvider() + "</requesting_client>" + "<discipline>" + hti.getDiscipline() + "</discipline>"
                        + "<last_name>" + hti.getLastName() + "</last_name>" + "<first_name>" + hti.getFirstName() + "</first_name>" + "<report_status>" + hti.getReportStatus() + "</report_status>" + "<accessionNum>" + hti.getAccessionNumber() + "</accessionNum>'");
                recycleBinDao.persist(rb);

                hl7TextInfoDao.remove(hl7TextInfoDao.findLabId(lab_id).getId());
            }


            Hl7TextMessage htm = hl7TextMessageDao.find(lab_id);
            if (htm != null) {
                RecycleBin rb = new RecycleBin();
                rb.setProviderNo("0");
                rb.setUpdateDateTime(new Date());
                rb.setTableName("hl7TextMessage");
                rb.setKeyword(String.valueOf(lab_id));
                rb.setTableContent("<lab_id>" + htm.getId() + "</lab_id>" + "<message>" + htm.getBase64EncodedeMessage() + "</message>" + "<type>" + htm.getType() + "</type>" + "<fileUploadCheck_id>" + htm.getFileUploadCheckId() + "</fileUploadCheck_id>");
                recycleBinDao.persist(rb);

                hl7TextMessageDao.remove(lab_id);
            }


            for (ProviderLabRoutingModel plr : providerLabRoutingDao.findByLabNoIncludingPotentialDuplicates(lab_id)) {
                RecycleBin rb = new RecycleBin();
                rb.setProviderNo("0");
                rb.setUpdateDateTime(new Date());
                rb.setTableName("providerLabRouting");
                rb.setKeyword(String.valueOf(lab_id));
                rb.setTableContent("<provider_no>" + plr.getProviderNo() + "</provider_no>" + "<lab_no>" + plr.getLabNo() + "</lab_no>" + "<status>" + plr.getStatus() + "</status>" + "<comment>" + plr.getComment()
                        + "</comment>" + "<timestamp>" + plr.getTimestamp() + "</timestamp>" + "<lab_type>" + plr.getLabType() + "</lab_type>" + "<id>" + plr.getId() + "</id>");
                recycleBinDao.persist(rb);

                providerLabRoutingDao.remove(plr.getId());
            }

            PatientLabRouting lr = patientLabRoutingDao.findByLabNo(lab_id);
            if (lr != null) {
                RecycleBin rb = new RecycleBin();
                rb.setProviderNo("0");
                rb.setUpdateDateTime(new Date());
                rb.setTableName("patientLabRouting");
                rb.setKeyword(String.valueOf(lab_id));
                rb.setTableContent("<demographic_no>" + lr.getDemographicNo() + "</demographic_no>" + "<lab_no>" + lr.getLabNo() + "</lab_no>" + "<lab_type>" + lr.getLabType() + "</lab_type>" + "<id>" + lr.getId() + "</id>");
                recycleBinDao.persist(rb);

                patientLabRoutingDao.remove(lr.getId());
            }

            List<MeasurementsExt> measurementExts = measurementsExtDao.findByKeyValue("lab_no", String.valueOf(lab_id));
            for (MeasurementsExt me : measurementExts) {
                Measurement m = measurementDao.find(me.getMeasurementId());
                if (m != null) {
                    RecycleBin rb = new RecycleBin();
                    rb.setProviderNo("0");
                    rb.setUpdateDateTime(new Date());
                    rb.setTableName("measurements");
                    rb.setKeyword(String.valueOf(me.getMeasurementId()));
                    rb.setTableContent("<id>" + m.getId() + "</id>" + "<type>" + m.getType() + "</type>" + "<demographicNo>" + m.getDemographicId() + "</demographicNo>" + "<providerNo>" + m.getProviderNo() + "</providerNo>" + "<dataField>"
                            + m.getDataField() + "</dataField>" + "<measuringInstruction>" + m.getMeasuringInstruction() + "</measuringInstruction>" + "<comments>" + m.getComments() + "</comments>" + "<dateObserved>" + m.getDateObserved() + "</dateObserved>" + "<dateEntered>" + m.getCreateDate() + "</dateEntered>");
                    recycleBinDao.persist(rb);

                    measurementDao.remove(m.getId());
                }

                List<MeasurementsExt> mes = measurementsExtDao.getMeasurementsExtByMeasurementId(me.getMeasurementId());
                for (MeasurementsExt me1 : mes) {
                    RecycleBin rb = new RecycleBin();
                    rb.setProviderNo("0");
                    rb.setUpdateDateTime(new Date());
                    rb.setTableName("measurementsExt");
                    rb.setKeyword(String.valueOf(me.getMeasurementId()));
                    rb.setTableContent("<id>" + me1.getId() + "</id>" + "<measurement_id>" + me1.getMeasurementId() + "</measurement_id>" + "<keyval>" + me1.getKeyVal() + "</keyval>" + "<val>" + me1.getVal() + "</val>");
                    recycleBinDao.persist(rb);

                    measurementsExtDao.remove(me1.getId());
                }

            }


        }


        FileUploadCheck fuc = fileUploadCheckDao.find(fileId);
        if (fuc != null) {
            RecycleBin rb = new RecycleBin();
            rb.setProviderNo("0");
            rb.setUpdateDateTime(new Date());
            rb.setTableName("fileUploadCheck");
            rb.setKeyword(String.valueOf(fileId));
            rb.setTableContent("<id>" + fuc.getId() + "</id>" + "<provider_no>" + fuc.getProviderNo() + "</provider_no>" + "<filename>" + fuc.getFilename() + "</filename>" + "<md5sum>" + fuc.getMd5sum() + "</md5sum>" + "<datetime>" + fuc.getDateTime() + "</datetime>");
            recycleBinDao.persist(rb);

            fileUploadCheckDao.remove(fuc.getId());
        }
    }

    /**
     * Merge lab label arrays into one array.
     * String arrays are delineated with a pipe |
     */
    public static String mergeLabLabels(List<Hl7TextInfo> currentLabs, String incoming) {
        LinkedHashSet<String> merged = labelTokens(incoming);
        if (currentLabs != null) {
            for (Hl7TextInfo matchingLab : currentLabs) {
                LinkedHashSet<String> previous = labelTokens(matchingLab.getLabel());
                // Compare whole panel/manual label tokens, never substrings (ALT is not SALT).
                // Preserve the existing ordering: carried labels precede the incoming label.
                previous.removeAll(merged);
                previous.addAll(merged);
                merged = previous;
            }
        }
        return String.join(" | ", merged);
    }

    private static LinkedHashSet<String> labelTokens(String label) {
        LinkedHashSet<String> tokens = new LinkedHashSet<>();
        for (String token : StringUtils.trimToEmpty(label).split("\\|")) {
            String trimmed = token.trim();
            if (!trimmed.isEmpty()) tokens.add(trimmed);
        }
        return tokens;
    }
}
