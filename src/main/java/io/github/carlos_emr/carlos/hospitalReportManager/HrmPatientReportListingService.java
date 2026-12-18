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
package io.github.carlos_emr.carlos.hospitalReportManager;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMCategoryDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmFacilitySubClassRuleRepository;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmReportSubClassAssignmentRepository;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMCategory;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.NioFileManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PDFGenerationException;
import io.github.carlos_emr.carlos.utility.SpringUtils;

/**
 * Coordinates authorized patient HRM report listing, display-name assembly, version grouping,
 * and PDF rendering behind the {@link HRMUtil} static facade.
 *
 * @since 2026-12-18
 */
final class HrmPatientReportListingService {

    private static final String DATE_FORMAT = "yyyy-MM-dd HH:mm:ss";

    private record ListedEntry(
            HRMDocument document,
            HRMReport report,
            HashMap<String, Object> rowMap,
            HrmVersionService.ReportGroup group) {
    }

    ArrayList<HashMap<String, ? extends Object>> listDocuments(
            LoggedInInfo loggedInInfo,
            String sortBy,
            boolean sortAsc,
            String demographicNo,
            boolean filterDuplicates) {

        ArrayList<HashMap<String, ? extends Object>> empty = new ArrayList<>();
        if (!CarlosProperties.getInstance().isOntarioBillingRegion()) {
            return empty;
        }

        SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);
        if (securityInfoManager == null
                || !securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", SecurityInfoManager.READ, null)) {
            LogAction.addLog(loggedInInfo, "UNAUTHORIZED", LogConst.CON_HRM, demographicNo, demographicNo, "missing _hrm read");
            return empty;
        }

        Integer patientId = HRMReportAccess.number(demographicNo);
        if (patientId != null && patientId > 0
                && !HRMReportAccess.mayReadPatient(securityInfoManager, loggedInInfo, patientId)) {
            LogAction.addLog(loggedInInfo, LogConst.NORIGHT, LogConst.CON_HRM, demographicNo, demographicNo, "patient access denied");
            return empty;
        }

        HRMDocumentToDemographicDao toDemoDao = SpringUtils.getBean(HRMDocumentToDemographicDao.class);
        HRMDocumentDao documentDao = SpringUtils.getBean(HRMDocumentDao.class);
        HRMCategoryDao categoryDao = SpringUtils.getBean(HRMCategoryDao.class);
        if (toDemoDao == null || documentDao == null) {
            return empty;
        }

        List<HRMDocumentToDemographic> patientLinks = toDemoDao.findByDemographicNo(demographicNo);
        if (patientLinks == null || patientLinks.isEmpty()) {
            return empty;
        }

        Predicate<Collection<HRMDocumentToDemographic>> listFilter =
                HRMReportAccess.listFilter(securityInfoManager, loggedInInfo, true);
        HrmDisplayNameResolver nameResolver = createDisplayNameResolver();
        Locale locale = loggedInInfo != null && loggedInInfo.getLocale() != null
                ? loggedInInfo.getLocale() : Locale.ENGLISH;

        List<ListedEntry> entries = new ArrayList<>();
        for (HRMDocumentToDemographic link : patientLinks) {
            if (link == null || link.getHrmDocumentId() == null) {
                continue;
            }
            Integer docId = link.getHrmDocumentId();
            HRMDocument document = loadDocument(documentDao, docId);
            if (document == null) {
                continue;
            }
            Collection<HRMDocumentToDemographic> docLinks = resolveDocumentLinks(document, toDemoDao, docId, link);
            if (!listFilter.test(docLinks)) {
                continue;
            }
            if (patientId != null && !HrmVersionService.patientIds(docLinks).contains(patientId)) {
                continue;
            }

            HRMReport report = HRMReportParser.parseReport(loggedInInfo, document.getReportFile());
            if (report == null) {
                continue;
            }
            report.setHrmDocumentId(docId);
            report.setHrmParentDocumentId(document.getParentReport());

            String categoryName = resolveCategoryName(categoryDao, document.getHrmCategoryId());
            String displaySubClass = nameResolver.resolveDisplaySubClass(document, report);
            String displayName = nameResolver.resolveDisplayName(document, displaySubClass);

            HashMap<String, Object> row = new HashMap<>();
            row.put("id", docId);
            row.put("time_received", formatDate(document.getTimeReceived()));
            row.put("report_type", safe(document.getReportType()));
            row.put("report_status", safe(document.getReportStatus()));
            row.put("report_date", formatDate(document.getReportDate()));
            row.put("category", categoryName);
            row.put("description", safe(document.getDescription()));
            row.put("class_subclass", displaySubClass);
            row.put("name", displayName);

            HrmVersionService.ReportGroup group = HrmVersionService.ReportGroup.forLinks(report, docLinks, docId);
            entries.add(new ListedEntry(document, report, row, group));
        }

        List<HashMap<String, Object>> finalRows;
        if (filterDuplicates) {
            finalRows = collapseVersionGroups(entries, locale);
        } else {
            finalRows = entries.stream().map(ListedEntry::rowMap).collect(Collectors.toCollection(ArrayList::new));
        }

        sortRows(finalRows, sortBy, sortAsc);
        return new ArrayList<>(finalRows);
    }

    HRMDocument getDocumentById(LoggedInInfo loggedInInfo, Integer hrmId) {
        SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);
        if (securityInfoManager == null
                || !securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_hrm)");
        }
        HRMDocumentToDemographicDao toDemoDao = SpringUtils.getBean(HRMDocumentToDemographicDao.class);
        if (hrmId != null && toDemoDao != null) {
            HRMReportAccess.requireReport(securityInfoManager, toDemoDao, loggedInInfo, hrmId);
        }
        HRMDocumentDao documentDao = SpringUtils.getBean(HRMDocumentDao.class);
        if (hrmId == null || documentDao == null) {
            return null;
        }
        HRMDocument document = loadDocument(documentDao, hrmId);
        if (document == null) {
            return null;
        }
        HRMReport report = HRMReportParser.parseReport(loggedInInfo, document.getReportFile());
        if (report == null) {
            return null;
        }
        HrmDisplayNameResolver nameResolver = createDisplayNameResolver();
        String subClass = nameResolver.resolveDisplaySubClass(document, report);
        document.setDisplayName(nameResolver.resolveDisplayName(document, subClass));
        return document;
    }

    Path renderToPdf(LoggedInInfo loggedInInfo, Integer hrmId) throws PDFGenerationException {
        SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);
        if (securityInfoManager == null
                || !securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_hrm)");
        }
        HRMDocumentToDemographicDao toDemoDao = SpringUtils.getBean(HRMDocumentToDemographicDao.class);
        if (hrmId != null && toDemoDao != null) {
            HRMReportAccess.requireReport(securityInfoManager, toDemoDao, loggedInInfo, hrmId);
        }
        HRMDocument document = getDocumentById(loggedInInfo, hrmId);
        String displayName = (document != null && document.getDisplayName() != null && !document.getDisplayName().isBlank())
                ? document.getDisplayName()
                : "Unavailable report";
        if (document == null) {
            throw new PDFGenerationException("Error Details: HRM [" + displayName + "] could not be converted into a PDF");
        }
        NioFileManager nioFileManager = SpringUtils.getBean(NioFileManager.class);
        try (ByteArrayOutputStream pdfOut = new ByteArrayOutputStream()) {
            new HRMPDFCreator(pdfOut, hrmId, loggedInInfo).printPdf();
            return nioFileManager.saveTempFile("HRM_" + hrmId + "_" + System.currentTimeMillis(), pdfOut);
        } catch (IOException | PDFGenerationException ex) {
            throw new PDFGenerationException(
                    "Error Details: HRM [" + displayName + "] could not be converted into a PDF", ex);
        }
    }

    private static List<HashMap<String, Object>> collapseVersionGroups(
            List<ListedEntry> entries, Locale locale) {
        Map<HrmVersionService.ReportGroup, List<ListedEntry>> grouped = new LinkedHashMap<>();
        for (ListedEntry entry : entries) {
            grouped.computeIfAbsent(entry.group(), ignored -> new ArrayList<>()).add(entry);
        }

        Comparator<ListedEntry> byRecency = (a, b) -> HrmReportDateFormatter.NEWEST_FIRST.compare(
                new HrmReportDateFormatter.VersionCandidate(
                        a.document().getId(), a.report().getMessageUniqueId(), a.document().getReportStatus()),
                new HrmReportDateFormatter.VersionCandidate(
                        b.document().getId(), b.report().getMessageUniqueId(), b.document().getReportStatus()));

        List<HashMap<String, Object>> winners = new ArrayList<>(grouped.size());
        for (List<ListedEntry> groupEntries : grouped.values()) {
            groupEntries.sort(byRecency);
            ListedEntry winner = groupEntries.get(0);
            Integer winnerId = winner.document().getId();

            List<String> olderIds = new ArrayList<>();
            List<HRMDocument> groupDocs = new ArrayList<>(groupEntries.size());
            for (ListedEntry entry : groupEntries) {
                groupDocs.add(entry.document());
                Integer id = entry.document().getId();
                if (id != null && !id.equals(winnerId)) {
                    olderIds.add(id.toString());
                }
            }
            winner.rowMap().put("duplicateLabIds", String.join(",", olderIds));
            winner.rowMap().put("versions", HrmVersionService.format(groupDocs, locale));
            winners.add(winner.rowMap());
        }
        return winners;
    }

    private static void sortRows(List<HashMap<String, Object>> rows, String sortBy, boolean sortAsc) {
        if (rows.size() <= 1 || sortBy == null || sortBy.isBlank()) {
            return;
        }
        Comparator<HashMap<String, Object>> comparator = switch (sortBy.trim()) {
            case "report_name", "report_type" -> comparingKey("report_type");
            case "report_date" -> comparingKey("report_date").thenComparing(comparingKey("time_received"));
            case "time_received" -> comparingKey("time_received").thenComparing(comparingKey("report_date"));
            case "category" -> comparingKey("category");
            default -> comparingKey(sortBy.trim());
        };
        if (!sortAsc) {
            comparator = comparator.reversed();
        }
        rows.sort(comparator);
    }

    private static Comparator<HashMap<String, Object>> comparingKey(String key) {
        return Comparator.comparing(
                map -> {
                    Object val = map.get(key);
                    return val == null ? "" : String.valueOf(val);
                },
                Comparator.naturalOrder());
    }

    private static HRMDocument loadDocument(HRMDocumentDao documentDao, Integer docId) {
        HRMDocument doc = documentDao.find(docId);
        if (doc != null) {
            return doc;
        }
        List<HRMDocument> byId = documentDao.findById(docId);
        return (byId == null || byId.isEmpty()) ? null : byId.get(0);
    }

    private static Collection<HRMDocumentToDemographic> resolveDocumentLinks(
            HRMDocument document,
            HRMDocumentToDemographicDao toDemoDao,
            Integer docId,
            HRMDocumentToDemographic fallbackLink) {
        if (document.getMatchedDemographics() != null && !document.getMatchedDemographics().isEmpty()) {
            return document.getMatchedDemographics();
        }
        List<HRMDocumentToDemographic> fromDao = toDemoDao.findByHrmDocumentId(docId);
        if (fromDao != null && !fromDao.isEmpty()) {
            return fromDao;
        }
        return fallbackLink == null ? Collections.emptyList() : Set.of(fallbackLink);
    }

    private static String resolveCategoryName(HRMCategoryDao categoryDao, Integer categoryId) {
        if (categoryId == null || categoryDao == null) {
            return "";
        }
        HRMCategory category = categoryDao.find(categoryId);
        if (category == null || category.getCategoryName() == null) {
            return "";
        }
        return category.getCategoryName();
    }

    private static HrmDisplayNameResolver createDisplayNameResolver() {
        return new HrmDisplayNameResolver(
                () -> getBeanOrNull(HrmReportSubClassAssignmentRepository.class),
                () -> getBeanOrNull(HrmFacilitySubClassRuleRepository.class));
    }

    private static <T> T getBeanOrNull(Class<T> type) {
        try {
            return SpringUtils.getBean(type);
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private static String formatDate(Date date) {
        if (date == null) {
            return "";
        }
        return new SimpleDateFormat(DATE_FORMAT, Locale.ROOT).format(date);
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }
}
