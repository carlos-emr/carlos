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
package io.github.carlos_emr.carlos.hospitalReportManager.viewmodel;

import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReport;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportPatientLink;
import io.github.carlos_emr.carlos.hospitalReportManager.HrmVersionService;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMCategoryDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentCommentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmDocumentSubClassDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmSubClassMappingDao;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMCategory;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentComment;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentSubClass;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToProvider;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HrmSubClassMapping;
import io.github.carlos_emr.carlos.hospitalReportManager.service.HrmProviderRoutingService;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Clean-room ViewModel assembler for {@code hospitalReportManager/Display} and scriptlet-free
 * {@code /WEB-INF/jsp/hospitalReportManager/displayHRMReport.jsp}.
 *
 * <p>Uses Batch 3a clean-room subclass repositories ({@link HrmDocumentSubClassDao} and
 * {@link HrmSubClassMappingDao}) exclusively and enforces null-safety for all optional dates,
 * subclasses, authors, and accompanying observations ({@code #6928 BUG-D10-05} &amp; {@code #2842}).</p>
 *
 * @since 2026-12-18
 */
public class HrmReportDisplayViewModelAssembler {

    public static final String VIEW_MODEL_ATTRIBUTE = "hrmDisplayViewModel";

    private static final Set<String> IMAGE_EXTENSIONS = Set.of(".gif", ".jpg", ".jpeg", ".png");
    private static final DateTimeFormatter ISO_DATE = DateTimeFormatter.ISO_LOCAL_DATE;

    private final HRMDocumentDao hrmDocumentDao;
    private final HRMDocumentToDemographicDao hrmDocumentToDemographicDao;
    private final HRMDocumentToProviderDao hrmDocumentToProviderDao;
    private final HrmDocumentSubClassDao hrmDocumentSubClassDao;
    private final HrmSubClassMappingDao hrmSubClassMappingDao;
    private final HRMCategoryDao hrmCategoryDao;
    private final HRMDocumentCommentDao hrmDocumentCommentDao;
    private final DemographicDao demographicDao;
    private final ProviderDao providerDao;
    private final HrmVersionService hrmVersionService;

    public HrmReportDisplayViewModelAssembler(
            HRMDocumentDao hrmDocumentDao,
            HRMDocumentToDemographicDao hrmDocumentToDemographicDao,
            HRMDocumentToProviderDao hrmDocumentToProviderDao,
            HrmDocumentSubClassDao hrmDocumentSubClassDao,
            HrmSubClassMappingDao hrmSubClassMappingDao,
            HRMCategoryDao hrmCategoryDao,
            HRMDocumentCommentDao hrmDocumentCommentDao,
            DemographicDao demographicDao,
            ProviderDao providerDao,
            HrmVersionService hrmVersionService) {
        this.hrmDocumentDao = hrmDocumentDao;
        this.hrmDocumentToDemographicDao = hrmDocumentToDemographicDao;
        this.hrmDocumentToProviderDao = hrmDocumentToProviderDao;
        this.hrmDocumentSubClassDao = hrmDocumentSubClassDao;
        this.hrmSubClassMappingDao = hrmSubClassMappingDao;
        this.hrmCategoryDao = hrmCategoryDao;
        this.hrmDocumentCommentDao = hrmDocumentCommentDao;
        this.demographicDao = demographicDao;
        this.providerDao = providerDao;
        this.hrmVersionService = hrmVersionService;
    }

    /**
     * Builds the full immutable {@link HrmReportDisplayViewModel} for an authorized, parsed HRM report.
     */
    public HrmReportDisplayViewModel assemble(
            LoggedInInfo loggedInInfo,
            HrmReportDisplayRequest displayRequest,
            HRMDocument document,
            HRMReport report,
            List<HRMDocumentToDemographic> demographicLinks,
            Locale locale) {
        int reportId = document.getId();
        String currentProviderNo = loggedInInfo == null ? "" : nullToEmpty(loggedInInfo.getLoggedInProviderNo());

        HRMDocumentToDemographic chosenLink = HRMReportPatientLink.choose(
                demographicLinks, displayRequest.demographicNo());
        String linkedDemoNo = "";
        String linkedDemoName = "";
        boolean linkedPresent = false;
        if (chosenLink != null && chosenLink.getDemographicNo() != null && chosenLink.getDemographicNo() > 0) {
            linkedDemoNo = String.valueOf(chosenLink.getDemographicNo());
            linkedPresent = true;
            Demographic demographic = demographicDao.getDemographicById(chosenLink.getDemographicNo());
            if (demographic != null) {
                linkedDemoName = nullToEmpty(demographic.getFormattedName());
            }
        }

        boolean binary = report.isBinary();
        String ext = nullToEmpty(report.getFileExtension()).trim();
        String normalizedExt = ext.toLowerCase(Locale.ROOT);
        if (!normalizedExt.isEmpty() && !normalizedExt.startsWith(".")) {
            normalizedExt = "." + normalizedExt;
        }
        boolean pdfAttachment = binary && ".pdf".equals(normalizedExt);
        boolean imageAttachment = binary && IMAGE_EXTENSIONS.contains(normalizedExt);

        List<String> textLines = List.of();
        if (!binary) {
            String rawText = report.getFirstReportTextContent();
            if (rawText != null) {
                textLines = Arrays.asList(rawText.split("\\r?\\n", -1));
            }
        }

        List<HRMDocumentSubClass> docSubClasses = safeList(hrmDocumentSubClassDao.findByHrmDocumentId(reportId));
        List<HrmReportDisplayViewModel.SubClassItem> subClassItems = new ArrayList<>(docSubClasses.size());
        HRMDocumentSubClass activeSubClass = null;
        for (HRMDocumentSubClass sub : docSubClasses) {
            if (sub == null) {
                continue;
            }
            if (sub.isActive() && activeSubClass == null) {
                activeSubClass = sub;
            }
            subClassItems.add(new HrmReportDisplayViewModel.SubClassItem(
                    sub.getId(),
                    nullToEmpty(sub.getSubClass()),
                    nullToEmpty(sub.getSubClassMnemonic()),
                    nullToEmpty(sub.getSubClassDescription()),
                    formatDateTime(sub.getSubClassDateTime()),
                    sub.isActive()));
        }

        List<HrmReportDisplayViewModel.AccompanyingSubClassItem> accompanyingItems = buildAccompanyingSubClasses(report);
        List<HrmReportDisplayViewModel.RelatedDocumentItem> relatedItems = buildRelatedDocuments(reportId);

        List<HRMDocumentToProvider> providerLinks =
                safeList(hrmDocumentToProviderDao.findByHrmDocumentIdNoSystemUser(reportId));
        List<HrmReportDisplayViewModel.AssignedProviderItem> assignedProviders = new ArrayList<>();
        boolean currentUserSignedOff = false;
        for (HRMDocumentToProvider link : providerLinks) {
            if (link == null || HrmProviderRoutingService.UNCLAIMED_PROVIDER_NO.equals(link.getProviderNo())) {
                continue;
            }
            boolean signed = Integer.valueOf(1).equals(link.getSignedOff());
            if (signed && currentProviderNo.equals(link.getProviderNo())) {
                currentUserSignedOff = true;
            }
            assignedProviders.add(new HrmReportDisplayViewModel.AssignedProviderItem(
                    link.getId(),
                    nullToEmpty(link.getProviderNo()),
                    resolveProviderName(link.getProviderNo()),
                    signed,
                    formatDateTime(link.getSignedOffTimestamp())));
        }

        List<HRMCategory> allCategories = safeList(hrmCategoryDao.findAll());
        List<HrmReportDisplayViewModel.CategoryOptionItem> categoryOptions = new ArrayList<>(allCategories.size());
        for (HRMCategory cat : allCategories) {
            if (cat != null && cat.getId() != null) {
                categoryOptions.add(new HrmReportDisplayViewModel.CategoryOptionItem(
                        cat.getId(), nullToEmpty(cat.getCategoryName())));
            }
        }
        HRMCategory resolvedCategory = resolveCategory(document, report, activeSubClass, allCategories);

        List<HRMDocumentComment> rawComments = safeList(hrmDocumentCommentDao.getCommentsForDocument(reportId));
        List<HrmReportDisplayViewModel.CommentItem> comments = new ArrayList<>(rawComments.size());
        for (HRMDocumentComment c : rawComments) {
            if (c == null) {
                continue;
            }
            comments.add(new HrmReportDisplayViewModel.CommentItem(
                    c.getId(),
                    resolveProviderName(c.getProviderNo()),
                    nullToEmpty(c.getComment()),
                    formatDateTime(c.getCommentTime()),
                    currentProviderNo.equals(c.getProviderNo())));
        }

        Locale effectiveLocale = locale == null ? Locale.CANADA : locale;
        HrmVersionService.History history = hrmVersionService.history(
                loggedInInfo, document, report, displayRequest.duplicateLabIds(), effectiveLocale);
        List<HrmVersionService.Version> versions = history == null ? List.of() : history.versions();
        boolean historyIncomplete = history != null && history.incomplete();

        String reportDateStr = document.getReportDate() != null
                ? formatDateTime(document.getReportDate())
                : (report.getFirstReportEventTime() != null
                        ? formatDateTime(report.getFirstReportEventTime().getTime())
                        : "");

        String address = formatAddress(report);

        return new HrmReportDisplayViewModel(
                false,
                false,
                String.valueOf(reportId),
                displayRequest.inboxInline(),
                displayRequest.inWindow(),
                displayRequest.listView(),
                linkedDemoNo,
                linkedDemoName,
                linkedPresent,
                ISO_DATE.format(LocalDate.now()),
                binary,
                pdfAttachment,
                imageAttachment,
                ext,
                nullToEmpty(document.getReportHash()),
                textLines,
                nullToEmpty(report.getResultStatus()),
                reportDateStr,
                formatDateTime(document.getTimeReceived()),
                nullToEmpty(report.getSendingFacilityId()),
                nullToEmpty(report.getSendingFacilityReportNo()),
                nullToEmpty(report.getDeliverToUserId()),
                nullToEmpty(report.getDeliveryToUserIdFormattedName()),
                nullToEmpty(report.getFirstReportClass()),
                nullToEmpty(report.getFirstReportSubClass()),
                nullToEmpty(report.getSendingAuthor()),
                nullToEmpty(report.getLegalName()),
                nullToEmpty(report.getDateOfBirthAsString()),
                nullToEmpty(report.getGender()),
                formatHcn(report),
                address,
                nullToEmpty(report.getPhoneNumber()),
                subClassItems,
                accompanyingItems,
                relatedItems,
                assignedProviders,
                nullToEmpty(document.getUnmatchedProviders()),
                currentUserSignedOff,
                categoryOptions,
                resolvedCategory == null ? null : resolvedCategory.getId(),
                resolvedCategory == null ? "" : nullToEmpty(resolvedCategory.getCategoryName()),
                nullToEmpty(document.getDescription()),
                HRMDocument.DESCRIPTION_MAX_LENGTH,
                comments,
                versions,
                historyIncomplete,
                document.getNumDuplicatesReceived() == null ? 0 : document.getNumDuplicatesReceived(),
                nullToEmpty(report.getMessageUniqueId()));
    }

    /**
     * Resolves category in exact precedence order:
     * (a) explicit {@code document.getHrmCategoryId()},
     * (b) active {@code HRMDocumentSubClass} mnemonic match via {@code HRMCategoryDao} then Batch 3a
     *     {@link HrmSubClassMappingDao},
     * (c) {@code "DEFAULT"} category.
     */
    private HRMCategory resolveCategory(
            HRMDocument document,
            HRMReport report,
            HRMDocumentSubClass activeSubClass,
            List<HRMCategory> allCategories) {
        if (document.getHrmCategoryId() != null) {
            HRMCategory explicit = hrmCategoryDao.find(document.getHrmCategoryId().intValue());
            if (explicit != null) {
                return explicit;
            }
        }

        if (activeSubClass != null) {
            String sendingFacility = activeSubClass.getSendingFacilityId();
            if (sendingFacility == null || sendingFacility.isBlank()) {
                sendingFacility = report.getSendingFacilityId();
            }
            String subClass = nullToEmpty(activeSubClass.getSubClass());
            String mnemonic = nullToEmpty(activeSubClass.getSubClassMnemonic());
            if (!subClass.isEmpty() || !mnemonic.isEmpty()) {
                String combined = subClass + ":" + mnemonic;
                HRMCategory byMnemonic = hrmCategoryDao.findBySubClassNameMnemonic(sendingFacility, combined);
                if (byMnemonic != null) {
                    return byMnemonic;
                }
            }
            HrmSubClassMapping mapping = hrmSubClassMappingDao.findApplicable(
                    report.getFirstReportClass(),
                    activeSubClass.getSubClass(),
                    activeSubClass.getSubClassMnemonic(),
                    sendingFacility);
            if (mapping != null && mapping.getHrmCategory() != null) {
                return mapping.getHrmCategory();
            }
        }

        for (HRMCategory cat : allCategories) {
            if (cat != null && "DEFAULT".equalsIgnoreCase(cat.getCategoryName())) {
                return cat;
            }
        }
        return null;
    }

    private List<HrmReportDisplayViewModel.AccompanyingSubClassItem> buildAccompanyingSubClasses(HRMReport report) {
        List<List<Object>> raw = report.getAccompanyingSubclassList();
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        List<HrmReportDisplayViewModel.AccompanyingSubClassItem> items = new ArrayList<>(raw.size());
        for (List<Object> entry : raw) {
            if (entry == null) {
                continue;
            }
            String subClass = entry.size() > 0 && entry.get(0) != null ? String.valueOf(entry.get(0)) : "";
            String mnemonic = entry.size() > 1 && entry.get(1) != null ? String.valueOf(entry.get(1)) : "";
            String desc = entry.size() > 2 && entry.get(2) != null ? String.valueOf(entry.get(2)) : "";
            String obsDate = "";
            if (entry.size() > 4 && entry.get(4) != null) {
                obsDate = String.valueOf(entry.get(4));
            } else if (entry.size() > 3 && entry.get(3) instanceof Date d) {
                obsDate = formatDateTime(d);
            }
            items.add(new HrmReportDisplayViewModel.AccompanyingSubClassItem(subClass, mnemonic, desc, obsDate));
        }
        return items;
    }

    private List<HrmReportDisplayViewModel.RelatedDocumentItem> buildRelatedDocuments(int reportId) {
        List<HRMDocument> related = safeList(hrmDocumentDao.findAllDocumentsWithRelationship(reportId));
        List<HrmReportDisplayViewModel.RelatedDocumentItem> items = new ArrayList<>(related.size());
        for (HRMDocument doc : related) {
            if (doc == null || doc.getId() == null) {
                continue;
            }
            items.add(new HrmReportDisplayViewModel.RelatedDocumentItem(
                    doc.getId(),
                    formatDateTime(doc.getReportDate()),
                    formatDateTime(doc.getTimeReceived()),
                    nullToEmpty(doc.getDescription())));
        }
        return items;
    }

    private String resolveProviderName(String providerNo) {
        if (providerNo == null || providerNo.isBlank()) {
            return "";
        }
        Provider provider = providerDao.getProvider(providerNo);
        if (provider == null) {
            return providerNo;
        }
        String formatted = provider.getFormattedName();
        return (formatted == null || formatted.isBlank()) ? providerNo : formatted;
    }

    private static String formatHcn(HRMReport report) {
        String hcn = nullToEmpty(report.getHCN());
        String ver = nullToEmpty(report.getHCNVersion());
        return ver.isEmpty() ? hcn : (hcn + " " + ver).trim();
    }

    private static String formatAddress(HRMReport report) {
        List<String> parts = new ArrayList<>();
        addIfNonBlank(parts, report.getAddressLine1());
        addIfNonBlank(parts, report.getAddressLine2());
        addIfNonBlank(parts, report.getAddressCity());
        addIfNonBlank(parts, report.getCountrySubDivisionCode());
        String postal = nullToEmpty(report.getPostalCode());
        if (postal.isBlank()) {
            postal = nullToEmpty(report.getZipCode());
        }
        addIfNonBlank(parts, postal);
        return String.join(", ", parts);
    }

    private static void addIfNonBlank(List<String> list, String value) {
        if (value != null && !value.isBlank()) {
            list.add(value.trim());
        }
    }

    private static String formatDateTime(Date date) {
        if (date == null) {
            return "";
        }
        return new SimpleDateFormat("yyyy-MM-dd HH:mm").format(date);
    }

    private static <T> List<T> safeList(List<T> list) {
        return list == null ? List.of() : list;
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
