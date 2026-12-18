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
package io.github.carlos_emr.carlos.hospitalReportManager.actions;

import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Predicate;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReport;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportAccess;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportParser;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportPatientLink;
import io.github.carlos_emr.carlos.hospitalReportManager.HrmVersionService;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMCategoryDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentCommentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmFacilitySubClassRuleRepository;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmReportSubClassAssignmentRepository;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMCategory;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentComment;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentSubClass;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToProvider;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HrmFacilitySubClassRule;
import io.github.carlos_emr.carlos.hospitalReportManager.service.HrmProviderRoutingService;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Assembles {@link HrmReportDisplayViewModel} for {@code /hospitalReportManager/Display},
 * enforcing post-parse {@code viewed = 1} tracking, READ audit logging, category precedence
 * using Batch 3a's fresh subclass repositories, {@link HRMReportAccess#listFilter} on related
 * and child documents, versioned media extension parsing, and null-safe date/subclass handling.
 *
 * @since 2026-12-18
 */
@Service
public class HrmReportDisplayViewModelAssembler {

    private static final Set<String> IMAGE_EXTENSIONS = Set.of("gif", "jpg", "jpeg", "png");
    private static final DateTimeFormatter ISO_DATE = DateTimeFormatter.ISO_LOCAL_DATE;

    private final SecurityInfoManager securityInfoManager;
    private final HRMDocumentDao hrmDocumentDao;
    private final HRMDocumentToDemographicDao hrmDocumentToDemographicDao;
    private final HRMDocumentToProviderDao hrmDocumentToProviderDao;
    private final HRMDocumentCommentDao hrmDocumentCommentDao;
    private final HRMCategoryDao hrmCategoryDao;
    private final HrmReportSubClassAssignmentRepository subClassAssignmentRepository;
    private final HrmFacilitySubClassRuleRepository facilitySubClassRuleRepository;
    private final DemographicDao demographicDao;
    private final ProviderDao providerDao;
    private final HrmVersionService hrmVersionService;

    @Autowired
    public HrmReportDisplayViewModelAssembler(
            SecurityInfoManager securityInfoManager,
            HRMDocumentDao hrmDocumentDao,
            HRMDocumentToDemographicDao hrmDocumentToDemographicDao,
            HRMDocumentToProviderDao hrmDocumentToProviderDao,
            HRMDocumentCommentDao hrmDocumentCommentDao,
            HRMCategoryDao hrmCategoryDao,
            HrmReportSubClassAssignmentRepository subClassAssignmentRepository,
            HrmFacilitySubClassRuleRepository facilitySubClassRuleRepository,
            DemographicDao demographicDao,
            ProviderDao providerDao,
            HrmVersionService hrmVersionService) {
        this.securityInfoManager = securityInfoManager;
        this.hrmDocumentDao = hrmDocumentDao;
        this.hrmDocumentToDemographicDao = hrmDocumentToDemographicDao;
        this.hrmDocumentToProviderDao = hrmDocumentToProviderDao;
        this.hrmDocumentCommentDao = hrmDocumentCommentDao;
        this.hrmCategoryDao = hrmCategoryDao;
        this.subClassAssignmentRepository = subClassAssignmentRepository;
        this.facilitySubClassRuleRepository = facilitySubClassRuleRepository;
        this.demographicDao = demographicDao;
        this.providerDao = providerDao;
        this.hrmVersionService = hrmVersionService;
    }

    /**
     * Parses the report file, updates viewed tracking and READ audit ONLY when parsing succeeds,
     * and builds the immutable {@link HrmReportDisplayViewModel}.
     */
    public HrmReportDisplayViewModel assemble(
            LoggedInInfo loggedInInfo,
            HttpServletRequest request,
            HrmReportDisplayRequest displayRequest,
            HRMDocument document) {

        int reportId = document.getId() != null ? document.getId() : 0;
        String currentDateIso = LocalDate.now().format(ISO_DATE);

        HRMReport parsed = HRMReportParser.parseReport(loggedInInfo, document.getReportFile());
        if (parsed == null) {
            // Do NOT mark viewed = 1 when XML parsing fails.
            return HrmReportDisplayViewModel.unparseable(
                    reportId, displayRequest.inboxInline(), displayRequest.inWindow(), currentDateIso);
        }

        // Patient link selection via HRMReportPatientLink.choose(...)
        List<HRMDocumentToDemographic> demoLinks =
                hrmDocumentToDemographicDao.findByHrmDocumentId(reportId);
        HRMDocumentToDemographic chosenLink =
                HRMReportPatientLink.choose(demoLinks, displayRequest.demographicNo());

        String linkedDemoNo = "";
        String linkedDemoName = "";
        if (chosenLink != null && chosenLink.getDemographicNo() != null && chosenLink.getDemographicNo() > 0) {
            linkedDemoNo = Integer.toString(chosenLink.getDemographicNo());
            Demographic demo = demographicDao == null ? null : demographicDao.getDemographicById(chosenLink.getDemographicNo());
            if (demo != null) {
                linkedDemoName = safeStr(demo.getFormattedName());
            }
        }

        // Mark provider routing viewed = 1 ONLY AFTER parseReport succeeds.
        String curProviderNo = loggedInInfo.getLoggedInProviderNo();
        markProviderViewed(reportId, curProviderNo);

        // Audit READ access.
        String remoteAddr = request != null ? request.getRemoteAddr() : loggedInInfo.getIp();
        if (!linkedDemoNo.isEmpty()) {
            LogAction.addLog(curProviderNo, LogConst.READ, LogConst.CON_HRM,
                    Integer.toString(reportId), remoteAddr, linkedDemoNo);
        } else {
            LogAction.addLog(curProviderNo, LogConst.READ, LogConst.CON_HRM,
                    Integer.toString(reportId), remoteAddr);
        }

        // Providers & sign-off status.
        List<HRMDocumentToProvider> providerLinks = hrmDocumentToProviderDao.findByHrmDocumentId(reportId);
        List<HrmReportDisplayViewModel.AssignedProviderItem> assignedProviders = new ArrayList<>();
        List<String> unmatchedProviders = new ArrayList<>();
        boolean currentProviderSignedOff = false;
        SimpleDateFormat tsFormat = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT);
        if (providerLinks != null) {
            for (HRMDocumentToProvider link : providerLinks) {
                if (link == null) {
                    continue;
                }
                String provNo = link.getProviderNo();
                if (provNo == null || provNo.isBlank()
                        || HrmProviderRoutingService.UNCLAIMED_PROVIDER_NO.equals(provNo)) {
                    String deliveryName = safeStr(parsed.getDeliveryToUserIdFormattedName());
                    if (!deliveryName.isEmpty() && !unmatchedProviders.contains(deliveryName)) {
                        unmatchedProviders.add(deliveryName);
                    }
                    continue;
                }
                boolean signed = Integer.valueOf(1).equals(link.getSignedOff());
                if (provNo.equals(curProviderNo) && signed) {
                    currentProviderSignedOff = true;
                }
                String provName = resolveProviderName(provNo);
                String signedTs = link.getSignedOffTimestamp() != null
                        ? tsFormat.format(link.getSignedOffTimestamp()) : "";
                assignedProviders.add(new HrmReportDisplayViewModel.AssignedProviderItem(
                        link.getId(), provNo, provName, signed, signedTs));
            }
        }

        // Subclasses & accompanying subclasses (null-safe for #6928 BUG-D10-05 & #2842).
        List<HRMDocumentSubClass> docSubClasses = subClassAssignmentRepository == null
                ? List.of() : subClassAssignmentRepository.findByDocumentId(reportId);
        List<HrmReportDisplayViewModel.SubClassItem> subClassItems = new ArrayList<>();
        HRMDocumentSubClass activeSubClass = null;
        if (docSubClasses != null) {
            for (HRMDocumentSubClass sc : docSubClasses) {
                if (sc == null) {
                    continue;
                }
                if (sc.isActive() && activeSubClass == null) {
                    activeSubClass = sc;
                }
                String scDate = sc.getSubClassDateTime() != null ? tsFormat.format(sc.getSubClassDateTime()) : "";
                subClassItems.add(new HrmReportDisplayViewModel.SubClassItem(
                        sc.getId(), sc.getSubClass(), sc.getSubClassMnemonic(),
                        sc.getSubClassDescription(), scDate, sc.isActive()));
            }
        }

        List<HrmReportDisplayViewModel.AccompanyingSubClassItem> accompanyingItems =
                extractAccompanyingSubClasses(parsed);

        // Category resolution in exact precedence order:
        // (a) document.getHrmCategoryId()
        // (b) active HRMDocumentSubClass via HRMCategoryDao / Batch 3a HrmFacilitySubClassRuleRepository
        // (c) seeded "DEFAULT" category fallback
        HRMCategory resolvedCategory = resolveCategory(document, parsed, activeSubClass);
        HrmReportDisplayViewModel.CategoryItem activeCategoryItem = resolvedCategory == null
                ? null : new HrmReportDisplayViewModel.CategoryItem(
                        resolvedCategory.getId(), resolvedCategory.getCategoryName());

        List<HrmReportDisplayViewModel.CategoryItem> allCategories = new ArrayList<>();
        if (hrmCategoryDao != null) {
            List<HRMCategory> cats = hrmCategoryDao.findAll();
            if (cats != null) {
                for (HRMCategory cat : cats) {
                    if (cat != null) {
                        allCategories.add(new HrmReportDisplayViewModel.CategoryItem(
                                cat.getId(), cat.getCategoryName()));
                    }
                }
            }
        }

        // Comments.
        List<HrmReportDisplayViewModel.CommentItem> commentItems = new ArrayList<>();
        if (hrmDocumentCommentDao != null) {
            List<HRMDocumentComment> rawComments = hrmDocumentCommentDao.getCommentsForDocument(reportId);
            if (rawComments != null) {
                for (HRMDocumentComment c : rawComments) {
                    if (c == null) {
                        continue;
                    }
                    String cTime = c.getCommentTime() != null ? tsFormat.format(c.getCommentTime()) : "";
                    commentItems.add(new HrmReportDisplayViewModel.CommentItem(
                            c.getId(), resolveProviderName(c.getProviderNo()), c.getComment(), cTime));
                }
            }
        }

        // Access-filtered related and child documents (HRMReportAccess.listFilter).
        Predicate<Collection<HRMDocumentToDemographic>> accessFilter =
                HRMReportAccess.listFilter(securityInfoManager, loggedInInfo, true);
        List<HRMDocument> rawRelated = hrmDocumentDao.findAllDocumentsWithRelationship(reportId);
        List<HrmReportDisplayViewModel.RelatedReportItem> relatedItems =
                filterRelated(rawRelated, reportId, accessFilter, tsFormat);
        List<HRMDocument> rawChildren = hrmDocumentDao.getAllChildrenOf(reportId);
        List<HrmReportDisplayViewModel.RelatedReportItem> childItems =
                filterRelated(rawChildren, reportId, accessFilter, tsFormat);

        boolean notMostCurrent = isNotMostCurrentVersion(document, rawRelated, reportId);

        // Version history delegated strictly to HrmVersionService.
        Locale locale = request != null && request.getLocale() != null ? request.getLocale() : Locale.getDefault();
        HrmVersionService.History versionHistory = hrmVersionService == null
                ? new HrmVersionService.History(List.of(), false)
                : hrmVersionService.history(
                        loggedInInfo, document, parsed, displayRequest.duplicateLabIds(), locale);

        // Binary media classification (Locale.ROOT safe, supports versioned tokens like "PDF 1.4", "PDF/A").
        boolean isBinary = parsed.isBinary();
        String rawExt = safeStr(parsed.getFileExtension());
        String mediaPreviewKind = classifyMediaPreviewKind(isBinary, rawExt);

        List<String> textLines = List.of();
        if (!isBinary) {
            String text = parsed.getFirstReportTextContent();
            if (text != null) {
                String normalized = text.replace("\r\n", "\n").replace('\r', '\n');
                textLines = Arrays.asList(normalized.split("\n", -1));
            }
        }

        String reportDateStr = formatDate(document.getReportDate(), parsed.getFirstReportEventTime(), tsFormat);
        String timeReceivedStr = document.getTimeReceived() != null ? tsFormat.format(document.getTimeReceived()) : "";
        String address = joinNonBlank(", ",
                parsed.getAddressLine1(), parsed.getAddressLine2(),
                parsed.getAddressCity(), parsed.getCountrySubDivisionCode(),
                parsed.getPostalCode(), parsed.getZipCode());

        return new HrmReportDisplayViewModel(
                reportId,
                displayRequest.inboxInline(),
                displayRequest.inWindow(),
                false,
                true,
                notMostCurrent,
                isBinary,
                mediaPreviewKind,
                rawExt,
                safeStr(document.getReportHash()),
                textLines,
                reportDateStr,
                timeReceivedStr,
                safeStr(parsed.getFirstReportClass()),
                safeStr(parsed.getFirstReportSubClass()),
                safeStr(parsed.getSendingAuthor()),
                safeStr(parsed.getSendingFacilityId()),
                safeStr(parsed.getSendingFacilityReportNo()),
                safeStr(document.getSourceFacility()),
                safeStr(document.getDescription()),
                safeStr(parsed.getLegalName()),
                safeStr(parsed.getDateOfBirthAsString()),
                joinNonBlank(" ", parsed.getHCN(), parsed.getHCNVersion(), parsed.getHCNProvinceCode()),
                safeStr(parsed.getGender()),
                address,
                safeStr(parsed.getPhoneNumber()),
                linkedDemoNo,
                linkedDemoName,
                assignedProviders,
                unmatchedProviders,
                activeCategoryItem,
                allCategories,
                subClassItems,
                accompanyingItems,
                commentItems,
                relatedItems,
                childItems,
                versionHistory,
                currentProviderSignedOff,
                currentDateIso,
                HRMDocument.DESCRIPTION_MAX_LENGTH);
    }

    private void markProviderViewed(int reportId, String curProviderNo) {
        if (curProviderNo == null || curProviderNo.isBlank() || hrmDocumentToProviderDao == null) {
            return;
        }
        HRMDocumentToProvider mapping =
                hrmDocumentToProviderDao.findByHrmDocumentIdAndProviderNo(reportId, curProviderNo);
        if (mapping != null && !Integer.valueOf(1).equals(mapping.getViewed())) {
            mapping.setViewed(1);
            hrmDocumentToProviderDao.merge(mapping);
        }
    }

    private HRMCategory resolveCategory(
            HRMDocument document, HRMReport parsed, HRMDocumentSubClass activeSubClass) {
        if (hrmCategoryDao == null) {
            return null;
        }
        // (a) Explicit category ID on document.
        if (document.getHrmCategoryId() != null) {
            HRMCategory direct = hrmCategoryDao.find(document.getHrmCategoryId().intValue());
            if (direct != null) {
                return direct;
            }
        }

        // (b) Active subclass lookup via HRMCategoryDao, then Batch 3a HrmFacilitySubClassRuleRepository.
        String facilityId = parsed.getSendingFacilityId();
        String reportClass = parsed.getFirstReportClass();
        String subClass = activeSubClass != null ? activeSubClass.getSubClass() : parsed.getFirstReportSubClass();
        String mnemonic = activeSubClass != null ? activeSubClass.getSubClassMnemonic() : null;

        if (subClass != null && !subClass.isBlank()) {
            String key = (mnemonic != null && !mnemonic.isBlank()) ? subClass + ":" + mnemonic : subClass;
            HRMCategory byMnemonic = hrmCategoryDao.findBySubClassNameMnemonic(facilityId, key);
            if (byMnemonic != null) {
                return byMnemonic;
            }
            if (facilitySubClassRuleRepository != null && reportClass != null && !reportClass.isBlank()) {
                HrmFacilitySubClassRule rule = facilitySubClassRuleRepository.findApplicableRule(
                        reportClass, subClass, facilityId, mnemonic);
                if (rule != null && rule.getHrmCategory() != null) {
                    return rule.getHrmCategory();
                }
            }
        }

        // (c) Seeded "DEFAULT" category fallback.
        return hrmCategoryDao.findBySubClassNameMnemonic("DEFAULT");
    }

    private List<HrmReportDisplayViewModel.RelatedReportItem> filterRelated(
            List<HRMDocument> rawDocs,
            int currentId,
            Predicate<Collection<HRMDocumentToDemographic>> accessFilter,
            SimpleDateFormat tsFormat) {
        if (rawDocs == null || rawDocs.isEmpty()) {
            return List.of();
        }
        List<HrmReportDisplayViewModel.RelatedReportItem> visible = new ArrayList<>();
        for (HRMDocument doc : rawDocs) {
            if (doc == null || doc.getId() == null) {
                continue;
            }
            List<HRMDocumentToDemographic> links = hrmDocumentToDemographicDao.findByHrmDocumentId(doc.getId());
            if (!accessFilter.test(links)) {
                continue;
            }
            String rDate = doc.getReportDate() != null ? tsFormat.format(doc.getReportDate()) : "";
            String rTime = doc.getTimeReceived() != null ? tsFormat.format(doc.getTimeReceived()) : "";
            visible.add(new HrmReportDisplayViewModel.RelatedReportItem(
                    doc.getId(), rDate, rTime, doc.getId().equals(currentId)));
        }
        return visible;
    }

    private static boolean isNotMostCurrentVersion(
            HRMDocument document, List<HRMDocument> relatedDocs, int currentId) {
        Integer parentReport = document.getParentReport();
        if (parentReport != null && parentReport > 0 && !parentReport.equals(currentId)) {
            return true;
        }
        if (relatedDocs != null && relatedDocs.size() > 1) {
            Date currentDate = document.getReportDate();
            for (HRMDocument other : relatedDocs) {
                if (other == null || other.getId() == null || other.getId().equals(currentId)) {
                    continue;
                }
                Date otherDate = other.getReportDate();
                if (currentDate != null && otherDate != null && otherDate.after(currentDate)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static List<HrmReportDisplayViewModel.AccompanyingSubClassItem> extractAccompanyingSubClasses(
            HRMReport parsed) {
        List<List<Object>> raw = parsed.getAccompanyingSubclassList();
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        List<HrmReportDisplayViewModel.AccompanyingSubClassItem> items = new ArrayList<>(raw.size());
        for (List<Object> entry : raw) {
            if (entry == null || entry.isEmpty()) {
                continue;
            }
            String sc = elementAsString(entry, 0);
            String mnem = elementAsString(entry, 1);
            String desc = elementAsString(entry, 2);
            String dt = elementAsString(entry, 3);
            items.add(new HrmReportDisplayViewModel.AccompanyingSubClassItem(sc, mnem, desc, dt));
        }
        return items;
    }

    private static String elementAsString(List<Object> list, int index) {
        if (index >= list.size()) {
            return "";
        }
        Object val = list.get(index);
        return val == null ? "" : String.valueOf(val);
    }

    /**
     * Classifies a binary attachment's preview mode using {@link Locale#ROOT} normalization so
     * versioned extension tokens such as {@code ".pdf"}, {@code "PDF 1.4"}, {@code "PDF/A"}, or
     * {@code ".jpg"} resolve accurately without {@code IMPROPER_UNICODE} warnings.
     */
    static String classifyMediaPreviewKind(boolean isBinary, String rawExtension) {
        if (!isBinary) {
            return HrmReportDisplayViewModel.PREVIEW_DOWNLOAD;
        }
        String token = normalizeBaseExtension(rawExtension);
        if ("pdf".equals(token)) {
            return HrmReportDisplayViewModel.PREVIEW_PDF;
        }
        if (IMAGE_EXTENSIONS.contains(token)) {
            return HrmReportDisplayViewModel.PREVIEW_IMAGE;
        }
        return HrmReportDisplayViewModel.PREVIEW_DOWNLOAD;
    }

    static String normalizeBaseExtension(String rawExtension) {
        if (rawExtension == null || rawExtension.isBlank()) {
            return "";
        }
        String trimmed = rawExtension.trim().toLowerCase(Locale.ROOT);
        while (trimmed.startsWith(".")) {
            trimmed = trimmed.substring(1).trim();
        }
        int splitIdx = -1;
        for (int i = 0; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            if (!Character.isLetterOrDigit(c)) {
                splitIdx = i;
                break;
            }
        }
        return splitIdx >= 0 ? trimmed.substring(0, splitIdx) : trimmed;
    }

    private String resolveProviderName(String providerNo) {
        if (providerNo == null || providerNo.isBlank()) {
            return "";
        }
        if (providerDao != null) {
            Provider prov = providerDao.getProvider(providerNo);
            if (prov != null && prov.getFormattedName() != null && !prov.getFormattedName().isBlank()) {
                return prov.getFormattedName();
            }
        }
        return providerNo;
    }

    private static String formatDate(Date docDate, Calendar eventCal, SimpleDateFormat format) {
        if (docDate != null) {
            return format.format(docDate);
        }
        if (eventCal != null) {
            return format.format(eventCal.getTime());
        }
        return "";
    }

    private static String joinNonBlank(String sep, String... parts) {
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p != null && !p.isBlank()) {
                if (!sb.isEmpty()) {
                    sb.append(sep);
                }
                sb.append(p.trim());
            }
        }
        return sb.toString();
    }

    private static String safeStr(String value) {
        return value == null ? "" : value;
    }
}
