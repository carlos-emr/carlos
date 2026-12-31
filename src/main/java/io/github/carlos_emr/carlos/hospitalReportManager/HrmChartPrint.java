/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.hospitalReportManager;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PDFGenerationException;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/** Selects and renders chart reports without exposing HRM files, metadata or models to PDF assembly. */
public final class HrmChartPrint {
    private HrmChartPrint() { }

    /** Opens a fresh, caller-owned staging file for one report. */
    @FunctionalInterface
    public interface Destination {
        OutputStream open() throws IOException;
    }

    // Retain version keys only. The XML can contain a large binary attachment.
    private record Candidate(Date received, HrmVersionOrdering.VersionKey key, List<Object> shared) { }

    /** Apply the chart's version rules to accessible reports received within the requested days. */
    public static void writeReports(LoggedInInfo login, int patient, Predicate<Date> includeReceived,
            Destination destination) throws IOException {
        var security = SpringUtils.getBean(SecurityInfoManager.class);
        if (!CarlosProperties.getInstance().isOntarioBillingRegion()
                || !security.hasPrivilege(login, "_hrm", SecurityInfoManager.READ, null)
                || !HRMReportAccess.mayReadPatient(security, login, patient)) {
            throw HRMReportAccess.denied();
        }
        var links = SpringUtils.getBean(HRMDocumentToDemographicDao.class);
        var ids = links.findByDemographicNo(Integer.toString(patient)).stream()
                .map(HRMDocumentToDemographic::getHrmDocumentId).distinct().toList();
        if (ids.isEmpty()) return;
        var byReport = links.findByHrmDocumentIds(ids).stream()
                .collect(Collectors.groupingBy(HRMDocumentToDemographic::getHrmDocumentId));
        var readable = HRMReportAccess.listFilter(security, login, true);
        byReport.entrySet().removeIf(entry -> !HrmVersionService.patientIds(entry.getValue()).contains(patient)
                || !readable.test(entry.getValue()));
        if (byReport.isEmpty()) return;

        var candidates = new LinkedHashMap<Integer, Candidate>();
        var documents = SpringUtils.getBean(HRMDocumentDao.class).findByIds(byReport.keySet());
        for (var document : documents) {
            var id = document.getId();
            if (!byReport.containsKey(id) || !includeReceived.test(document.getTimeReceived())) continue;
            var report = HRMReportParser.parseReport(login, document.getReportFile());
            if (report == null) throw new IOException("Hospital report unavailable");
            var patients = HrmVersionService.patientIds(byReport.get(id));
            candidates.put(id, new Candidate(document.getTimeReceived(), HrmVersionOrdering.VersionKey.of(id, report),
                    HrmVersionService.sharedByVersions(document, report, patients)));
        }

        var selected = new ArrayList<Candidate>();
        for (var group : HrmVersionService.groupVersions(candidates, Candidate::shared)) {
            var ordered = HrmVersionOrdering.newestFirst(group, Candidate::key);
            // The viewer warns about ambiguous cancellations. A bare PDF cannot carry that warning.
            if (HrmVersionOrdering.isCancellationUndecided(ordered.stream().map(Candidate::key).toList())) {
                throw new IOException("Hospital report version requires review");
            }
            selected.add(ordered.getFirst());
        }
        selected.sort(Comparator.comparing(Candidate::received, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(candidate -> candidate.key().documentId()));
        for (var candidate : selected) {
            int id = candidate.key().documentId();
            // The renderer checks all linked patients, but also accepts unfiled reports.
            if (!HRMReportAccess.isFiledTo(links, id, patient)) throw HRMReportAccess.denied();
            try (var output = destination.open()) {
                new HRMPDFCreator(output, id, login).printPdf();
            } catch (PDFGenerationException unavailable) {
                throw new IOException("Hospital report unavailable", unavailable);
            }
        }
    }
}
