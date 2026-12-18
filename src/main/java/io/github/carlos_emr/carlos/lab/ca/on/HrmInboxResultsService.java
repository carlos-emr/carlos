/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.lab.ca.on;

import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.function.Supplier;

import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReport;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportAccess;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportParser;
import io.github.carlos_emr.carlos.hospitalReportManager.HrmReportDateFormatter;
import io.github.carlos_emr.carlos.hospitalReportManager.HrmVersionService;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToProvider;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.apache.commons.lang3.StringUtils;

/**
 * Clean-room HRM inbox results assembly service implementing provider/status normalization,
 * pre-load per-patient access filtering, {@code seenDocumentIds} deduplication, version grouping
 * with {@link #isNewer(HRMReport, HRMReport)}, null-HIN tolerance, and Spec-Authorized Fix
 * {@code #7307} P1 ({@code cancelledReport = true} for {@code "C"} status).
 *
 * @since 2026-12-18
 */
public class HrmInboxResultsService {

    private static final String ANY_PROVIDER = "%";
    private static final String UNASSIGNED_PROVIDER = "-1";

    private final Supplier<HRMDocumentDao> documentDaoSupplier;
    private final Supplier<HRMDocumentToProviderDao> documentToProviderDaoSupplier;
    private final Supplier<HRMDocumentToDemographicDao> documentToDemographicDaoSupplier;
    private final Supplier<DemographicManager> demographicManagerSupplier;
    private final Supplier<SecurityInfoManager> securityInfoManagerSupplier;

    public HrmInboxResultsService(
            Supplier<HRMDocumentDao> documentDaoSupplier,
            Supplier<HRMDocumentToProviderDao> documentToProviderDaoSupplier,
            Supplier<HRMDocumentToDemographicDao> documentToDemographicDaoSupplier,
            Supplier<DemographicManager> demographicManagerSupplier,
            Supplier<SecurityInfoManager> securityInfoManagerSupplier) {
        this.documentDaoSupplier = documentDaoSupplier;
        this.documentToProviderDaoSupplier = documentToProviderDaoSupplier;
        this.documentToDemographicDaoSupplier = documentToDemographicDaoSupplier;
        this.demographicManagerSupplier = demographicManagerSupplier;
        this.securityInfoManagerSupplier = securityInfoManagerSupplier;
    }

    /**
     * Queries and assembles inbox {@link LabResultData} rows for HRM documents.
     *
     * @param loggedInInfo current user session
     * @param providerNo provider filter ({@code null}/empty -&gt; {@code "%"}, {@code "0"} -&gt; {@code "-1"})
     * @param firstName optional patient first-name search
     * @param lastName optional patient last-name search
     * @param hin optional patient HIN search
     * @param demographicNumber optional explicit demographic number filter
     * @param status inbox status filter ({@code null}/{@code "N"}, {@code "A"}/{@code "F"}, or {@code ""})
     * @param newestDate optional inclusive upper date bound
     * @param oldestDate optional inclusive lower date bound
     * @param isPaged whether pagination applies
     * @param page zero-based page index
     * @param pageSize page size
     * @param signedOffSince optional lower bound on {@code signedOffTimestamp}
     * @return deduplicated, version-grouped collection of readable HRM inbox items
     */
    public Collection<LabResultData> populateInboxResults(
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
        int viewed = 2;
        int signedOff = resolveSignedOffFlag(status);

        List<Integer> demographicNumbers = null;
        HRMDocumentToProviderDao.PatientSearch patientSearch = null;
        DemographicManager demographicManager = demographicManagerSupplier.get();

        if (demographicNumber != null && !demographicNumber.trim().isEmpty()) {
            Integer parsedDemo = HRMReportAccess.number(demographicNumber);
            if (parsedDemo == null) {
                return Collections.emptyList();
            }
            demographicNumbers = List.of(parsedDemo);
        } else {
            patientSearch = HRMDocumentToProviderDao.PatientSearch.from(firstName, lastName, hin);
            if (patientSearch != null) {
                demographicManager.checkPrivilege(loggedInInfo, SecurityInfoManager.READ);
            }
        }

        List<HRMDocumentToProvider> routes = documentToProviderDaoSupplier.get().findForInbox(
                normalizedProvider, demographicNumbers, patientSearch, newestDate, oldestDate,
                viewed, signedOff, isPaged, page, pageSize, signedOffSince);
        if (routes == null || routes.isEmpty()) {
            return Collections.emptyList();
        }

        HRMDocumentDao documentDao = documentDaoSupplier.get();
        HRMDocumentToDemographicDao toDemoDao = documentToDemographicDaoSupplier.get();
        Predicate<Collection<HRMDocumentToDemographic>> listable =
                HRMReportAccess.listFilter(securityInfoManagerSupplier.get(), loggedInInfo, false);

        Set<Integer> seenDocumentIds = new HashSet<>();
        Map<HrmVersionService.ReportGroup, LabResultData> resultsByGroup = new LinkedHashMap<>();
        Map<HrmVersionService.ReportGroup, HRMReport> reportsByGroup = new HashMap<>();

        for (HRMDocumentToProvider route : routes) {
            if (route == null || route.getHrmDocumentId() == null) {
                continue;
            }
            Integer docId = route.getHrmDocumentId();
            if (!seenDocumentIds.add(docId)) {
                continue;
            }

            List<HRMDocumentToDemographic> links = toDemoDao.findByHrmDocumentId(docId);
            if (links == null) {
                links = Collections.emptyList();
            }
            // Enforce per-patient lockout BEFORE loading demographics or parsing XML.
            if (!listable.test(links)) {
                continue;
            }

            List<HRMDocument> found = documentDao.findById(docId);
            if (found == null || found.isEmpty()) {
                continue;
            }
            HRMDocument doc = found.get(0);
            if (doc == null || doc.getId() == null) {
                continue;
            }

            HRMReport report = HRMReportParser.parseReport(loggedInInfo, doc.getReportFile());
            if (report == null) {
                continue;
            }
            report.setHrmDocumentId(doc.getId());

            LabResultData row = buildLabResultData(loggedInInfo, demographicManager, doc, route, links, report);
            HrmVersionService.ReportGroup group =
                    HrmVersionService.ReportGroup.forLinks(report, links, doc.getId());

            if (resultsByGroup.containsKey(group)) {
                HRMReport existingReport = reportsByGroup.get(group);
                LabResultData existingRow = resultsByGroup.get(group);
                if (isNewer(report, existingReport)) {
                    row.getDuplicateLabIds().addAll(existingRow.getDuplicateLabIds());
                    row.getDuplicateLabIds().add(existingReport.getHrmDocumentId());
                    resultsByGroup.put(group, row);
                    reportsByGroup.put(group, report);
                } else {
                    existingRow.getDuplicateLabIds().add(doc.getId());
                }
            } else {
                resultsByGroup.put(group, row);
                reportsByGroup.put(group, report);
            }
        }

        return resultsByGroup.values();
    }

    /**
     * Populates an unlinked HRM inbox result's {@code patientName} directly from its XML report
     * when the report carries a non-blank legal name.
     *
     * @param loggedInInfo current user session
     * @param resultData inbox result row to enrich
     * @return the same {@link LabResultData} instance
     */
    public static LabResultData populateDemographicFromReport(
            LoggedInInfo loggedInInfo,
            LabResultData resultData) {
        if (resultData == null || StringUtils.isBlank(resultData.segmentID)) {
            return resultData;
        }
        Integer docId = HRMReportAccess.number(resultData.segmentID);
        if (docId == null) {
            return resultData;
        }
        HRMReport report = HRMReportParser.parseReport(loggedInInfo, docId);
        if (report != null) {
            String legalName = report.getLegalName();
            if (legalName != null && !legalName.replace(",", "").trim().isEmpty()) {
                resultData.patientName = legalName;
            }
        }
        return resultData;
    }

    /**
     * Extracts the timestamp segment ({@code parts[5]}) from a caret-delimited OntarioMD
     * {@code MessageUniqueID}.
     *
     * @param messageUniqueId caret-delimited message identifier (nullable)
     * @return segment at index 5, or {@code null} when absent
     */
    public static String getMessageDate(String messageUniqueId) {
        if (messageUniqueId == null) {
            return null;
        }
        String[] parts = messageUniqueId.split("\\^");
        return parts.length > 5 ? parts[5] : null;
    }

    /**
     * Compares two versions of an HRM report to determine whether {@code currentEntry} supersedes
     * {@code previousEntry}:
     * <ol>
     *   <li>Numeric comparison of {@link #getMessageDate(String)} when both parse as {@code long}</li>
     *   <li>Non-cancelled status over cancelled ({@code "C"})</li>
     *   <li>Higher {@code hrmDocumentId}</li>
     * </ol>
     *
     * @param currentEntry candidate replacement version
     * @param previousEntry currently selected version
     * @return {@code true} when {@code currentEntry} is newer than {@code previousEntry}
     */
    public static boolean isNewer(HRMReport currentEntry, HRMReport previousEntry) {
        if (currentEntry == null) {
            return false;
        }
        if (previousEntry == null) {
            return true;
        }

        String currentDate = getMessageDate(currentEntry.getMessageUniqueId());
        String previousDate = getMessageDate(previousEntry.getMessageUniqueId());
        if (currentDate != null && previousDate != null) {
            try {
                long currentTs = Long.parseLong(currentDate.trim());
                long previousTs = Long.parseLong(previousDate.trim());
                if (currentTs > previousTs) {
                    return true;
                }
                if (currentTs < previousTs) {
                    return false;
                }
            } catch (NumberFormatException ignored) {
                // Fall through to status and document-ID tie-breakers.
            }
        }

        boolean currentCancelled = "C".equals(currentEntry.getResultStatus());
        boolean previousCancelled = "C".equals(previousEntry.getResultStatus());
        if (!currentCancelled && previousCancelled) {
            return true;
        }
        if (currentCancelled && !previousCancelled) {
            return false;
        }

        int currentId = currentEntry.getHrmDocumentId() != null
                ? currentEntry.getHrmDocumentId() : Integer.MIN_VALUE;
        int previousId = previousEntry.getHrmDocumentId() != null
                ? previousEntry.getHrmDocumentId() : Integer.MIN_VALUE;
        return currentId > previousId;
    }

    private static LabResultData buildLabResultData(
            LoggedInInfo loggedInInfo,
            DemographicManager demographicManager,
            HRMDocument doc,
            HRMDocumentToProvider route,
            List<HRMDocumentToDemographic> links,
            HRMReport report) {
        LabResultData row = new LabResultData(LabResultData.HRM);
        row.segmentID = String.valueOf(doc.getId());

        Date primaryDate = doc.getReportDate() != null ? doc.getReportDate() : doc.getTimeReceived();
        row.setDateObj(primaryDate);
        row.dateTime = HrmReportDateFormatter.formatIsoTimestamp(primaryDate);
        row.lastUpdateDate = HrmReportDateFormatter.formatIsoTimestamp(doc.getTimeReceived());

        String statusCode = StringUtils.isNotBlank(report.getResultStatus())
                ? report.getResultStatus()
                : doc.getReportStatus();
        row.reportStatus = statusCode;
        row.resultStatus = statusCode;
        // Spec-Authorized Fix #7307 P1: cancelled HRM reports must never display as Final in the inbox.
        row.cancelledReport = "C".equalsIgnoreCase(statusCode);
        row.acknowledgedStatus = (route.getSignedOff() != null && route.getSignedOff() == 1) ? "A" : "N";
        row.discipline = report.getFirstReportClass();
        row.description = doc.getDescription();
        row.accessionNumber = report.getSendingFacilityReportNo();
        row.requestingClient = report.getSendingAuthor();
        row.priority = "";
        row.finalRes = true;

        Integer linkedDemographicNo = firstValidDemographicNo(links);
        Demographic demographic = linkedDemographicNo == null
                ? null
                : demographicManager.getDemographic(loggedInInfo, linkedDemographicNo);
        if (demographic != null) {
            row.labPatientId = String.valueOf(demographic.getDemographicNo());
            row.patientName = StringUtils.defaultString(demographic.getLastName())
                    + ", "
                    + StringUtils.defaultString(demographic.getFirstName());
            row.sex = demographic.getSex();
            // Tolerate null HIN cleanly (gap-records-hrm-inbox-null-hin).
            row.healthNumber = demographic.getHin();
            row.isMatchedToPatient = Boolean.TRUE;
        } else {
            row.labPatientId = "-1";
            row.patientName = report.getLegalName();
            row.sex = report.getGender();
            row.healthNumber = report.getHCN();
            row.isMatchedToPatient = Boolean.FALSE;
        }
        return row;
    }

    private static Integer firstValidDemographicNo(List<HRMDocumentToDemographic> links) {
        if (links == null) {
            return null;
        }
        for (HRMDocumentToDemographic link : links) {
            if (link != null && link.getDemographicNo() != null && link.getDemographicNo() > 0) {
                return link.getDemographicNo();
            }
        }
        return null;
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

    private static int resolveSignedOffFlag(String status) {
        if (status == null || "N".equals(status)) {
            return 0;
        }
        if ("A".equals(status) || "F".equals(status)) {
            return 1;
        }
        if (status.isEmpty()) {
            return 2;
        }
        return 0;
    }
}
