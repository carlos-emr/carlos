/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.olis.ingest;

import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao;
import io.github.carlos_emr.carlos.commn.model.Hl7TextInfo;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.PatientSnapshot;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import org.apache.commons.lang3.StringUtils;

/** Collects evidence when an OLIS copy omits the assigning laboratory or health card issuer. */
public final class OlisOrderEvidence {
    private OlisOrderEvidence() { }

    /**
     * A chart edit or merge can identify a card after a report was filed. If only one copy
     * names the issuer, it cannot speak for the other against that chart evidence. Keep the
     * conflicting copy for disambiguation, never for filing. Read the chart once if needed.
     */
    public static void checkChartIssuers(OlisNormalizedReport selected,
            Map<Integer, OlisNormalizedReport> reports, Set<Integer> issuerOnly,
            Supplier<Predicate<PatientSnapshot>> cardHistory) {
        boolean omitted = selected.patient().hinProvince().isEmpty();
        Predicate<PatientSnapshot> conflicts = null;
        for (var entry : reports.entrySet()) {
            var copy = entry.getValue();
            if (issuerOnly.contains(entry.getKey()) || !selected.placerGroupNumber().equals(copy.placerGroupNumber())
                    || omitted == copy.patient().hinProvince().isEmpty()) continue;
            if (conflicts == null) conflicts = cardHistory.get();
            if (conflicts.test(omitted ? copy.patient() : selected.patient())) issuerOnly.add(entry.getKey());
        }
    }

    /**
     * A copy may share its filler with one report and its accession with another.
     * Follow identifiers on reports of this patient and placer group, querying each key once.
     * Even a known laboratory can report on cards from different provinces. Additional reports
     * can rule out a match but never qualify for delivery or filing through this lookup.
     *
     * @param loadForPatient checks the source, patient and collection date before adding
     *                       each additional report to patientReports
     */
    public static void checkIssuers(Hl7TextInfoDao dao, OlisNormalizedReport selected,
            String accession, String filler, Collection<Hl7TextInfo> direct,
            Map<Integer, OlisNormalizedReport> patientReports, Consumer<Collection<Hl7TextInfo>> loadForPatient) {
        String group = selected.placerGroupNumber();
        if (group.isEmpty() || patientReports.isEmpty()) return;
        // Complete identifiers already permit an exact comparison among the direct candidates.
        if (!missingIssuer(selected) && patientReports.values().stream().noneMatch(copy ->
                group.equals(copy.placerGroupNumber()) && missingIssuer(copy))) return;
        var accessions = new HashSet<String>();
        var fillers = new HashSet<String>();
        accessions.add(accession);
        fillers.add(filler);
        var seen = new HashSet<Integer>();
        direct.forEach(info -> seen.add(info.getLabNumber()));
        Collection<Hl7TextInfo> batch = direct;
        while (!batch.isEmpty()) {
            var others = new LinkedHashMap<Integer, Hl7TextInfo>();
            for (Hl7TextInfo info : batch) {
                var copy = patientReports.get(info.getLabNumber());
                if (copy == null || !group.equals(copy.placerGroupNumber())) continue;
                String number = info.getAccessionNumber();
                if (StringUtils.isNotBlank(number) && accessions.add(number)) {
                    for (var row : dao.searchByAccessionNumber(number)) others.put(row.getLabNumber(), row);
                }
                String order = info.getFillerOrderNum();
                if (StringUtils.isNotBlank(order) && fillers.add(order)) {
                    for (var row : dao.findByFillerOrderNumber(order)) others.put(row.getLabNumber(), row);
                }
            }
            others.keySet().removeIf(id -> !seen.add(id));
            batch = others.values();
            if (!batch.isEmpty()) loadForPatient.accept(batch);
        }
    }

    private static boolean missingIssuer(OlisNormalizedReport report) {
        return report.placerGroupAssigner().isEmpty() || report.patient().hinProvince().isEmpty();
    }
}
