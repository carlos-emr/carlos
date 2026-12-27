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
package io.github.carlos_emr.carlos.hospitalReportManager.view;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReport;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReport.AccompanyingObservation;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReport.ParsedAddress;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportAccess;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportParser;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportPatientLink;
import io.github.carlos_emr.carlos.hospitalReportManager.HrmAttachmentFormat;
import io.github.carlos_emr.carlos.hospitalReportManager.HrmReportDate;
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
import io.github.carlos_emr.carlos.hospitalReportManager.service.HrmUnmatchedProviders;
import io.github.carlos_emr.carlos.hospitalReportManager.view.HrmReportDisplayViewModel.AccompanyingObservationRow;
import io.github.carlos_emr.carlos.hospitalReportManager.view.HrmReportDisplayViewModel.AssignedProviderRow;
import io.github.carlos_emr.carlos.hospitalReportManager.view.HrmReportDisplayViewModel.BinaryPreviewKind;
import io.github.carlos_emr.carlos.hospitalReportManager.view.HrmReportDisplayViewModel.CategoryChoiceRow;
import io.github.carlos_emr.carlos.hospitalReportManager.view.HrmReportDisplayViewModel.ChartCorrection;
import io.github.carlos_emr.carlos.hospitalReportManager.view.HrmReportDisplayViewModel.CommentRow;
import io.github.carlos_emr.carlos.hospitalReportManager.view.HrmReportDisplayViewModel.RelatedReportRow;
import io.github.carlos_emr.carlos.hospitalReportManager.view.HrmReportDisplayViewModel.SubClassRow;
import io.github.carlos_emr.carlos.hospitalReportManager.view.HrmReportDisplayViewModel.VersionHistoryRow;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.ResourceBundle;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Assembles immutable {@link HrmReportDisplayViewModel} instances for
 * {@code /WEB-INF/jsp/hospitalReportManager/displayHRMReport.jsp}.
 *
 * <p>Uses Batch 3a's fresh {@link HrmReportSubClassAssignmentRepository} and
 * {@link HrmFacilitySubClassRuleRepository}, enforces {@link HRMReportAccess#listFilter}
 * on related/child reports, delegates version history strictly to {@link HrmVersionService},
 * classifies versioned binary extensions with {@link Locale#ROOT}, and handles null dates,
 * subclasses, and observations without throwing.</p>
 *
 * @since 2026-12-19
 */
@Service
public class HrmReportDisplayViewModelAssembler {

    private static final String DATE_TIME_PATTERN = "yyyy-MM-dd HH:mm:ss";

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
    private final SecurityInfoManager securityInfoManager;

    /**
     * Constructs the assembler with injected repositories and services.
     */
    @Autowired
    public HrmReportDisplayViewModelAssembler(
            HRMDocumentDao hrmDocumentDao,
            HRMDocumentToDemographicDao hrmDocumentToDemographicDao,
            HRMDocumentToProviderDao hrmDocumentToProviderDao,
            HRMDocumentCommentDao hrmDocumentCommentDao,
            HRMCategoryDao hrmCategoryDao,
            HrmReportSubClassAssignmentRepository subClassAssignmentRepository,
            HrmFacilitySubClassRuleRepository facilitySubClassRuleRepository,
            DemographicDao demographicDao,
            ProviderDao providerDao,
            HrmVersionService hrmVersionService,
            SecurityInfoManager securityInfoManager) {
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
        this.securityInfoManager = securityInfoManager;
    }

    /**
     * Assembles the full display ViewModel for an authorized, successfully parsed HRM report.
     *
     * @param loggedInInfo LoggedInInfo authenticated session context
     * @param displayReq   HrmReportDisplayRequest active request parameters
     * @param document     HRMDocument persisted document metadata row
     * @param hrmReport    HRMReport parsed XML payload
     * @param demoLinks    List of demographic links for {@code document}
     * @param locale       Locale active request locale
     * @return HrmReportDisplayViewModel immutable ViewModel
     */
    public HrmReportDisplayViewModel assemble(
            LoggedInInfo loggedInInfo,
            HrmReportDisplayRequest displayReq,
            HRMDocument document,
            HRMReport hrmReport,
            List<HRMDocumentToDemographic> demoLinks,
            Locale locale) {
        Locale effectiveLocale = locale != null ? locale : Locale.ENGLISH;
        ResourceBundle bundle = ResourceBundle.getBundle("oscarResources", effectiveLocale);
        String tooLongMessage = bundle.getString("dms.error.descriptionTooLong");

        int reportId = document.getId() != null ? document.getId().intValue() : 0;
        String curProviderNo = loggedInInfo != null ? nonNull(loggedInInfo.getLoggedInProviderNo()) : "";

        HRMDocumentToDemographic chosenLink =
                HRMReportPatientLink.choose(demoLinks, displayReq.requestedDemographicNo());
        boolean patientLinked = chosenLink != null && chosenLink.getDemographicNo() != null
                && chosenLink.getDemographicNo().intValue() > 0;
        String linkedDemographicNo = patientLinked ? String.valueOf(chosenLink.getDemographicNo()) : "";
        String linkedDemographicName = patientLinked
                ? resolveDemographicName(chosenLink.getDemographicNo())
                : "";

        List<HRMDocumentToProvider> providerLinks = safeList(hrmDocumentToProviderDao.findByHrmDocumentId(reportId));
        // Reports from OSCAR 19 keep the name after staff assigned them; only the unclaimed route says it is open.
        String unknownRecipients = providerLinks.stream().anyMatch(link -> link != null
                && HrmProviderRoutingService.UNCLAIMED_PROVIDER_NO.equals(link.getProviderNo()))
                ? String.join("; ", HrmUnmatchedProviders.names(document)) : "";
        boolean currentProviderSignedOff = false;
        List<AssignedProviderRow> assignedProviders = new ArrayList<>();
        for (HRMDocumentToProvider link : providerLinks) {
            if (link == null || HrmProviderRoutingService.UNCLAIMED_PROVIDER_NO.equals(link.getProviderNo())) {
                continue;
            }
            boolean signed = Integer.valueOf(1).equals(link.getSignedOff());
            if (signed && curProviderNo.equals(link.getProviderNo())) {
                currentProviderSignedOff = true;
            }
            assignedProviders.add(new AssignedProviderRow(
                    link.getId() != null ? link.getId().intValue() : 0,
                    nonNull(link.getProviderNo()),
                    resolveProviderName(link.getProviderNo()),
                    signed,
                    formatDate(link.getSignedOffTimestamp())));
        }

        List<HRMDocumentSubClass> rawSubClasses = subClassAssignmentRepository != null
                ? safeList(subClassAssignmentRepository.findByDocumentId(reportId))
                : List.of();
        List<SubClassRow> subClasses = new ArrayList<>();
        for (HRMDocumentSubClass sc : rawSubClasses) {
            if (sc == null) {
                continue;
            }
            subClasses.add(new SubClassRow(
                    sc.getId() != null ? sc.getId().intValue() : 0,
                    nonNull(sc.getSubClass()),
                    nonNull(sc.getSubClassMnemonic()),
                    nonNull(sc.getSubClassDescription()),
                    formatDate(sc.getSubClassDateTime()),
                    sc.isActive()));
        }

        List<AccompanyingObservationRow> observations = new ArrayList<>();
        for (AccompanyingObservation obs : safeList(hrmReport.getAccompanyingObservations())) {
            if (obs == null) {
                continue;
            }
            observations.add(new AccompanyingObservationRow(
                    nonNull(obs.subClass()),
                    nonNull(obs.mnemonic()),
                    nonNull(obs.description()),
                    formatCalendar(obs.observationTime())));
        }

        String reportClass = firstNonBlank(hrmReport.getFirstReportClass(), document.getClassName(), document.getReportType());
        String reportSubClass = firstNonBlank(hrmReport.getFirstReportSubClass(), document.getSubClassName());
        String sourceFacility = firstNonBlank(document.getSourceFacility(), hrmReport.getSendingFacilityId());
        String sourceFacilityReportNo = firstNonBlank(
                document.getSourceFacilityReportNo(), hrmReport.getSendingFacilityReportNo());

        HRMCategory resolvedCategory = resolveCategory(document, rawSubClasses, reportClass, sourceFacility);
        Integer assignedCategoryId = resolvedCategory != null ? resolvedCategory.getId() : document.getHrmCategoryId();
        String assignedCategoryName = resolvedCategory != null ? nonNull(resolvedCategory.getCategoryName()) : "";

        List<CategoryChoiceRow> categoryChoices = new ArrayList<>();
        if (hrmCategoryDao != null) {
            for (HRMCategory cat : safeList(hrmCategoryDao.listAllOrdered())) {
                if (cat != null && cat.getId() != null) {
                    categoryChoices.add(new CategoryChoiceRow(cat.getId().intValue(), nonNull(cat.getCategoryName())));
                }
            }
        }

        HrmVersionService versionSvc = hrmVersionService != null
                ? hrmVersionService
                : new HrmVersionService(hrmDocumentDao, hrmDocumentToDemographicDao, securityInfoManager);
        RelatedSummary relatedSummary = resolveRelatedReports(loggedInInfo, document, hrmReport, reportId, versionSvc);

        List<CommentRow> comments = new ArrayList<>();
        if (hrmDocumentCommentDao != null) {
            for (HRMDocumentComment comment : safeList(hrmDocumentCommentDao.getCommentsForDocument(reportId))) {
                if (comment == null || Boolean.TRUE.equals(comment.getDeleted())) {
                    continue;
                }
                comments.add(new CommentRow(
                        comment.getId() != null ? comment.getId().intValue() : 0,
                        nonNull(comment.getProviderNo()),
                        resolveProviderName(comment.getProviderNo()),
                        nonNull(comment.getComment()),
                        formatDate(comment.getCommentTime())));
            }
        }

        HrmVersionService.History history = versionSvc.history(
                loggedInInfo, document, hrmReport, displayReq.duplicateLabIds(), effectiveLocale);
        List<VersionHistoryRow> historyRows = new ArrayList<>();
        for (HrmVersionService.Version v : history.versions()) {
            historyRows.add(new VersionHistoryRow(v.id(), nonNull(v.reportDate()), nonNull(v.received()), nonNull(v.label())));
        }

        BinaryPreviewKind previewKind = classifyBinaryPreview(hrmReport.isBinary(), hrmReport.getFileExtension());
        String reportTextContent = hrmReport.isBinary() ? "" : nonNull(hrmReport.getFirstReportTextContent());

        return new HrmReportDisplayViewModel(
                false,
                false,
                displayReq.inboxInline(),
                displayReq.inWindow(),
                reportId,
                reportDate(document, hrmReport),
                formatDate(document.getTimeReceived()),
                reportClass,
                reportSubClass,
                firstNonBlank(hrmReport.getResultStatus(), document.getReportStatus()),
                sourceFacility,
                sourceFacilityReportNo,
                nonNull(hrmReport.getSendingAuthor()),
                nonNull(hrmReport.getMessageUniqueId()),
                firstNonBlank(hrmReport.getLegalName(), document.getFormattedName()),
                firstNonBlank(hrmReport.getDateOfBirthAsString(), document.getDob()),
                firstNonBlank(hrmReport.getGender(), document.getGender()),
                firstNonBlank(hrmReport.getHCN(), document.getHcn()),
                nonNull(hrmReport.getHCNVersion()),
                formatAddress(hrmReport.getPrimaryAddress()),
                nonNull(hrmReport.getPrimaryPhoneNumber()),
                patientLinked,
                linkedDemographicNo,
                linkedDemographicName,
                currentProviderSignedOff,
                relatedSummary.notLatestVersion(),
                hrmReport.getReportCount(),
                previewKind,
                !hrmReport.isBinary()
                        || HrmAttachmentFormat.isPrintable(hrmReport.getFileExtension(), hrmReport.getBinaryContent()),
                nonNull(hrmReport.getFileExtension()),
                nonNull(document.getReportHash()),
                reportTextContent,
                nonNull(document.getDescription()),
                HRMDocument.MAX_DESCRIPTION_CODE_POINTS,
                tooLongMessage,
                assignedCategoryId,
                assignedCategoryName,
                nonNull(document.getUnmatchedProviders()),
                unknownRecipients,
                relatedSummary.chartCorrection(),
                nonNull(displayReq.inboxProviderNo()),
                nonNull(displayReq.inboxStatus()),
                LocalDate.now().toString(),
                history.incomplete(),
                assignedProviders,
                subClasses,
                observations,
                relatedSummary.rows(),
                comments,
                categoryChoices,
                historyRows);
    }

    /**
     * Tells how the page shows a report's attachment.
     *
     * @param binary       boolean whether the report carries binary media
     * @param rawExtension String {@code <FileExtensionAndVersion>} token (e.g. {@code ".pdf"}, {@code "PDF 1.4"}, {@code "PDF/A"}, {@code ".jpg"})
     * @return BinaryPreviewKind preview rendering mode
     */
    public static BinaryPreviewKind classifyBinaryPreview(boolean binary, String rawExtension) {
        if (!binary) {
            return BinaryPreviewKind.NONE;
        }
        return switch (HrmAttachmentFormat.of(rawExtension)) {
            case PDF -> BinaryPreviewKind.PDF;
            case GIF, JPEG, PNG -> BinaryPreviewKind.IMAGE;
            case TIFF, HTML, RTF, OTHER -> BinaryPreviewKind.DOWNLOAD_ONLY;
        };
    }

    private HRMCategory resolveCategory(
            HRMDocument document,
            List<HRMDocumentSubClass> subClasses,
            String reportClass,
            String sourceFacility) {
        if (hrmCategoryDao != null && document.getHrmCategoryId() != null) {
            HRMCategory explicit = hrmCategoryDao.find(document.getHrmCategoryId().intValue());
            if (explicit != null) {
                return explicit;
            }
        }
        HRMDocumentSubClass activeSubClass = null;
        for (HRMDocumentSubClass candidate : subClasses) {
            if (candidate != null && candidate.isActive()) {
                activeSubClass = candidate;
                break;
            }
        }
        if (activeSubClass == null && !subClasses.isEmpty()) {
            activeSubClass = subClasses.get(0);
        }
        if (activeSubClass != null) {
            String facility = firstNonBlank(activeSubClass.getSendingFacilityId(), sourceFacility);
            if (facilitySubClassRuleRepository != null) {
                HrmFacilitySubClassRule rule = facilitySubClassRuleRepository.findApplicable(
                        reportClass, activeSubClass.getSubClass(), facility, activeSubClass.getSubClassMnemonic());
                if (rule != null && rule.getHrmCategory() != null) {
                    return rule.getHrmCategory();
                }
            }
            if (hrmCategoryDao != null && activeSubClass.getSubClassMnemonic() != null
                    && !activeSubClass.getSubClassMnemonic().isBlank()) {
                return hrmCategoryDao.findByFacilityAndMnemonic(facility, activeSubClass.getSubClassMnemonic());
            }
        }
        return null;
    }

    private record RelatedSummary(
            List<RelatedReportRow> rows, boolean notLatestVersion, ChartCorrection chartCorrection) {
    }

    private RelatedSummary resolveRelatedReports(
            LoggedInInfo loggedInInfo, HRMDocument current, HRMReport currentReport, int currentId,
            HrmVersionService versionSvc) {
        Predicate<Collection<HRMDocumentToDemographic>> accessFilter =
                HRMReportAccess.listFilter(securityInfoManager, loggedInInfo, true);

        Map<Integer, HRMDocument> candidates = new LinkedHashMap<>();
        Integer rootId = (current.getParentReport() != null && current.getParentReport().intValue() > 0)
                ? current.getParentReport()
                : Integer.valueOf(currentId);
        HRMDocument root = rootId.intValue() == currentId ? current : hrmDocumentDao.find(rootId.intValue());
        if (root != null && root.getId() != null) {
            candidates.put(root.getId(), root);
        }
        for (HRMDocument child : safeList(hrmDocumentDao.findChildrenOfParent(rootId))) {
            if (child != null && child.getId() != null) {
                candidates.putIfAbsent(child.getId(), child);
            }
        }

        Set<Integer> charts = charts(hrmDocumentToDemographicDao.findByHrmDocumentId(currentId));
        ChartCorrection correction = null;
        List<HRMDocument> visible = new ArrayList<>();
        for (HRMDocument candidate : candidates.values()) {
            Integer candId = candidate.getId();
            if (candId == null) {
                continue;
            }
            if (candId.intValue() == currentId) {
                visible.add(candidate);
                continue;
            }
            List<HRMDocumentToDemographic> links = safeList(hrmDocumentToDemographicDao.findByHrmDocumentId(candId));
            boolean readable = accessFilter.test(links);
            if (readable) {
                visible.add(candidate);
            }
            if ((correction == null || !correction.moved()) && Collections.disjoint(charts, charts(links))
                    && charts.stream().anyMatch(chart -> hrmDocumentToDemographicDao.wasTakenOutOfChart(candId, chart))) {
                correction = chartCorrection(charts(links), readable);
            }
        }

        if (visible.size() < 2) {
            return new RelatedSummary(List.of(), false, correction);
        }
        List<HRMDocument> newestFirst = versionSvc.newestFirst(visible);
        boolean notLatest = newestFirst.getFirst().getId().intValue() != currentId;

        List<RelatedReportRow> rows = new ArrayList<>();
        for (HRMDocument doc : newestFirst) {
            int id = doc.getId().intValue();
            rows.add(new RelatedReportRow(
                    id,
                    id == currentId,
                    reportDate(doc, id == currentId ? currentReport
                            : HRMReportParser.parseReport(loggedInInfo, doc.getReportFile())),
                    nonNull(doc.getDescription())));
        }
        return new RelatedSummary(rows, notLatest, correction);
    }

    private ChartCorrection chartCorrection(Set<Integer> chartsNow, boolean readable) {
        if (chartsNow.size() != 1 || !readable) {
            return new ChartCorrection(!chartsNow.isEmpty(), "", "");
        }
        Integer chart = chartsNow.iterator().next();
        return new ChartCorrection(true, chart.toString(), resolveDemographicName(chart));
    }

    private static Set<Integer> charts(List<HRMDocumentToDemographic> links) {
        return safeList(links).stream()
                .map(HRMDocumentToDemographic::getDemographicNo)
                .filter(chart -> chart != null && chart > 0)
                .collect(Collectors.toSet());
    }

    private String resolveDemographicName(Integer demographicNo) {
        if (demographicDao == null || demographicNo == null) {
            return "";
        }
        Demographic demo = demographicDao.getDemographicById(demographicNo);
        if (demo == null) {
            return "";
        }
        String last = nonNull(demo.getLastName()).trim();
        String first = nonNull(demo.getFirstName()).trim();
        if (last.isEmpty()) {
            return first;
        }
        if (first.isEmpty()) {
            return last;
        }
        return last + ", " + first;
    }

    private String resolveProviderName(String providerNo) {
        if (providerNo == null || providerNo.isBlank()) {
            return "";
        }
        if (providerDao != null) {
            Provider provider = providerDao.getProvider(providerNo);
            if (provider != null) {
                String fullName = provider.getFullName();
                if (fullName != null && !fullName.isBlank()) {
                    return fullName.trim();
                }
            }
        }
        return providerNo;
    }

    private static String reportDate(HRMDocument document, HRMReport report) {
        return HrmReportDate.text(document, report, new SimpleDateFormat(DATE_TIME_PATTERN, Locale.ROOT));
    }

    private static String formatDate(Date date) {
        if (date == null) {
            return "";
        }
        return new SimpleDateFormat(DATE_TIME_PATTERN, Locale.ROOT).format(date);
    }

    private static String formatCalendar(Calendar cal) {
        if (cal == null) {
            return "";
        }
        return formatDate(cal.getTime());
    }

    private static String formatAddress(ParsedAddress address) {
        if (address == null) {
            return "";
        }
        List<String> parts = new ArrayList<>(safeList(address.addressLines()));
        if (!nonNull(address.city()).isEmpty()) {
            parts.add(address.city());
        }
        if (!nonNull(address.province()).isEmpty()) {
            parts.add(address.province());
        }
        if (!nonNull(address.postalCode()).isEmpty()) {
            parts.add(address.postalCode());
        }
        return String.join(", ", parts);
    }

    private static String firstNonBlank(String... candidates) {
        for (String candidate : candidates) {
            if (candidate != null && !candidate.isBlank()) {
                return candidate.trim();
            }
        }
        return "";
    }

    private static String nonNull(String value) {
        return value == null ? "" : value;
    }

    private static <T> List<T> safeList(List<T> items) {
        return items == null ? List.of() : items;
    }
}
