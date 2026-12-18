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

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;

import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReport;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportAccess;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportParser;
import io.github.carlos_emr.carlos.hospitalReportManager.HrmReportDateFormatter;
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

/**
 * Assembles inbox {@link LabResultData} items for HRM documents with pre-load patient access
 * filtering, document-ID deduplication, cross-patient version-group isolation, strictly
 * transitive recency ordering, {@code accessionNumber = null}, and {@code #7307} P1 cancelled
 * report flagging.
 *
 * @since 2026-12-18
 */
final class HrmInboxResultsService {

    private static final String ANY_PROVIDER = "%";
    private static final String UNASSIGNED_PROVIDER = "-1";
    private static final String TIMESTAMP_FORMAT = "yyyy-MM-dd HH:mm:ss";

    private record InboxCandidate(
            Integer docId,
            HRMDocument document,
            HRMReport report,
            LabResultData row,
            HrmVersionService.ReportGroup group) {
    }

    Collection<LabResultData> populateInboxResults(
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

        HRMDocumentToProviderDao toProvDao = SpringUtils.getBean(HRMDocumentToProviderDao.class);
        HRMDocumentToDemographicDao toDemoDao = SpringUtils.getBean(HRMDocumentToDemographicDao.class);
        HRMDocumentDao docDao = SpringUtils.getBean(HRMDocumentDao.class);
        DemographicManager demographicManager = SpringUtils.getBean(DemographicManager.class);
        SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);

        if (toProvDao == null || toDemoDao == null || docDao == null) {
            return Collections.emptyList();
        }

        String normalizedProvider = normalizeProvider(providerNo);
        int viewed = 2;
        int signedOff = normalizeSignedOff(status);

        List<Integer> demographicNumbers = Collections.emptyList();
        PatientSearch patientSearch = null;
        if (demographicNumber != null && !demographicNumber.isBlank()) {
            Integer parsedDemo = HRMReportAccess.number(demographicNumber);
            if (parsedDemo != null) {
                demographicNumbers = List.of(parsedDemo);
            }
        } else {
            patientSearch = PatientSearch.from(firstName, lastName, hin);
            if (patientSearch != null && demographicManager != null) {
                demographicManager.checkPrivilege(loggedInInfo, SecurityInfoManager.READ);
            }
        }

        List<HRMDocumentToProvider> routes = toProvDao.findForInbox(
                normalizedProvider,
                demographicNumbers,
                patientSearch,
                newestDate,
                oldestDate,
                viewed,
                signedOff,
                isPaged,
                page,
                pageSize,
                signedOffSince);
        if (routes == null || routes.isEmpty()) {
            return Collections.emptyList();
        }

        // Pre-load patient-level access filter ONCE before iterating routes.
        Predicate<Collection<HRMDocumentToDemographic>> listable =
                HRMReportAccess.listFilter(securityInfoManager, loggedInInfo, false);

        // Deduplicate provider routing rows by hrmDocumentId BEFORE loading links/XML.
        Map<Integer, HRMDocumentToProvider> uniqueRoutes = new LinkedHashMap<>();
        for (HRMDocumentToProvider route : routes) {
            if (route != null && route.getHrmDocumentId() != null) {
                uniqueRoutes.putIfAbsent(route.getHrmDocumentId(), route);
            }
        }

        List<InboxCandidate> candidates = new ArrayList<>(uniqueRoutes.size());
        for (Map.Entry<Integer, HRMDocumentToProvider> entry : uniqueRoutes.entrySet()) {
            Integer docId = entry.getKey();
            HRMDocumentToProvider route = entry.getValue();

            List<HRMDocumentToDemographic> links = toDemoDao.findByHrmDocumentId(docId);
            List<HRMDocumentToDemographic> safeLinks = links == null ? Collections.emptyList() : links;

            // Enforce access filter BEFORE loading demographic records or parsing XML.
            if (!listable.test(safeLinks)) {
                continue;
            }

            HRMDocument doc = loadDocument(docDao, docId);
            if (doc == null) {
                continue;
            }
            HRMReport report = HRMReportParser.parseReport(loggedInInfo, doc.getReportFile());
            if (report == null) {
                continue;
            }
            report.setHrmDocumentId(docId);
            report.setHrmParentDocumentId(doc.getParentReport());

            Demographic linkedDemo = resolveLinkedDemographic(loggedInInfo, demographicManager, safeLinks);
            LabResultData row = mapToLabResultData(doc, report, route, linkedDemo);
            HrmVersionService.ReportGroup group = HrmVersionService.ReportGroup.forLinks(report, safeLinks, docId);
            candidates.add(new InboxCandidate(docId, doc, report, row, group));
        }

        return collapseGroupsByRecency(candidates);
    }

    static LabResultData populateDemographicFromReport(LoggedInInfo loggedInInfo, LabResultData resultData) {
        if (resultData == null || resultData.segmentID == null || resultData.segmentID.isBlank()) {
            return resultData;
        }
        try {
            int docId = Integer.parseInt(resultData.segmentID.trim());
            HRMReport report = HRMReportParser.parseReport(loggedInInfo, docId);
            if (report != null) {
                String legalName = report.getLegalName();
                if (legalName != null && !legalName.replace(",", "").isBlank()) {
                    resultData.patientName = legalName;
                }
            }
        } catch (NumberFormatException ignored) {
            // Leave existing resultData untouched on non-numeric segmentID.
        }
        return resultData;
    }

    private static Collection<LabResultData> collapseGroupsByRecency(List<InboxCandidate> candidates) {
        Map<HrmVersionService.ReportGroup, List<InboxCandidate>> grouped = new LinkedHashMap<>();
        for (InboxCandidate candidate : candidates) {
            grouped.computeIfAbsent(candidate.group(), ignored -> new ArrayList<>()).add(candidate);
        }

        Comparator<InboxCandidate> byRecency = (a, b) -> HrmReportDateFormatter.NEWEST_FIRST.compare(
                new HrmReportDateFormatter.VersionCandidate(
                        a.docId(), a.report().getMessageUniqueId(), resolveStatus(a.document(), a.report())),
                new HrmReportDateFormatter.VersionCandidate(
                        b.docId(), b.report().getMessageUniqueId(), resolveStatus(b.document(), b.report())));

        List<LabResultData> winners = new ArrayList<>(grouped.size());
        for (List<InboxCandidate> groupEntries : grouped.values()) {
            groupEntries.sort(byRecency);
            InboxCandidate winner = groupEntries.get(0);
            Integer winnerId = winner.docId();
            for (InboxCandidate entry : groupEntries) {
                Integer id = entry.docId();
                if (id != null && !id.equals(winnerId)) {
                    winner.row().getDuplicateLabIds().add(id);
                }
            }
            winners.add(winner.row());
        }
        return winners;
    }

    private static LabResultData mapToLabResultData(
            HRMDocument doc,
            HRMReport report,
            HRMDocumentToProvider route,
            Demographic linkedDemo) {

        LabResultData row = new LabResultData(LabResultData.HRM);
        row.labType = LabResultData.HRM;
        row.discipline = "HRM";
        row.segmentID = String.valueOf(doc.getId());
        // CRITICAL INVARIANT: accessionNumber MUST remain null so downstream inbox deduplicators
        // never collapse distinct patients' or cross-facility HRM reports sharing sequential numbers.
        row.accessionNumber = null;

        String status = resolveStatus(doc, report);
        row.reportStatus = status;
        row.resultStatus = status;
        row.finalRes = "S".equalsIgnoreCase(status);
        row.cancelledReport = "C".equalsIgnoreCase(status);
        row.acknowledgedStatus = (route != null && Integer.valueOf(1).equals(route.getSignedOff())) ? "A" : "N";

        Date received = doc.getTimeReceived() != null ? doc.getTimeReceived() : doc.getReportDate();
        if (received != null) {
            row.dateTime = new SimpleDateFormat(TIMESTAMP_FORMAT, Locale.ROOT).format(received);
            row.setDateObj(received);
        } else {
            row.dateTime = "";
        }

        if (linkedDemo != null) {
            String last = linkedDemo.getLastName() == null ? "" : linkedDemo.getLastName().trim();
            String first = linkedDemo.getFirstName() == null ? "" : linkedDemo.getFirstName().trim();
            row.patientName = last.isEmpty() ? first : (first.isEmpty() ? last : last + ", " + first);
            row.sex = linkedDemo.getSex();
            // Null-safe HIN: preserve null when demographic has no HIN (never throw NPE).
            row.healthNumber = linkedDemo.getHin();
        } else {
            row.patientName = report.getLegalName();
            row.sex = report.getGender();
            String reportHcn = report.getHCN();
            row.healthNumber = (reportHcn == null || reportHcn.isBlank()) ? null : reportHcn;
        }

        row.requestingClient = report.getDeliveryToUserIdFormattedName();
        row.priority = "----";
        row.description = doc.getDescription() != null && !doc.getDescription().isBlank()
                ? doc.getDescription()
                : report.getFirstReportClass();
        row.label = row.description;
        return row;
    }

    private static Demographic resolveLinkedDemographic(
            LoggedInInfo loggedInInfo,
            DemographicManager demographicManager,
            List<HRMDocumentToDemographic> links) {
        if (demographicManager == null || links.isEmpty()) {
            return null;
        }
        for (HRMDocumentToDemographic link : links) {
            if (link != null && link.getDemographicNo() != null) {
                return demographicManager.getDemographic(loggedInInfo, link.getDemographicNo());
            }
        }
        return null;
    }

    private static HRMDocument loadDocument(HRMDocumentDao docDao, Integer docId) {
        HRMDocument doc = docDao.find(docId);
        if (doc != null) {
            return doc;
        }
        List<HRMDocument> byId = docDao.findById(docId);
        return (byId == null || byId.isEmpty()) ? null : byId.get(0);
    }

    private static String resolveStatus(HRMDocument doc, HRMReport report) {
        if (doc != null && doc.getReportStatus() != null && !doc.getReportStatus().isBlank()) {
            return doc.getReportStatus().trim();
        }
        if (report != null && report.getResultStatus() != null && !report.getResultStatus().isBlank()) {
            return report.getResultStatus().trim();
        }
        return "";
    }

    private static String normalizeProvider(String providerNo) {
        if (providerNo == null || providerNo.isEmpty()) {
            return ANY_PROVIDER;
        }
        if ("0".equals(providerNo)) {
            return UNASSIGNED_PROVIDER;
        }
        return providerNo;
    }

    private static int normalizeSignedOff(String status) {
        if (status == null || "N".equalsIgnoreCase(status)) {
            return 0;
        }
        if ("A".equalsIgnoreCase(status) || "F".equalsIgnoreCase(status)) {
            return 1;
        }
        if (status.isEmpty()) {
            return 2;
        }
        return 0;
    }
}
