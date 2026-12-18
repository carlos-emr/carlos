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
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.hospitalReportManager.HrmVersionService.ReportGroup;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMCategoryDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmDocumentSubClassDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmSubClassMappingDao;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMCategory;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HrmSubClassMapping;
import io.github.carlos_emr.carlos.lab.ca.on.HRMResultsData;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.NioFileManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PDFGenerationException;
import org.apache.commons.lang3.StringUtils;

/**
 * Clean-room patient HRM document listing, single-document lookup, subclass mapping listing,
 * and PDF rendering service delegated to by {@link HRMUtil}.
 *
 * @since 2026-12-18
 */
public class HrmPatientReportListingService {

    private static final String HRM_PRIVILEGE = "_hrm";
    private static final String MISSING_HRM_PRIVILEGE_MSG = "missing required sec object (_hrm)";
    private static final String UNAVAILABLE_REPORT_LABEL = "Unavailable report";

    private final Supplier<HRMDocumentDao> documentDaoSupplier;
    private final Supplier<HRMDocumentToDemographicDao> documentToDemographicDaoSupplier;
    private final Supplier<HRMCategoryDao> categoryDaoSupplier;
    private final Supplier<HrmDocumentSubClassDao> documentSubClassDaoSupplier;
    private final Supplier<HrmSubClassMappingDao> subClassMappingDaoSupplier;
    private final Supplier<NioFileManager> nioFileManagerSupplier;
    private final Supplier<SecurityInfoManager> securityInfoManagerSupplier;

    public HrmPatientReportListingService(
            Supplier<HRMDocumentDao> documentDaoSupplier,
            Supplier<HRMDocumentToDemographicDao> documentToDemographicDaoSupplier,
            Supplier<HRMCategoryDao> categoryDaoSupplier,
            Supplier<HrmDocumentSubClassDao> documentSubClassDaoSupplier,
            Supplier<HrmSubClassMappingDao> subClassMappingDaoSupplier,
            Supplier<NioFileManager> nioFileManagerSupplier,
            Supplier<SecurityInfoManager> securityInfoManagerSupplier) {
        this.documentDaoSupplier = documentDaoSupplier;
        this.documentToDemographicDaoSupplier = documentToDemographicDaoSupplier;
        this.categoryDaoSupplier = categoryDaoSupplier;
        this.documentSubClassDaoSupplier = documentSubClassDaoSupplier;
        this.subClassMappingDaoSupplier = subClassMappingDaoSupplier;
        this.nioFileManagerSupplier = nioFileManagerSupplier;
        this.securityInfoManagerSupplier = securityInfoManagerSupplier;
    }

    /**
     * Lists accessible HRM documents for a patient chart with optional version grouping and sorting.
     *
     * @param loggedInInfo current session
     * @param sortBy sort key ({@code report_name}, {@code report_date}, {@code time_received}, {@code category})
     * @param sortAsc ascending order when {@code true}, descending when {@code false}
     * @param demographicNo target patient demographic number
     * @param filterDuplicates collapse versions by {@link ReportGroup} when {@code true}
     * @return sorted list of chart display maps
     */
    public ArrayList<HashMap<String, ? extends Object>> listHrmDocuments(
            LoggedInInfo loggedInInfo,
            String sortBy,
            boolean sortAsc,
            String demographicNo,
            boolean filterDuplicates) {
        ArrayList<HashMap<String, ? extends Object>> results = new ArrayList<>();
        if (!CarlosProperties.getInstance().isOntarioBillingRegion()) {
            return results;
        }

        SecurityInfoManager security = securityInfoManagerSupplier.get();
        if (!security.hasPrivilege(loggedInInfo, HRM_PRIVILEGE, SecurityInfoManager.READ, null)) {
            LogAction.addLog(loggedInInfo, "UNAUTHORIZED", LogConst.CON_HRM, null, demographicNo, null);
            return results;
        }

        Integer patient = HRMReportAccess.number(demographicNo);
        if (patient != null && patient > 0 && !HRMReportAccess.mayReadPatient(security, loggedInInfo, patient)) {
            LogAction.addLog(loggedInInfo, LogConst.NORIGHT, LogConst.CON_HRM, null, String.valueOf(patient), null);
            return results;
        }

        List<HRMDocumentToDemographic> links =
                documentToDemographicDaoSupplier.get().findByDemographicNo(demographicNo);
        if (links == null || links.isEmpty()) {
            return results;
        }

        Map<ReportGroup, List<HRMDocument>> previousVersions = new LinkedHashMap<>();
        Map<Integer, HRMReport> parsedReports = new HashMap<>();
        Map<ReportGroup, HRMDocument> displayDocs = selectDocumentsToDisplay(
                security, loggedInInfo, patient, links, filterDuplicates, previousVersions, parsedReports);

        Locale locale = loggedInInfo != null && loggedInInfo.getLocale() != null
                ? loggedInInfo.getLocale()
                : Locale.ENGLISH;

        for (Map.Entry<ReportGroup, HRMDocument> entry : displayDocs.entrySet()) {
            ReportGroup group = entry.getKey();
            HRMDocument doc = entry.getValue();
            HRMReport report = parsedReports.get(doc.getId());

            String categoryName = resolveCategoryName(doc);
            String dispSubClass = HrmDisplayNameResolver.resolveDisplaySubClass(
                    doc, report, documentSubClassDaoSupplier, subClassMappingDaoSupplier);
            String displayName = HrmDisplayNameResolver.buildDisplayName(
                    doc.getDescription(), dispSubClass, doc.getReportType(), doc.getReportStatus());

            HashMap<String, Object> row = new HashMap<>();
            row.put("id", doc.getId());
            row.put("time_received", HrmReportDateFormatter.formatIsoTimestamp(doc.getTimeReceived()));
            row.put("report_type", StringUtils.defaultString(doc.getReportType()));
            row.put("report_status", StringUtils.defaultString(doc.getReportStatus()));
            row.put("report_date", HrmReportDateFormatter.formatIsoTimestamp(doc.getReportDate()));
            row.put("category", categoryName);
            row.put("description", StringUtils.defaultString(doc.getDescription()));
            row.put("class_subclass", StringUtils.defaultString(dispSubClass));
            row.put("name", displayName);

            if (filterDuplicates) {
                List<HRMDocument> earlier = previousVersions.getOrDefault(group, Collections.emptyList());
                String duplicateIds = earlier.stream()
                        .map(HRMDocument::getId)
                        .filter(id -> id != null)
                        .map(String::valueOf)
                        .collect(Collectors.joining(","));
                row.put("duplicateLabIds", duplicateIds);
                row.put("versions", HrmVersionService.format(earlier, locale));
            }
            results.add(row);
        }

        sortRows(results, sortBy, sortAsc);
        return results;
    }

    /**
     * Lists all configured facility subclass-to-category mappings from table {@code HRMSubClass}.
     *
     * @return list of mapping display maps
     */
    public ArrayList<HashMap<String, ? extends Object>> listMappings() {
        ArrayList<HashMap<String, ? extends Object>> rows = new ArrayList<>();
        List<HrmSubClassMapping> mappings = subClassMappingDaoSupplier.get().findAll();
        if (mappings == null) {
            return rows;
        }
        for (HrmSubClassMapping mapping : mappings) {
            if (mapping == null) {
                continue;
            }
            HashMap<String, Object> row = new HashMap<>();
            row.put("id", mapping.getSendingFacilityId());
            row.put("sub_class", mapping.getSubClassName());
            row.put("class", mapping.getClassName());
            row.put("category", mapping.getHrmCategory());
            row.put("mnemonic", StringUtils.defaultString(mapping.getSubClassMnemonic()));
            row.put("description", StringUtils.defaultString(mapping.getSubClassDescription()));
            row.put("mappingId", mapping.getId());
            rows.add(row);
        }
        return rows;
    }

    /**
     * Loads a single HRM document with privilege, per-patient access, and display-name population.
     *
     * @param loggedInInfo current session
     * @param hrmId HRM document primary key
     * @return hydrated {@link HRMDocument} with {@code displayName} populated, or {@code null}
     */
    public HRMDocument getHrmDocumentById(LoggedInInfo loggedInInfo, Integer hrmId) {
        requireHrmReadAccess(loggedInInfo, hrmId);

        HRMDocument doc = hrmId == null ? null : documentDaoSupplier.get().find(hrmId.intValue());
        if (doc == null) {
            return null;
        }
        HRMReport report = HRMReportParser.parseReport(loggedInInfo, doc.getReportFile());
        if (report == null) {
            return null;
        }
        String dispSubClass = HrmDisplayNameResolver.resolveDisplaySubClass(
                doc, report, documentSubClassDaoSupplier, subClassMappingDaoSupplier);
        doc.setDisplayName(HrmDisplayNameResolver.buildDisplayName(
                doc.getDescription(), dispSubClass, doc.getReportType(), doc.getReportStatus()));
        return doc;
    }

    /**
     * Renders an HRM report as a temporary PDF file via {@link HRMPDFCreator}.
     *
     * @param loggedInInfo current session
     * @param hrmId HRM document primary key
     * @return path to the saved temporary PDF file
     * @throws PDFGenerationException if PDF conversion or temporary file persistence fails
     */
    public Path renderHrm(LoggedInInfo loggedInInfo, Integer hrmId) throws PDFGenerationException {
        requireHrmReadAccess(loggedInInfo, hrmId);

        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            HRMPDFCreator creator = new HRMPDFCreator(output, hrmId, loggedInInfo);
            creator.printPdf();
            return nioFileManagerSupplier.get().saveTempFile("HRM_" + hrmId + "_", output);
        } catch (IOException | PDFGenerationException e) {
            String displayName = resolveErrorDisplayName(loggedInInfo, hrmId);
            throw new PDFGenerationException(
                    "Error Details: HRM [" + displayName + "] could not be converted into a PDF", e);
        }
    }

    private void requireHrmReadAccess(LoggedInInfo loggedInInfo, Integer hrmId) {
        SecurityInfoManager security = securityInfoManagerSupplier.get();
        if (!security.hasPrivilege(loggedInInfo, HRM_PRIVILEGE, SecurityInfoManager.READ, null)) {
            throw new SecurityException(MISSING_HRM_PRIVILEGE_MSG);
        }
        HRMReportAccess.requireReport(security, documentToDemographicDaoSupplier.get(), loggedInInfo, hrmId);
    }

    private Map<ReportGroup, HRMDocument> selectDocumentsToDisplay(
            SecurityInfoManager security,
            LoggedInInfo user,
            Integer patient,
            List<HRMDocumentToDemographic> links,
            boolean groupVersions,
            Map<ReportGroup, List<HRMDocument>> previousVersions,
            Map<Integer, HRMReport> parsedReports) {
        HRMDocumentDao documentDao = documentDaoSupplier.get();
        HRMDocumentToDemographicDao toDemoDao = documentToDemographicDaoSupplier.get();
        Predicate<Collection<HRMDocumentToDemographic>> listable =
                HRMReportAccess.listFilter(security, user, true);

        Map<ReportGroup, HRMDocument> selected = new LinkedHashMap<>();
        for (HRMDocumentToDemographic link : links) {
            if (link == null || link.getHrmDocumentId() == null) {
                continue;
            }
            List<HRMDocument> found = documentDao.findById(link.getHrmDocumentId());
            if (found == null || found.isEmpty()) {
                continue;
            }
            HRMDocument doc = found.get(0);
            if (doc == null || doc.getId() == null) {
                continue;
            }

            Collection<HRMDocumentToDemographic> matches = resolveDocumentMatches(doc, toDemoDao, link);
            if (!listable.test(matches)) {
                continue;
            }
            if (patient != null && patient > 0 && !HrmVersionService.patientIds(matches).contains(patient)) {
                continue;
            }

            HRMReport report = HRMReportParser.parseReport(user, doc.getReportFile());
            if (report == null) {
                continue;
            }
            report.setHrmDocumentId(doc.getId());
            parsedReports.put(doc.getId(), report);

            ReportGroup group = groupVersions
                    ? ReportGroup.forLinks(report, matches, doc.getId())
                    : ReportGroup.single(doc.getId());

            if (selected.containsKey(group)) {
                HRMDocument currentDoc = selected.get(group);
                HRMReport currentReport = parsedReports.get(currentDoc.getId());
                if (HRMResultsData.isNewer(report, currentReport)) {
                    previousVersions.computeIfAbsent(group, k -> new ArrayList<>()).add(currentDoc);
                    selected.put(group, doc);
                } else {
                    previousVersions.computeIfAbsent(group, k -> new ArrayList<>()).add(doc);
                }
            } else {
                selected.put(group, doc);
            }
        }
        return selected;
    }

    private static Collection<HRMDocumentToDemographic> resolveDocumentMatches(
            HRMDocument doc,
            HRMDocumentToDemographicDao toDemoDao,
            HRMDocumentToDemographic fallbackLink) {
        List<HRMDocumentToDemographic> attached = doc.getMatchedDemographics();
        if (attached != null && !attached.isEmpty()) {
            return attached;
        }
        List<HRMDocumentToDemographic> queried = toDemoDao.findByHrmDocumentId(doc.getId());
        if (queried != null && !queried.isEmpty()) {
            return queried;
        }
        return List.of(fallbackLink);
    }

    private String resolveCategoryName(HRMDocument doc) {
        if (doc == null || doc.getHrmCategoryId() == null) {
            return "";
        }
        HRMCategoryDao categoryDao = categoryDaoSupplier.get();
        if (categoryDao == null) {
            return "";
        }
        HRMCategory category = categoryDao.find(doc.getHrmCategoryId().intValue());
        if (category == null || category.getCategoryName() == null) {
            return "";
        }
        return category.getCategoryName();
    }

    private String resolveErrorDisplayName(LoggedInInfo loggedInInfo, Integer hrmId) {
        HRMDocument doc = hrmId == null ? null : documentDaoSupplier.get().find(hrmId.intValue());
        if (doc == null) {
            return UNAVAILABLE_REPORT_LABEL;
        }
        HRMReport report = HRMReportParser.parseReport(loggedInInfo, doc.getReportFile());
        String dispSubClass = report == null
                ? ""
                : HrmDisplayNameResolver.resolveDisplaySubClass(
                        doc, report, documentSubClassDaoSupplier, subClassMappingDaoSupplier);
        String name = HrmDisplayNameResolver.buildDisplayName(
                doc.getDescription(), dispSubClass, doc.getReportType(), doc.getReportStatus());
        return StringUtils.isNotBlank(name) ? name : UNAVAILABLE_REPORT_LABEL;
    }

    private static void sortRows(
            List<HashMap<String, ? extends Object>> rows,
            String sortBy,
            boolean sortAsc) {
        String key = sortBy == null ? "" : sortBy.trim();
        Comparator<HashMap<String, ? extends Object>> comparator = switch (key) {
            case "report_name", "report_type" -> comparingString("report_type");
            case "report_date" -> comparingString("report_date").thenComparing(comparingString("time_received"));
            case "time_received" -> comparingString("time_received").thenComparing(comparingString("report_date"));
            case "category" -> comparingString("category");
            default -> comparingString("time_received").thenComparing(comparingString("report_date"));
        };
        if (!sortAsc) {
            comparator = comparator.reversed();
        }
        rows.sort(comparator);
    }

    private static Comparator<HashMap<String, ? extends Object>> comparingString(String mapKey) {
        return Comparator.comparing(
                row -> {
                    Object value = row == null ? null : row.get(mapKey);
                    return value == null ? "" : value.toString();
                },
                Comparator.naturalOrder());
    }
}
