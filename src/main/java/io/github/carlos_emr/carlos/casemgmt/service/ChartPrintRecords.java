/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.casemgmt.service;

import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse;
import io.github.carlos_emr.carlos.hospitalReportManager.HrmChartPrint;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;

/** Optional sections of the interactive encounter print, in document then hospital report order. */
public record ChartPrintRecords(boolean documents, boolean hrm) {
    public static final ChartPrintRecords NONE = new ChartPrintRecords(false, false);

    public boolean requested() {
        return documents || hrm;
    }

    void appendTo(List<Object> inputs, LoggedInInfo login, int patient, ChartPrintDateRange range) throws IOException {
        if (documents) appendDocuments(inputs, login, patient, range);
        if (hrm) HrmChartPrint.writeReports(login, patient, date -> range == null || range.contains(date),
                () -> stage(inputs));
    }

    /** The merge list owns and deletes its inputs. Never give it an original document path. */
    private static OutputStream stage(List<Object> inputs) throws IOException {
        var file = PathValidationUtils.createSecureTempFile("chart-print-record-", ".pdf");
        inputs.add(file.getAbsolutePath());
        return Files.newOutputStream(file.toPath());
    }

    private static void appendDocuments(List<Object> inputs, LoggedInInfo login, int patient,
            ChartPrintDateRange range) throws IOException {
        var security = SpringUtils.getBean(SecurityInfoManager.class);
        var candidates = SpringUtils.getBean(DocumentDao.class).findActiveByDemographicId(patient).stream()
                .filter(ChartPrintRecords::isPdf)
                .filter(doc -> range == null || inRange(range, doc.getObservationdate()))
                .sorted(Comparator.comparing(Document::getObservationdate, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(Document::getId))
                .toList();
        var seen = new HashSet<Integer>();
        for (Document document : candidates) {
            if (!seen.add(document.getId())) continue;
            try {
                // Recheck live owners (including DOC routes), program and queue before touching the file.
                if (!IncomingDocumentCapacityResponse.authorizedDownloadPatients(security, login, document.getId())
                        .contains(patient)) continue;
            } catch (SecurityException denied) {
                continue;
            }
            var path = PathValidationUtils.validateExistingDocumentPath(document.getDocumentFileFullPath()).toPath();
            if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
                throw new IOException("Document unavailable");
            }
            try (var source = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS);
                 var copy = stage(inputs)) {
                source.transferTo(copy);
            }
        }
    }

    private static boolean inRange(ChartPrintDateRange range, Date observation) {
        // Hibernate may supply java.sql.Date for this DATE column. Its toInstant() throws.
        return observation != null && range.contains(new Date(observation.getTime()));
    }

    private static boolean isPdf(Document document) {
        String name = document.getDocfilename();
        return "application/pdf".equalsIgnoreCase(document.getContenttype())
                || (name != null && name.toLowerCase(Locale.ROOT).endsWith(".pdf"));
    }
}
