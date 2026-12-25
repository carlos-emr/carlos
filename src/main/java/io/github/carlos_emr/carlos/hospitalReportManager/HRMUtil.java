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
package io.github.carlos_emr.carlos.hospitalReportManager;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMCategoryDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMCategory;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.NioFileManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PDFGenerationException;
import io.github.carlos_emr.carlos.utility.SpringUtils;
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
import java.util.ResourceBundle;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.apache.logging.log4j.Logger;

/**
 * Static facade for authorized Hospital Report Manager (HRM) chart listing, document
 * retrieval, and PDF rendering.
 *
 * <p>Resolves all Spring-managed DAOs and managers lazily per call (zero {@code SpringUtils}
 * lookups in class initialization) and exposes zero static constants.</p>
 *
 * @since 2026-12-19
 */
public final class HRMUtil {

    private static final String MISSING_HRM_PRIVILEGE = "missing required sec object (_hrm)";
    private static final String DATE_TIME_PATTERN = "yyyy-MM-dd HH:mm:ss";
    private static final Logger logger = MiscUtils.getLogger();

    private HRMUtil() {
    }

    /**
     * Loads a single {@link HRMDocument} after enforcing {@code _hrm} READ privilege and
     * {@link HRMReportAccess#requireReport}, populating its computed {@code displayName}.
     *
     * @param loggedInInfo LoggedInInfo authenticated session context
     * @param hrmId        Integer HRM document primary key
     * @return HRMDocument populated document, or {@code null} when absent or unparseable
     * @throws SecurityException when {@code _hrm} READ or patient access is denied
     */
    public static HRMDocument getHRMDocumentById(LoggedInInfo loggedInInfo, Integer hrmId) {
        SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", SecurityInfoManager.READ, null)) {
            throw new SecurityException(MISSING_HRM_PRIVILEGE);
        }
        HRMDocumentToDemographicDao toDemoDao = SpringUtils.getBean(HRMDocumentToDemographicDao.class);
        HRMReportAccess.requireReport(securityInfoManager, toDemoDao, loggedInInfo, hrmId);

        if (hrmId == null) {
            return null;
        }
        HRMDocumentDao documentDao = SpringUtils.getBean(HRMDocumentDao.class);
        HRMDocument doc = findDocumentById(documentDao, hrmId);
        if (doc == null) {
            return null;
        }
        HRMReport parsed = HRMReportParser.parseReport(loggedInInfo, doc.getReportFile());
        if (parsed == null) {
            return null;
        }
        HrmDisplayNameResolver.ResolvedLabels labels = HrmDisplayNameResolver.resolve(doc, parsed);
        doc.setDisplayName(labels.displayName());
        return doc;
    }

    /**
     * Lists authorized HRM documents for a patient chart, enforcing Ontario billing region,
     * {@code _hrm} READ privilege, and {@link HRMReportAccess} patient-lockout controls prior
     * to parsing XML files.
     *
     * <p>A report whose file cannot be read is left out: attachment pickers and packets print every
     * report listed here, and one that cannot be printed stops the whole packet. A page that shows
     * the reader what the chart holds uses {@link #listHRMDocumentsWithUnreadable}.</p>
     *
     * @param loggedInInfo     LoggedInInfo authenticated session context
     * @param sortBy           String sort column ({@code "report_date"}, {@code "time_received"},
     *                         {@code "report_type"}, or {@code "category"})
     * @param sortAsc          boolean {@code true} for ascending order, {@code false} for descending
     * @param demographicNo    String patient demographic ID
     * @param filterDuplicates boolean when {@code true}, groups report versions by
     *                         {@link HrmVersionService.ReportGroup} and selects the newest version
     * @return ArrayList of metadata maps conforming to the chart/eForm/consultation contract
     */
    public static ArrayList<HashMap<String, ? extends Object>> listHRMDocuments(
            LoggedInInfo loggedInInfo,
            String sortBy,
            boolean sortAsc,
            String demographicNo,
            boolean filterDuplicates) {
        return listHRMDocuments(loggedInInfo, sortBy, sortAsc, demographicNo, filterDuplicates, false);
    }

    /**
     * As {@link #listHRMDocuments} with the newest version of each report, and also every report whose file
     * is missing or damaged, so that the reader learns of it. Such a row carries {@code "unreadable"}
     * {@code true}, {@code "tooLarge"} when that is the reason, a {@code "name"} that says so, and otherwise
     * what the database holds. A row that may stand in front of a cancellation carries
     * {@code "versionCancelled"} {@code true} and a name that says so.
     *
     * @param loggedInInfo  LoggedInInfo authenticated session context
     * @param sortBy        String sort column, as in {@link #listHRMDocuments}
     * @param sortAsc       boolean {@code true} for ascending order, {@code false} for descending
     * @param demographicNo String patient demographic ID
     * @return ArrayList of metadata maps
     */
    public static ArrayList<HashMap<String, ? extends Object>> listHRMDocumentsWithUnreadable(
            LoggedInInfo loggedInInfo, String sortBy, boolean sortAsc, String demographicNo) {
        return listHRMDocuments(loggedInInfo, sortBy, sortAsc, demographicNo, true, true);
    }

    /**
     * Marks a report's name for a list when its file cannot be read, or is too large to open.
     *
     * @param document HRMDocument the report
     * @param name     String the report's name as the database holds it, may be blank
     * @param locale   Locale of the reader, {@code null} for English
     * @return String the name after a short notice in the reader's language
     */
    public static String unreadableName(HRMDocument document, String name, Locale locale) {
        return nameWithNotice(HRMReportParser.isTooLarge(document.getReportFile())
                ? "hrm.tooLarge" : "hrm.unreadable", name, locale);
    }

    /**
     * Marks a report's name for a list when another version of it is cancelled and no date tells which of
     * the two is newer.
     *
     * @param name   String the report's name, may be blank
     * @param locale Locale of the reader, {@code null} for English
     * @return String the name after a short notice in the reader's language
     */
    public static String versionCancelledName(String name, Locale locale) {
        return nameWithNotice("hrm.versionCancelled", name, locale);
    }

    private static String nameWithNotice(String noticeKey, String name, Locale locale) {
        String notice = ResourceBundle.getBundle("oscarResources", locale == null ? Locale.ENGLISH : locale)
                .getString(noticeKey);
        return ("(" + notice + ") " + nonNull(name, "")).trim();
    }

    private static ArrayList<HashMap<String, ? extends Object>> listHRMDocuments(
            LoggedInInfo loggedInInfo,
            String sortBy,
            boolean sortAsc,
            String demographicNo,
            boolean filterDuplicates,
            boolean withUnreadable) {
        ArrayList<HashMap<String, ? extends Object>> results = new ArrayList<>();
        if (!CarlosProperties.getInstance().isOntarioBillingRegion()) {
            return results;
        }

        SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", SecurityInfoManager.READ, null)) {
            LogAction.addLog(
                    loggedInInfo, LogConst.NORIGHT, LogConst.CON_HRM, "listHRMDocuments", demographicNo, "");
            return results;
        }

        Integer requestedPatient = HRMReportAccess.number(demographicNo);
        if (requestedPatient != null && requestedPatient.intValue() > 0
                && !HRMReportAccess.mayReadPatient(securityInfoManager, loggedInInfo, requestedPatient.intValue())) {
            LogAction.addLog(
                    loggedInInfo, LogConst.NORIGHT, LogConst.CON_HRM, "listHRMDocuments", demographicNo, "");
            return results;
        }

        HRMDocumentToDemographicDao toDemoDao = SpringUtils.getBean(HRMDocumentToDemographicDao.class);
        HRMDocumentDao documentDao = SpringUtils.getBean(HRMDocumentDao.class);
        HRMCategoryDao categoryDao = SpringUtils.getBean(HRMCategoryDao.class);

        List<HRMDocumentToDemographic> demographicLinks = toDemoDao.findByDemographicNo(demographicNo);
        if (demographicLinks == null || demographicLinks.isEmpty()) {
            return results;
        }

        Predicate<Collection<HRMDocumentToDemographic>> accessFilter =
                HRMReportAccess.listFilter(securityInfoManager, loggedInInfo, true);

        Map<Integer, LoadedEntry> loadedByDocId = new LinkedHashMap<>();
        for (HRMDocumentToDemographic link : demographicLinks) {
            if (link == null || link.getHrmDocumentId() == null) {
                continue;
            }
            Integer docId = link.getHrmDocumentId();
            if (loadedByDocId.containsKey(docId)) {
                continue;
            }

            List<HRMDocumentToDemographic> docLinks = toDemoDao.findByHrmDocumentId(docId);
            if (!accessFilter.test(docLinks)) {
                continue;
            }
            Set<Integer> linkedPatients = HrmVersionService.patientIds(docLinks);
            if (requestedPatient != null && requestedPatient.intValue() > 0
                    && !linkedPatients.contains(requestedPatient)) {
                continue;
            }

            HRMDocument doc = findDocumentById(documentDao, docId);
            if (doc == null) {
                continue;
            }
            HRMReport report = HRMReportParser.parseReport(loggedInInfo, doc.getReportFile());
            if (report == null) {
                logger.warn("HRM report {} is on file but could not be read", LogSafe.sanitize(String.valueOf(docId)));
                if (!withUnreadable) {
                    continue;
                }
            }

            HrmVersionService.ReportGroup group = HrmVersionService.ReportGroup.forLinks(report, docLinks, docId);
            loadedByDocId.put(docId, new LoadedEntry(docId, doc, report, group));
        }

        if (loadedByDocId.isEmpty()) {
            return results;
        }

        Locale locale = (loggedInInfo != null && loggedInInfo.getLocale() != null)
                ? loggedInInfo.getLocale()
                : Locale.ENGLISH;

        if (filterDuplicates) {
            Map<HrmVersionService.ReportGroup, List<LoadedEntry>> grouped = new LinkedHashMap<>();
            for (LoadedEntry entry : loadedByDocId.values()) {
                grouped.computeIfAbsent(entry.group(), ignored -> new ArrayList<>()).add(entry);
            }
            for (List<LoadedEntry> versionsOfReport : grouped.values()) {
                List<LoadedEntry> groupEntries = HrmVersionOrdering.newestFirst(versionsOfReport, LoadedEntry::version);

                LoadedEntry winner = groupEntries.get(0);
                List<HRMDocument> earlierGroupDocs = groupEntries.stream()
                        .skip(1)
                        .map(LoadedEntry::document)
                        .toList();
                List<HrmVersionService.Version> versions = earlierGroupDocs.isEmpty()
                        ? List.of()
                        : HrmVersionService.format(earlierGroupDocs, locale);
                String earlierVersionIds = groupEntries.stream()
                        .skip(1)
                        .map(LoadedEntry::docId)
                        .filter(id -> id != null && !id.equals(winner.docId()))
                        .map(String::valueOf)
                        .collect(Collectors.joining(","));

                HashMap<String, Object> row = buildDocumentRow(winner.document(), winner.report(), categoryDao, locale);
                row.put("versions", versions);
                row.put("duplicateLabIds", earlierVersionIds);
                boolean versionCancelled = HrmVersionOrdering.isCancellationUndecided(
                        groupEntries.stream().map(LoadedEntry::version).toList());
                row.put("versionCancelled", versionCancelled);
                if (versionCancelled) {
                    row.put("name", versionCancelledName((String) row.get("name"), locale));
                }
                results.add(row);
            }
        } else {
            for (LoadedEntry entry : loadedByDocId.values()) {
                results.add(buildDocumentRow(entry.document(), entry.report(), categoryDao, locale));
            }
        }

        sortRows(results, sortBy, sortAsc);
        return results;
    }

    /**
     * Renders an authorized HRM report to a temporary PDF file via {@link HRMPDFCreator}
     * and {@link NioFileManager#saveTempFile(String, ByteArrayOutputStream)}.
     *
     * @param loggedInInfo LoggedInInfo authenticated session context
     * @param hrmId        Integer HRM document primary key
     * @return Path temporary PDF file path
     * @throws PDFGenerationException if rendering or saving fails
     * @throws SecurityException      when {@code _hrm} READ or patient access is denied
     */
    public static Path renderHRM(LoggedInInfo loggedInInfo, Integer hrmId) throws PDFGenerationException {
        SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", SecurityInfoManager.READ, null)) {
            throw new SecurityException(MISSING_HRM_PRIVILEGE);
        }
        HRMDocumentToDemographicDao toDemoDao = SpringUtils.getBean(HRMDocumentToDemographicDao.class);
        HRMReportAccess.requireReport(securityInfoManager, toDemoDao, loggedInInfo, hrmId);

        String displayLabel = resolveRenderLabel(loggedInInfo, hrmId);
        NioFileManager nioFileManager = SpringUtils.getBean(NioFileManager.class);
        try (ByteArrayOutputStream pdfBytes = new ByteArrayOutputStream()) {
            HRMPDFCreator pdfCreator = new HRMPDFCreator(pdfBytes, hrmId, loggedInInfo);
            pdfCreator.printPdf();
            return nioFileManager.saveTempFile("temporaryPDF" + System.currentTimeMillis(), pdfBytes);
        } catch (IOException | PDFGenerationException e) {
            throw new PDFGenerationException(
                    "Unable to render HRM report (" + displayLabel + ") to PDF", e);
        }
    }

    private record LoadedEntry(
            Integer docId,
            HRMDocument document,
            HRMReport report,
            HrmVersionService.ReportGroup group) {

        HrmVersionOrdering.VersionKey version() {
            return HrmVersionOrdering.VersionKey.of(docId, report);
        }
    }

    private static HRMDocument findDocumentById(HRMDocumentDao documentDao, Integer docId) {
        HRMDocument doc = documentDao.find(docId.intValue());
        if (doc != null) {
            return doc;
        }
        List<HRMDocument> list = documentDao.findById(docId.intValue());
        return (list == null || list.isEmpty()) ? null : list.get(0);
    }

    private static HashMap<String, Object> buildDocumentRow(
            HRMDocument doc, HRMReport report, HRMCategoryDao categoryDao, Locale locale) {
        HrmDisplayNameResolver.ResolvedLabels labels = HrmDisplayNameResolver.resolve(doc, report);
        String categoryName = resolveCategoryName(doc, categoryDao);

        HashMap<String, Object> row = new HashMap<>();
        row.put("id", doc.getId());
        row.put("time_received", formatTimestamp(doc.getTimeReceived()));
        row.put("unreadable", report == null);
        row.put("tooLarge", report == null && HRMReportParser.isTooLarge(doc.getReportFile()));
        row.put("report_type", nonNull(report == null ? null : report.getFirstReportClass(), doc.getReportType()));
        row.put("report_status", nonNull(report == null ? null : report.getResultStatus(), doc.getReportStatus()));
        row.put("report_date", resolveFormattedReportDate(doc, report));
        row.put("category", categoryName);
        row.put("description", doc.getDescription() == null ? "" : doc.getDescription());
        row.put("class_subclass", labels.displaySubClass());
        row.put("name", report == null ? unreadableName(doc, labels.displayName(), locale) : labels.displayName());
        return row;
    }

    private static String resolveCategoryName(HRMDocument doc, HRMCategoryDao categoryDao) {
        Integer categoryId = doc.getHrmCategoryId();
        if (categoryId == null || categoryDao == null) {
            return "";
        }
        HRMCategory category = categoryDao.find(categoryId.intValue());
        if (category == null || category.getCategoryName() == null) {
            return "";
        }
        return category.getCategoryName();
    }

    private static String resolveFormattedReportDate(HRMDocument doc, HRMReport report) {
        if (doc.getReportDate() != null) {
            return formatTimestamp(doc.getReportDate());
        }
        return HRMReportParser.getAppropriateDateStringFromReport(report);
    }

    private static String formatTimestamp(Date date) {
        if (date == null) {
            return "";
        }
        return new SimpleDateFormat(DATE_TIME_PATTERN).format(date);
    }

    private static void sortRows(
            ArrayList<HashMap<String, ? extends Object>> rows, String sortBy, boolean sortAsc) {
        String key = switch (sortBy == null ? "" : sortBy.trim()) {
            case "time_received" -> "time_received";
            case "report_type" -> "report_type";
            case "category" -> "category";
            default -> "report_date";
        };
        Comparator<Map<String, ? extends Object>> comparator = Comparator.comparing(
                row -> {
                    Object val = row.get(key);
                    return val == null ? "" : val.toString();
                },
                String.CASE_INSENSITIVE_ORDER);
        if (!sortAsc) {
            comparator = comparator.reversed();
        }
        Collections.sort(rows, comparator);
    }

    private static String resolveRenderLabel(LoggedInInfo loggedInInfo, Integer hrmId) {
        try {
            HRMDocument doc = getHRMDocumentById(loggedInInfo, hrmId);
            if (doc != null && doc.getDisplayName() != null && !doc.getDisplayName().isBlank()) {
                return doc.getDisplayName();
            }
        } catch (RuntimeException ignored) {
            // Fall back to safe non-PHI default label.
        }
        return "Unavailable report";
    }

    private static String nonNull(String primary, String fallback) {
        if (primary != null && !primary.isBlank()) {
            return primary;
        }
        return fallback == null ? "" : fallback;
    }
}
