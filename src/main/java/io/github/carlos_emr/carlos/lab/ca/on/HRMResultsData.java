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

import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReport;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportAccess;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportParser;
import io.github.carlos_emr.carlos.hospitalReportManager.HrmVersionOrdering;
import io.github.carlos_emr.carlos.hospitalReportManager.HrmVersionService;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao.PatientSearch;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToProvider;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Assembles Hospital Report Manager (HRM) {@link LabResultData} inbox rows with
 * pre-load patient-access filtering, document deduplication, cross-patient version
 * grouping, strictly transitive version-recency ordering, {@code accessionNumber = null},
 * and cancelled-report status mapping (#7307 P1 / #6928 W2B-D10-07).
 *
 * @since 2026-12-19
 */
public class HRMResultsData {

    private static final String DATE_TIME_PATTERN = "yyyy-MM-dd HH:mm:ss";
    private static final String ANY_PROVIDER = "%";
    private static final String UNASSIGNED_PROVIDER = "-1";

    /**
     * Default constructor resolving Spring collaborators lazily per call.
     */
    public HRMResultsData() {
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

        List<Integer> demographicNumbers = parseDemographicFilter(demographicNumber);
        PatientSearch patientSearch = PatientSearch.of(firstName, lastName, hin);

        DemographicManager demographicManager = SpringUtils.getBean(DemographicManager.class);
        if (demographicNumber == null && patientSearch != null) {
            demographicManager.checkPrivilege(loggedInInfo, SecurityInfoManager.READ);
        }

        HRMDocumentToProviderDao toProviderDao = SpringUtils.getBean(HRMDocumentToProviderDao.class);
        HRMDocumentToDemographicDao toDemoDao = SpringUtils.getBean(HRMDocumentToDemographicDao.class);
        HRMDocumentDao documentDao = SpringUtils.getBean(HRMDocumentDao.class);
        SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);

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
                signedOffSince);

        if (routingRows == null || routingRows.isEmpty()) {
            return Collections.emptyList();
        }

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
        if (allLinks != null) {
            for (HRMDocumentToDemographic link : allLinks) {
                if (link != null && link.getHrmDocumentId() != null) {
                    linksByDocId.computeIfAbsent(link.getHrmDocumentId(), ignored -> new ArrayList<>()).add(link);
                }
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
        if (batchDocs != null) {
            for (HRMDocument doc : batchDocs) {
                if (doc != null && doc.getId() != null) {
                    docsById.put(doc.getId(), doc);
                }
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
                continue;
            }
            List<HRMDocumentToDemographic> links = linksByDocId.getOrDefault(docId, Collections.emptyList());
            Integer firstDemoId = findFirstLinkedPatientId(links);
            if (firstDemoId != null) {
                linkedPatientIds.add(firstDemoId);
            }
            parsedEntries.add(new ParsedInboxEntry(
                    docId, uniqueRoutesByDocId.get(docId), doc, report, links, firstDemoId));
        }

        Map<Integer, Demographic> demographicsById = new java.util.HashMap<>();
        if (!linkedPatientIds.isEmpty()) {
            List<Demographic> loadedPatients =
                    demographicManager.getDemographics(loggedInInfo, new ArrayList<>(linkedPatientIds));
            if (loadedPatients != null) {
                for (Demographic patient : loadedPatients) {
                    if (patient != null && patient.getDemographicNo() != null) {
                        demographicsById.put(patient.getDemographicNo(), patient);
                    }
                }
            }
        }

        Map<HrmVersionService.ReportGroup, List<CandidateInboxEntry>> grouped = new LinkedHashMap<>();
        for (ParsedInboxEntry entry : parsedEntries) {
            Demographic linkedPatient =
                    entry.firstDemographicNo() == null ? null : demographicsById.get(entry.firstDemographicNo());
            LabResultData mappedRow = mapToLabResultData(entry.doc(), entry.route(), entry.report(), linkedPatient);
            HrmVersionService.ReportGroup group =
                    HrmVersionService.ReportGroup.forLinks(entry.report(), entry.links(), entry.docId().intValue());

            grouped.computeIfAbsent(group, ignored -> new ArrayList<>())
                    .add(new CandidateInboxEntry(entry.docId(), entry.report(), mappedRow));
        }

        List<LabResultData> finalResults = new ArrayList<>(grouped.size());
        for (List<CandidateInboxEntry> groupEntries : grouped.values()) {
            groupEntries.sort((a, b) -> HrmVersionOrdering.NEWEST_FIRST.compare(
                    HrmVersionOrdering.VersionKey.of(a.docId(), a.report()),
                    HrmVersionOrdering.VersionKey.of(b.docId(), b.report())));

            CandidateInboxEntry winner = groupEntries.get(0);
            LabResultData winnerRow = winner.row();
            for (int i = 1; i < groupEntries.size(); i++) {
                Integer earlierId = groupEntries.get(i).docId();
                if (earlierId != null && !earlierId.equals(winner.docId())) {
                    winnerRow.getDuplicateLabIds().add(earlierId);
                }
            }
            finalResults.add(winnerRow);
        }

        return finalResults;
    }

    /**
     * Populates {@code resultData.patientName} from the stored HRM XML report for an
     * unmatched inbox result row.
     *
     * @param loggedInInfo LoggedInInfo authenticated session context
     * @param resultData   LabResultData inbox row carrying numeric {@code segmentID}
     * @return LabResultData the updated {@code resultData} instance
     */
    public static LabResultData populateHrmResultWithDemographicFromReport(
            LoggedInInfo loggedInInfo, LabResultData resultData) {
        if (resultData == null || resultData.segmentID == null || resultData.segmentID.isBlank()) {
            return resultData;
        }
        int docId;
        try {
            docId = Integer.parseInt(resultData.segmentID.trim());
        } catch (NumberFormatException e) {
            return resultData;
        }
        HRMDocumentDao documentDao = SpringUtils.getBean(HRMDocumentDao.class);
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
            HRMDocument doc, HRMDocumentToProvider route, HRMReport report, Demographic patient) {
        LabResultData row = new LabResultData(LabResultData.HRM);
        row.labType = LabResultData.HRM;
        row.discipline = "HRM";
        row.segmentID = String.valueOf(doc.getId());
        // CRITICAL INVARIANT: accessionNumber MUST stay null so downstream inbox deduplicators
        // never collapse distinct patients' HRM reports across facilities.
        row.accessionNumber = null;

        Date received = doc.getTimeReceived();
        row.setDateObj(received);
        row.dateTime = received == null ? "" : new SimpleDateFormat(DATE_TIME_PATTERN).format(received);

        String normalizedStatus = normalizeStatus(report.getResultStatus(), doc.getReportStatus());
        row.reportStatus = normalizedStatus;
        row.resultStatus = normalizedStatus;
        row.finalRes = "S".equalsIgnoreCase(normalizedStatus);
        // Spec-Authorized Fix #7307 P1: cancelled HRM reports must never appear as Final.
        row.cancelledReport = "C".equalsIgnoreCase(normalizedStatus);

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
        } else {
            row.isMatchedToPatient = Boolean.FALSE;
            row.setLabPatientId("-1");
            row.patientName = report.getLegalName();
            row.sex = report.getGender();
            String reportHcn = report.getHCN();
            row.healthNumber = (reportHcn == null || reportHcn.isBlank()) ? null : reportHcn;
        }

        row.requestingClient = report.getSendingAuthor();
        row.priority = "";
        row.description = doc.getDescription() == null ? "" : doc.getDescription();
        row.label = resolveInboxLabel(doc, report);
        return row;
    }

    private static String resolveInboxLabel(HRMDocument doc, HRMReport report) {
        if (doc.getDescription() != null && !doc.getDescription().isBlank()) {
            return doc.getDescription().trim();
        }
        String subClass = report.getFirstReportSubClass();
        if (subClass != null && !subClass.isBlank()) {
            return subClass.trim();
        }
        String reportClass = report.getFirstReportClass();
        return reportClass == null ? "" : reportClass.trim();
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

    private static List<Integer> parseDemographicFilter(String demographicNumber) {
        if (demographicNumber == null || demographicNumber.isBlank()) {
            return Collections.emptyList();
        }
        try {
            return List.of(Integer.valueOf(demographicNumber.trim()));
        } catch (NumberFormatException e) {
            return Collections.emptyList();
        }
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
