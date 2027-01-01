/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.ca.on;

import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.InboxCategoryDao.DateSearchType;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.service.InboxDateSearchTypeResolver;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReport;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportAccess;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportParser;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMUtil;
import io.github.carlos_emr.carlos.hospitalReportManager.HrmVersionOrdering;
import io.github.carlos_emr.carlos.hospitalReportManager.HrmReportDate;
import io.github.carlos_emr.carlos.hospitalReportManager.HrmVersionService;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao.PatientSearch;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToProvider;
import io.github.carlos_emr.carlos.integration.hrm.service.HrmReportStatusBanner;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;
import org.apache.logging.log4j.Logger;

/**
 * Assembles Hospital Report Manager (HRM) {@link LabResultData} inbox rows with
 * pre-load patient-access filtering, document deduplication, version choice before paging,
 * strictly transitive version-recency ordering, {@code accessionNumber = null},
 * and cancelled-report status mapping (#7307 P1 / #6928 W2B-D10-07).
 *
 * @since 2026-12-19
 */
public class HRMResultsData {

    private static final Logger logger = MiscUtils.getLogger();

    private static final String DATE_TIME_PATTERN = "yyyy-MM-dd HH:mm:ss";
    private static final String ANY_PROVIDER = "%";
    private static final String UNASSIGNED_PROVIDER = "-1";

    /**
     * Spring collaborators required to load and authorize HRM inbox rows.
     *
     * @param demographicManager   DemographicManager used for patient search privilege and reads
     * @param toProviderDao        HRMDocumentToProviderDao used to query provider inbox routing
     * @param toDemoDao            HRMDocumentToDemographicDao used to load patient links
     * @param documentDao          HRMDocumentDao used to load HRM document rows
     * @param securityInfoManager  SecurityInfoManager used for patient access filtering
     * @param versionService       HrmVersionService used to determine superseded versions
     * @param dateSearchResolver   InboxDateSearchTypeResolver used to resolve date search mode
     */
    public record Collaborators(
            DemographicManager demographicManager,
            HRMDocumentToProviderDao toProviderDao,
            HRMDocumentToDemographicDao toDemoDao,
            HRMDocumentDao documentDao,
            SecurityInfoManager securityInfoManager,
            HrmVersionService versionService,
            InboxDateSearchTypeResolver dateSearchResolver) {
    }

    private final Collaborators collaborators;
    private boolean pageOccupied;

    /**
     * Creates an HRM results assembler backed by the supplied Spring collaborators.
     *
     * @param collaborators Collaborators injected DAOs, managers, and resolvers
     */
    public HRMResultsData(Collaborators collaborators) {
        this.collaborators = collaborators;
    }

    /**
     * Populates HRM inbox rows without explicit patient search filters.
     *
     * @param loggedInInfo LoggedInInfo authenticated session context
     * @param providerNo   String provider number, {@code "0"} (unassigned), or null/empty (any provider)
     * @param status       String status code ({@code "N"}, {@code "A"}, {@code "F"}, {@code ""}, or null)
     * @param newestDate   Date optional inclusive upper date bound
     * @param oldestDate   Date optional inclusive lower date bound
     * @param isPaged      boolean whether paging applies
     * @param page         Integer zero-based page number
     * @param pageSize     Integer rows per page
     * @return Collection of mapped {@link LabResultData} inbox rows
     */
    public Collection<LabResultData> populateHRMdocumentsResultsData(
            LoggedInInfo loggedInInfo,
            String providerNo,
            String status,
            Date newestDate,
            Date oldestDate,
            boolean isPaged,
            Integer page,
            Integer pageSize) {
        return populateHRMdocumentsResultsData(
                loggedInInfo, providerNo, null, null, null, null, status,
                newestDate, oldestDate, isPaged, page, pageSize, null);
    }

    /**
     * Populates HRM inbox rows with optional patient search or demographic scoping.
     *
     * @param loggedInInfo      LoggedInInfo authenticated session context
     * @param providerNo        String provider number, {@code "0"}, or null/empty
     * @param firstName         String optional patient first-name/alias filter
     * @param lastName          String optional patient last-name filter
     * @param hin               String optional patient HIN filter
     * @param demographicNumber String optional demographic ID filter
     * @param status            String status code
     * @param newestDate        Date optional upper date bound
     * @param oldestDate        Date optional lower date bound
     * @param isPaged           boolean whether paging applies
     * @param page              Integer zero-based page index
     * @param pageSize          Integer rows per page
     * @return Collection of mapped {@link LabResultData} inbox rows
     */
    public Collection<LabResultData> populateHRMdocumentsResultsData(
            LoggedInInfo loggedInInfo,
            String providerNo,
            String firstName,
            String lastName,
            String hin,
            String demographicNumber,
            String status,
            Date newestDate,
            Date oldestDate,
            boolean isPaged,
            Integer page,
            Integer pageSize) {
        return populateHRMdocumentsResultsData(
                loggedInInfo, providerNo, firstName, lastName, hin, demographicNumber, status,
                newestDate, oldestDate, isPaged, page, pageSize, null);
    }

    /**
     * Populates HRM inbox rows with full filtering, optional {@code signedOffSince} lower
     * bound, pre-load access filtering, and strictly transitive version deduplication.
     *
     * @param loggedInInfo      LoggedInInfo authenticated session context
     * @param providerNo        String provider number, {@code "0"}, or null/empty
     * @param firstName         String optional patient first-name/alias filter
     * @param lastName          String optional patient last-name filter
     * @param hin               String optional patient HIN filter
     * @param demographicNumber String optional demographic ID filter
     * @param status            String status code
     * @param newestDate        Date optional upper date bound
     * @param oldestDate        Date optional lower date bound
     * @param isPaged           boolean whether paging applies
     * @param page              Integer zero-based page index
     * @param pageSize          Integer rows per page
     * @param signedOffSince    Date optional lower bound on sign-off timestamp
     * @return Collection of mapped {@link LabResultData} inbox rows
     */
    public Collection<LabResultData> populateHRMdocumentsResultsData(
            LoggedInInfo loggedInInfo,
            String providerNo,
            String firstName,
            String lastName,
            String hin,
            String demographicNumber,
            String status,
            Date newestDate,
            Date oldestDate,
            boolean isPaged,
            Integer page,
            Integer pageSize,
            Date signedOffSince) {
        String normalizedProvider = normalizeProviderNo(providerNo);
        int viewedFilter = 2;
        int signedOffFilter = normalizeSignedOffFilter(status);

        // An empty list means all patients to findForInbox. Never widen a malformed filter.
        List<Integer> demographicNumbers = Collections.emptyList();
        if (demographicNumber != null && !demographicNumber.isBlank()) {
            try {
                demographicNumbers = List.of(Integer.valueOf(demographicNumber.trim()));
            } catch (NumberFormatException e) {
                pageOccupied = false;
                return Collections.emptyList();
            }
        }
        PatientSearch patientSearch = PatientSearch.of(firstName, lastName, hin);

        DemographicManager demographicManager = collaborators.demographicManager();
        if (demographicNumbers.isEmpty() && patientSearch != null) {
            demographicManager.checkPrivilege(loggedInInfo, SecurityInfoManager.READ);
        }

        HRMDocumentToProviderDao toProviderDao = collaborators.toProviderDao();
        HRMDocumentToDemographicDao toDemoDao = collaborators.toDemoDao();
        HRMDocumentDao documentDao = collaborators.documentDao();
        SecurityInfoManager securityInfoManager = collaborators.securityInfoManager();

        HrmVersionService.InboxVersions versions =
                inboxVersions(collaborators.versionService(), providerNo, status);
        List<HRMDocumentToProvider> routingRows = toProviderDao.findForInbox(
                normalizedProvider,
                demographicNumbers,
                patientSearch,
                newestDate,
                oldestDate,
                Integer.valueOf(viewedFilter),
                Integer.valueOf(signedOffFilter),
                isPaged,
                page,
                pageSize,
                signedOffSince,
                versions.superseded());

        pageOccupied = routingRows != null && !routingRows.isEmpty();
        if (routingRows == null || routingRows.isEmpty()) {
            return Collections.emptyList();
        }

        boolean datedByReceipt = collaborators.dateSearchResolver().resolve()
                == DateSearchType.RECEIVED_CREATED;

        // Obtain read-only access filter ONCE before iterating provider routes.
        Predicate<Collection<HRMDocumentToDemographic>> accessFilter =
                HRMReportAccess.listFilter(securityInfoManager, loggedInInfo, false);

        // Deduplicate routing rows by hrmDocumentId BEFORE loading links or parsing XML.
        Map<Integer, HRMDocumentToProvider> uniqueRoutesByDocId = new LinkedHashMap<>();
        for (HRMDocumentToProvider route : routingRows) {
            if (route == null || route.getHrmDocumentId() == null) {
                continue;
            }
            uniqueRoutesByDocId.putIfAbsent(route.getHrmDocumentId(), route);
        }

        if (uniqueRoutesByDocId.isEmpty()) {
            return Collections.emptyList();
        }

        Map<Integer, List<HRMDocumentToDemographic>> linksByDocId = new java.util.HashMap<>();
        List<HRMDocumentToDemographic> allLinks = toDemoDao.findByHrmDocumentIds(uniqueRoutesByDocId.keySet());
        // An unavailable link lookup cannot establish that a report is unassigned.
        if (allLinks == null) {
            logger.error("HRM patient links unavailable, withholding reports");
            return Collections.emptyList();
        }
        for (HRMDocumentToDemographic link : allLinks) {
            if (link != null && link.getHrmDocumentId() != null) {
                linksByDocId.computeIfAbsent(link.getHrmDocumentId(), ignored -> new ArrayList<>()).add(link);
            }
        }

        List<Integer> authorizedDocIds = new ArrayList<>();
        for (Integer docId : uniqueRoutesByDocId.keySet()) {
            List<HRMDocumentToDemographic> links = linksByDocId.getOrDefault(docId, Collections.emptyList());
            // Enforce patient-level access BEFORE document/demographic loading or XML parsing.
            if (accessFilter.test(links)) {
                authorizedDocIds.add(docId);
            }
        }
        if (authorizedDocIds.isEmpty()) {
            return Collections.emptyList();
        }

        Map<Integer, HRMDocument> docsById = new java.util.HashMap<>();
        List<HRMDocument> batchDocs = documentDao.findByIds(authorizedDocIds);
        if (batchDocs == null) {
            logger.error("HRM document lookup unavailable, withholding reports");
            return Collections.emptyList();
        }
        for (HRMDocument doc : batchDocs) {
            if (doc != null && doc.getId() != null) {
                docsById.put(doc.getId(), doc);
            }
        }

        List<ParsedInboxEntry> parsedEntries = new ArrayList<>(authorizedDocIds.size());
        java.util.LinkedHashSet<Integer> linkedPatientIds = new java.util.LinkedHashSet<>();
        for (Integer docId : authorizedDocIds) {
            HRMDocument doc = docsById.get(docId);
            if (doc == null) {
                continue;
            }
            HRMReport report = HRMReportParser.parseReport(loggedInInfo, doc.getReportFile());
            if (report == null) {
                logger.warn("HRM report {} is on file but could not be read", LogSafe.sanitize(String.valueOf(docId)));
            }
            List<HRMDocumentToDemographic> links = linksByDocId.getOrDefault(docId, Collections.emptyList());
            Integer firstDemoId = findFirstLinkedPatientId(links);
            if (firstDemoId != null) {
                linkedPatientIds.add(firstDemoId);
            }
            parsedEntries.add(new ParsedInboxEntry(
                    docId, uniqueRoutesByDocId.get(docId), doc, report, links, firstDemoId));
        }

        Map<Integer, Demographic> demographicsById = loadLinkedPatients(
                loggedInInfo, securityInfoManager, demographicManager, new ArrayList<>(linkedPatientIds));

        Map<HrmVersionService.ReportGroup, List<CandidateInboxEntry>> grouped = new LinkedHashMap<>();
        for (ParsedInboxEntry entry : parsedEntries) {
            Demographic linkedPatient =
                    entry.firstDemographicNo() == null ? null : demographicsById.get(entry.firstDemographicNo());
            LabResultData mappedRow = mapToLabResultData(
                    entry.doc(), entry.route(), entry.report(), linkedPatient, datedByReceipt, loggedInInfo.getLocale());
            if (entry.report() == null) {
                // The row stays, or nobody would learn that a report is waiting.
                mappedRow.label = HRMUtil.unreadableName(entry.doc(), mappedRow.label, loggedInInfo.getLocale());
            }
            HrmVersionService.ReportGroup group =
                    HrmVersionService.ReportGroup.forLinks(entry.report(), entry.links(), entry.doc());

            grouped.computeIfAbsent(group, ignored -> new ArrayList<>())
                    .add(new CandidateInboxEntry(entry.docId(), entry.report(), mappedRow));
        }

        List<LabResultData> finalResults = new ArrayList<>(grouped.size());
        for (List<CandidateInboxEntry> versionsOfReport : grouped.values()) {
            List<CandidateInboxEntry> groupEntries = HrmVersionOrdering.newestFirst(versionsOfReport,
                    entry -> HrmVersionOrdering.VersionKey.of(entry.docId(), entry.report()));

            CandidateInboxEntry winner = groupEntries.get(0);
            LabResultData winnerRow = winner.row();
            if (versions.cancellationUndecided().contains(winner.docId())) {
                winnerRow.label = HRMUtil.versionCancelledName(winnerRow.label, loggedInInfo.getLocale());
            }
            winnerRow.getDuplicateLabIds().addAll(versions.earlierVersionsOf(winner.docId()));
            for (int i = 1; i < groupEntries.size(); i++) {
                Integer earlierId = groupEntries.get(i).docId();
                if (earlierId != null && !earlierId.equals(winner.docId())
                        && !winnerRow.getDuplicateLabIds().contains(earlierId)) {
                    winnerRow.getDuplicateLabIds().add(earlierId);
                }
            }
            finalResults.add(winnerRow);
        }

        return finalResults;
    }

    /**
     * Counts the unsigned reports of one provider's inbox that the user may see: the rows
     * {@link #populateHRMdocumentsResultsData} lists over all pages, without reading the report files.
     *
     * @param loggedInInfo        LoggedInInfo authenticated session context
     * @param providerNo          String provider number, {@code "0"} (unassigned), or null/empty (any provider)
     * @param toDemoDao           HRMDocumentToDemographicDao patient link DAO
     * @param securityInfoManager SecurityInfoManager patient access evaluator
     * @param toProviderDao       HRMDocumentToProviderDao provider inbox routing DAO
     * @param versionService      HrmVersionService report version service
     * @return int number of reports, each counted once
     */
    public static int countUnsigned(LoggedInInfo loggedInInfo, String providerNo,
            HRMDocumentToDemographicDao toDemoDao, SecurityInfoManager securityInfoManager,
            HRMDocumentToProviderDao toProviderDao, HrmVersionService versionService) {
        Predicate<Collection<HRMDocumentToDemographic>> accessFilter =
                HRMReportAccess.listFilter(securityInfoManager, loggedInInfo, false);
        return (int) toProviderDao.findForInbox(
                        normalizeProviderNo(providerNo), List.of(), null, null, null, 2, 0, false, null, null, null,
                        inboxVersions(versionService, providerNo, "N").superseded())
                .stream()
                .map(HRMDocumentToProvider::getHrmDocumentId)
                .distinct()
                .filter(report -> accessFilter.test(toDemoDao.findByHrmDocumentId(report)))
                .count();
    }

    /**
     * Whether the page read last held any report, those the user may not see included. An empty list
     * from an occupied page is not the end of the inbox: the next page can hold reports they may see.
     *
     * @return boolean true when the last {@code populateHRMdocumentsResultsData} call found stored reports
     */
    public boolean isPageOccupied() {
        return pageOccupied;
    }

    /**
     * Chooses the report versions one inbox view offers. The sidebar counts call this too, so that they
     * agree with the rows.
     *
     * @param versions   HrmVersionService version service
     * @param providerNo String provider number, {@code "0"} (unclaimed), or null/empty (any provider)
     * @param status     String status code of the view
     * @return HrmVersionService.InboxVersions the newest versions and the earlier ones they replace
     */
    public static HrmVersionService.InboxVersions inboxVersions(
            HrmVersionService versions, String providerNo, String status) {
        return versions.inboxVersions(normalizeProviderNo(providerNo), Integer.valueOf(normalizeSignedOffFilter(status)));
    }

    /**
     * Populates {@code resultData.patientName} from the stored HRM XML report for an
     * unmatched inbox result row.
     *
     * @param loggedInInfo LoggedInInfo authenticated session context
     * @param resultData   LabResultData inbox row carrying numeric {@code segmentID}
     * @param documentDao  HRMDocumentDao used to load the HRM document row
     * @return LabResultData the updated {@code resultData} instance
     */
    public static LabResultData populateHrmResultWithDemographicFromReport(
            LoggedInInfo loggedInInfo, LabResultData resultData, HRMDocumentDao documentDao) {
        if (resultData == null || resultData.segmentID == null || resultData.segmentID.isBlank()) {
            return resultData;
        }
        int docId;
        try {
            docId = Integer.parseInt(resultData.segmentID.trim());
        } catch (NumberFormatException e) {
            return resultData;
        }
        HRMDocument doc = findDocumentById(documentDao, Integer.valueOf(docId));
        if (doc == null) {
            return resultData;
        }
        HRMReport report = HRMReportParser.parseReport(loggedInInfo, doc.getReportFile());
        if (report != null) {
            String legalName = report.getLegalName();
            if (legalName != null && !legalName.isBlank()) {
                resultData.patientName = legalName;
            }
        }
        return resultData;
    }

    private record CandidateInboxEntry(Integer docId, HRMReport report, LabResultData row) {
    }

    private record ParsedInboxEntry(
            Integer docId,
            HRMDocumentToProvider route,
            HRMDocument doc,
            HRMReport report,
            List<HRMDocumentToDemographic> links,
            Integer firstDemographicNo) {
    }

    private static LabResultData mapToLabResultData(
            HRMDocument doc, HRMDocumentToProvider route, HRMReport report, Demographic patient,
            boolean datedByReceipt, Locale locale) {
        LabResultData row = new LabResultData(LabResultData.HRM);
        row.labType = LabResultData.HRM;
        row.discipline = "HRM";
        row.segmentID = String.valueOf(doc.getId());
        // CRITICAL INVARIANT: accessionNumber MUST stay null so downstream inbox deduplicators
        // never collapse distinct patients' HRM reports across facilities.
        row.accessionNumber = null;

        // The date the inbox searches by, so that a row never seems to lie outside the dates asked for.
        // The other one stands in when it is missing: every row needs a date to sort by. The reader sees only
        // what the hospital gave, or the time of receipt when the inbox goes by that.
        Date reported = HrmReportDate.order(doc, report);
        Date searched = datedByReceipt ? doc.getTimeReceived() : reported;
        Date other = datedByReceipt ? reported : doc.getTimeReceived();
        Date order = searched == null ? other : searched;
        row.setDateObj(order);
        SimpleDateFormat dateFormat = new SimpleDateFormat(DATE_TIME_PATTERN);
        row.setDateTimeOrder(order == null ? "" : dateFormat.format(order));
        row.dateTime = datedByReceipt && searched != null
                ? row.getDateTimeOrder() : HrmReportDate.textOrUnknown(doc, report, dateFormat, locale);

        String normalizedStatus = normalizeStatus(
                report == null ? null : report.getResultStatus(), doc.getReportStatus());
        row.reportStatus = normalizedStatus;
        row.resultStatus = normalizedStatus;
        row.finalRes = "S".equalsIgnoreCase(normalizedStatus);
        // Spec-Authorized Fix #7307 P1: cancelled HRM reports must never appear as Final.
        row.cancelledReport = HrmReportStatusBanner.isCancelled(normalizedStatus);

        boolean signedOff = route.getSignedOff() != null && route.getSignedOff().intValue() == 1;
        row.acknowledgedStatus = signedOff ? "A" : "N";

        if (patient != null) {
            row.isMatchedToPatient = Boolean.TRUE;
            row.setLabPatientId(
                    patient.getDemographicNo() != null ? String.valueOf(patient.getDemographicNo()) : "-1");
            row.patientName = formatPatientName(patient);
            row.sex = patient.getSex();
            // Null-safe: preserves null when the linked patient has no HIN.
            row.healthNumber = patient.getHin();
        } else if (report == null) {
            row.isMatchedToPatient = Boolean.FALSE;
            row.setLabPatientId("-1");
            // The inbox's own placeholder; without a name the row would have no link to open.
            row.patientName = "Not, Assigned";
            row.sex = "";
        } else {
            row.isMatchedToPatient = Boolean.FALSE;
            row.setLabPatientId("-1");
            row.patientName = report.getLegalName();
            row.sex = report.getGender();
            String reportHcn = report.getHCN();
            row.healthNumber = (reportHcn == null || reportHcn.isBlank()) ? null : reportHcn;
        }

        row.requestingClient = report == null ? "" : report.getSendingAuthor();
        row.priority = "";
        row.description = doc.getDescription() == null ? "" : doc.getDescription();
        row.label = resolveInboxLabel(doc, report);
        return row;
    }

    private static String resolveInboxLabel(HRMDocument doc, HRMReport report) {
        if (doc.getDescription() != null && !doc.getDescription().isBlank()) {
            return doc.getDescription().trim();
        }
        if (report == null) {
            return doc.getReportType() == null ? "" : doc.getReportType().trim();
        }
        String subClass = report.getFirstReportSubClass();
        if (subClass != null && !subClass.isBlank()) {
            return subClass.trim();
        }
        String reportClass = report.getFirstReportClass();
        return reportClass == null ? "" : reportClass.trim();
    }

    /** Only receives patients whose entire report passed the read-only list filter. */
    private static Map<Integer, Demographic> loadLinkedPatients(LoggedInInfo user, SecurityInfoManager security,
                                                                DemographicManager manager, List<Integer> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        Map<Integer, Demographic> patients = new java.util.HashMap<>();
        // The bulk manager requires a general grant in addition to checking each patient.
        // A patient-specific grant alone is sufficient for the original single-record read.
        if (!security.hasPrivilegeReadOnly(user, "_demographic", SecurityInfoManager.READ, null)) {
            for (Integer id : ids) {
                Demographic patient = manager.getDemographic(user, id);
                if (patient != null && id.equals(patient.getDemographicNo())) {
                    patients.put(id, patient);
                }
            }
            return patients;
        }
        for (int start = 0; start < ids.size(); start += DemographicDao.MAX_SEARCH_RESULT_SIZE) {
            int end = Math.min(start + DemographicDao.MAX_SEARCH_RESULT_SIZE, ids.size());
            for (Demographic patient : manager.getDemographics(user, ids.subList(start, end))) {
                if (patient != null && patient.getDemographicNo() != null) {
                    patients.put(patient.getDemographicNo(), patient);
                }
            }
        }
        return patients;
    }

    private static Integer findFirstLinkedPatientId(List<HRMDocumentToDemographic> links) {
        if (links == null || links.isEmpty()) {
            return null;
        }
        for (HRMDocumentToDemographic link : links) {
            if (link != null && link.getDemographicNo() != null && link.getDemographicNo().intValue() > 0) {
                return link.getDemographicNo();
            }
        }
        return null;
    }

    private static HRMDocument findDocumentById(HRMDocumentDao documentDao, Integer docId) {
        HRMDocument doc = documentDao.find(docId.intValue());
        if (doc != null) {
            return doc;
        }
        List<HRMDocument> list = documentDao.findById(docId.intValue());
        return (list == null || list.isEmpty()) ? null : list.get(0);
    }

    private static String normalizeProviderNo(String providerNo) {
        if (providerNo == null || providerNo.isEmpty()) {
            return ANY_PROVIDER;
        }
        if ("0".equals(providerNo)) {
            return UNASSIGNED_PROVIDER;
        }
        return providerNo;
    }

    private static int normalizeSignedOffFilter(String status) {
        if (status == null || "N".equalsIgnoreCase(status)) {
            return 0;
        }
        if ("A".equalsIgnoreCase(status) || "F".equalsIgnoreCase(status)) {
            return 1;
        }
        return 2;
    }

    private static String normalizeStatus(String reportStatus, String docStatus) {
        if (reportStatus != null && !reportStatus.isBlank()) {
            return reportStatus.trim();
        }
        if (docStatus != null && !docStatus.isBlank()) {
            return docStatus.trim();
        }
        return "";
    }

    private static String formatPatientName(Demographic patient) {
        String last = patient.getLastName() == null ? "" : patient.getLastName().trim();
        String first = patient.getFirstName() == null ? "" : patient.getFirstName().trim();
        if (last.isEmpty()) {
            return first;
        }
        if (first.isEmpty()) {
            return last;
        }
        return last + ", " + first;
    }
}
