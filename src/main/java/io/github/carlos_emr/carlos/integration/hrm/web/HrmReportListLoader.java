/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.hrm.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportAccess;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportParser;
import io.github.carlos_emr.carlos.hospitalReportManager.HrmReportDate;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMCategoryDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMCategory;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToProvider;
import io.github.carlos_emr.carlos.hospitalReportManager.service.HrmProviderRoutingService;
import io.github.carlos_emr.carlos.integration.hrm.service.HrmENotificationClassifier.HrmENotificationMetadata;
import io.github.carlos_emr.carlos.integration.hrm.service.HrmENotificationClassifier;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

/**
 * One page of the list of hospital reports, for the signed-in user. A report of a patient whose chart is closed to the
 * user is left out of the rows, and out of the count as far as the reports that were read tell.
 *
 * @since 2026-12-31
 */
@Service
public class HrmReportListLoader {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String DATE_TIME_PATTERN = "yyyy-MM-dd HH:mm";
    static final int MAX_PAGE_LENGTH = 500;
    private static final int MAX_COUNT_SCAN_ROWS = 500;
    private static final int MAX_FILTERED_SCAN_ROWS = 5000;

    private final SecurityInfoManager securityInfoManager;
    private final HRMDocumentDao hrmDocumentDao;
    private final HRMCategoryDao hrmCategoryDao;
    private final HRMDocumentToDemographicDao hrmDocumentToDemographicDao;
    private final HRMDocumentToProviderDao hrmDocumentToProviderDao;

    public HrmReportListLoader(
            SecurityInfoManager securityInfoManager,
            HRMDocumentDao hrmDocumentDao,
            HRMCategoryDao hrmCategoryDao,
            HRMDocumentToDemographicDao hrmDocumentToDemographicDao,
            HRMDocumentToProviderDao hrmDocumentToProviderDao) {
        this.securityInfoManager = securityInfoManager;
        this.hrmDocumentDao = hrmDocumentDao;
        this.hrmCategoryDao = hrmCategoryDao;
        this.hrmDocumentToDemographicDao = hrmDocumentToDemographicDao;
        this.hrmDocumentToProviderDao = hrmDocumentToProviderDao;
    }

    /**
     * Which reports are asked for.
     *
     * @param effectiveProviderNo the provider the reports are routed to, or {@code null} for all providers
     * @param reportClassFilter   the class or type of the report, or {@code null} for all
     * @param orderColumn         a column that {@link HRMDocumentDao} can sort by, or {@code null}
     */
    public record Filter(String effectiveProviderNo, boolean providerUnmatched, boolean noSignOff,
                         boolean demographicUnmatched, String reportClassFilter, boolean eNotificationOnly,
                         int start, int effectiveLength, String orderColumn, String orderDirection) {

        /** Whether it asks for something that is not in a column, so that each report has to be read to know. */
        private boolean needsTheReports() {
            return reportClassFilter != null || eNotificationOnly;
        }

        private boolean takes(Report report) {
            return (reportClassFilter == null || matchesReportClass(report.document(), reportClassFilter))
                    && (!eNotificationOnly || report.event().eNotification());
        }
    }

    /** The rows, one object for each report, and how many reports there are on all pages together. */
    public record Page(ArrayNode rows, long count) {
    }

    /**
     * A report whose chart is open to the user.
     *
     * @param patientNo the first patient it is filed to, or {@code null}
     */
    private record Report(HRMDocument document, Integer patientNo, HrmENotificationMetadata event) {
    }

    public Page load(LoggedInInfo user, Filter filter) {
        Predicate<Collection<HRMDocumentToDemographic>> access = HRMReportAccess.listFilter(securityInfoManager, user, true);
        return filter.needsTheReports() ? pageOfReadReports(filter, access) : pageOfStoredReports(filter, access);
    }

    /** The database finds the page. */
    private Page pageOfStoredReports(Filter filter, Predicate<Collection<HRMDocumentToDemographic>> access) {
        List<HRMDocument> documents = query(filter, filter.start(), filter.effectiveLength());
        long stored = count(filter, filter.start());
        List<Report> reports = visible(documents, access);
        Rows rows = new Rows();
        reports.forEach(rows::add);

        if (documents.size() >= stored) {
            return new Page(rows.array, stored <= 0L ? 0L : reports.size());
        }
        int hidden = documents.size() - reports.size();
        // The count must not tell that later pages hold reports of closed charts.
        if (hidden > 0 && stored <= MAX_COUNT_SCAN_ROWS) {
            return new Page(rows.array, visible(query(filter, 0, (int) stored), access).size());
        }
        return new Page(rows.array, Math.max(reports.size(), stored - hidden));
    }

    /** Reads the reports in their order until the end: only this tells on which page a report is, and how many there are. */
    private Page pageOfReadReports(Filter filter, Predicate<Collection<HRMDocumentToDemographic>> access) {
        long end = Math.min(count(filter, 0), MAX_FILTERED_SCAN_ROWS);
        int batchSize = Math.min(MAX_PAGE_LENGTH, Math.max(filter.effectiveLength(), 100));
        Rows rows = new Rows();
        long found = 0L;
        int offset = 0;
        boolean more = end > 0L;
        while (more) {
            int asked = (int) Math.min(batchSize, end - offset);
            List<HRMDocument> batch = query(filter, offset, asked);
            for (Report report : visible(batch, access).stream().filter(filter::takes).toList()) {
                if (found >= filter.start() && rows.array.size() < filter.effectiveLength()) {
                    rows.add(report);
                }
                found++;
            }
            offset += batch.size();
            more = batch.size() >= asked && offset < end;
        }
        return new Page(rows.array, found);
    }

    private List<HRMDocument> query(Filter filter, int start, int length) {
        return hrmDocumentDao.query(filter.effectiveProviderNo(), filter.providerUnmatched(), filter.noSignOff(),
                filter.demographicUnmatched(), start, length, filter.orderColumn(), filter.orderDirection());
    }

    private long count(Filter filter, int start) {
        return hrmDocumentDao.queryForCount(filter.effectiveProviderNo(), filter.providerUnmatched(), filter.noSignOff(),
                filter.demographicUnmatched(), start, filter.effectiveLength(), filter.orderColumn(), filter.orderDirection());
    }

    private List<Report> visible(List<HRMDocument> documents, Predicate<Collection<HRMDocumentToDemographic>> access) {
        List<Report> visible = new ArrayList<>();
        for (HRMDocument document : documents) {
            Collection<HRMDocumentToDemographic> links = patientLinks(document);
            if (access.test(links)) {
                Integer patientNo = firstPatient(links);
                visible.add(new Report(document, patientNo,
                        HrmENotificationClassifier.classify(document, patientNo != null)));
            }
        }
        return visible;
    }

    private Collection<HRMDocumentToDemographic> patientLinks(HRMDocument document) {
        Set<HRMDocumentToDemographic> read = document.getMatchedDemographics();
        if (read != null && !read.isEmpty() || document.getId() == null) {
            return CollectionUtils.emptyIfNull(read);
        }
        return CollectionUtils.emptyIfNull(hrmDocumentToDemographicDao.findByHrmDocumentId(document.getId()));
    }

    private static Integer firstPatient(Collection<HRMDocumentToDemographic> links) {
        return links.stream().filter(Objects::nonNull).map(HRMDocumentToDemographic::getDemographicNo)
                .filter(patientNo -> patientNo != null && patientNo > 0).findFirst().orElse(null);
    }

    /** The rows of one answer. The name of a category is read once. */
    private final class Rows {

        private final ArrayNode array = JSON.createArrayNode();
        private final Map<Integer, String> categories = new HashMap<>();
        private final SimpleDateFormat dateFormat = new SimpleDateFormat(DATE_TIME_PATTERN, Locale.ROOT);

        private void add(Report report) {
            HRMDocument doc = report.document();
            String providerNo = providerOf(doc);
            boolean providerUnmatched = providerNo.isEmpty() || StringUtils.isNotBlank(doc.getUnmatchedProviders());
            ObjectNode row = array.addObject();
            row.put("id", doc.getId() == null ? 0 : doc.getId());
            row.put("provider_no", providerNo);
            row.put("demographic_no", Objects.toString(report.patientNo(), ""));
            row.put("recipient_name", safe(doc.getRecipientName()));
            row.put("patient_name", safe(doc.getFormattedName()));
            row.put("patient_dob", safe(doc.getDob()));
            row.put("patient_hcn", safe(doc.getHcn()));
            row.put("patient_gender", safe(doc.getGender()));
            row.put("report_date", HrmReportDate.text(
                    doc, HRMReportParser.parseReport(null, doc.getReportFile()), dateFormat));
            row.put("sending_facility", safe(doc.getSourceFacility()));
            row.put("class_subclass", classAndSubClass(doc));
            row.put("received_date", doc.getTimeReceived() == null ? "" : dateFormat.format(doc.getTimeReceived()));
            row.put("category", doc.getHrmCategoryId() == null ? ""
                    : categories.computeIfAbsent(doc.getHrmCategoryId(), HrmReportListLoader.this::categoryLabel));
            row.put("description", safe(doc.getDescription()));
            row.put("report_status", safe(doc.getReportStatus()));
            row.put("is_enotification", report.event().eNotification());
            row.put("enotification_event_type", report.event().eventTypeLabel());
            row.put("unmatched_reason", unmatchedReason(report.patientNo() != null, providerUnmatched));
        }
    }

    /** The provider whom the report names, or else the first one it was routed to. */
    private String providerOf(HRMDocument document) {
        if (StringUtils.isNotBlank(document.getRecipientProviderNo())) {
            return document.getRecipientProviderNo().trim();
        }
        return firstProvider(document.getMatchedProviders())
                .or(() -> document.getId() == null ? Optional.empty()
                        : firstProvider(hrmDocumentToProviderDao.findByHrmDocumentId(document.getId())))
                .orElse("");
    }

    private static Optional<String> firstProvider(Collection<HRMDocumentToProvider> routes) {
        return CollectionUtils.emptyIfNull(routes).stream().filter(Objects::nonNull).map(HRMDocumentToProvider::getProviderNo)
                .filter(StringUtils::isNotBlank)
                .filter(providerNo -> !HrmProviderRoutingService.UNCLAIMED_PROVIDER_NO.equals(providerNo))
                .map(String::trim).findFirst();
    }

    private String categoryLabel(Integer categoryId) {
        HRMCategory category = hrmCategoryDao.find(categoryId.intValue());
        return category == null ? ""
                : joined(safe(category.getSubClassNameMnemonic()), ":", safe(category.getCategoryName()));
    }

    private static String classAndSubClass(HRMDocument document) {
        String reportClass = safe(document.getClassName());
        return joined(reportClass.isEmpty() ? safe(document.getReportType()) : reportClass, " : ",
                safe(document.getSubClassName()));
    }

    /** Both texts, or the only one that is there. */
    private static String joined(String first, String separator, String second) {
        return first.isEmpty() || second.isEmpty() ? first + second : first + separator + second;
    }

    private static String unmatchedReason(boolean patientLinked, boolean providerUnmatched) {
        if (patientLinked) {
            return providerUnmatched ? "PROVIDER" : "";
        }
        return providerUnmatched ? "DEMOGRAPHIC_AND_PROVIDER" : "DEMOGRAPHIC";
    }

    private static boolean matchesReportClass(HRMDocument document, String expected) {
        return expected.equalsIgnoreCase(safe(document.getClassName()))
                || expected.equalsIgnoreCase(safe(document.getReportType()));
    }

    private static String safe(String value) {
        return value == null ? "" : value.trim();
    }
}
