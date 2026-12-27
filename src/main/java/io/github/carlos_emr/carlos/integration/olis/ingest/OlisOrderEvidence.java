/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.olis.ingest;

import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao;
import io.github.carlos_emr.carlos.commn.model.Hl7TextInfo;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;
import org.apache.commons.lang3.StringUtils;

/** Resolves the assigning laboratory when an older OLIS copy omits it. */
public final class OlisOrderEvidence {
    private OlisOrderEvidence() { }

    /**
     * A copy without an assigner may share its filler with one laboratory and its accession
     * with another. Follow identifiers on reports of this patient and placer group, querying
     * each key once. Stop as soon as two issuing laboratories are known. Additional reports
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
        var issuers = new HashSet<String>();
        if (!selected.placerGroupAssigner().isEmpty()) {
            // Named copies already require an exact issuer match. Only an unnamed peer needs evidence.
            if (patientReports.values().stream().noneMatch(copy ->
                    group.equals(copy.placerGroupNumber()) && copy.placerGroupAssigner().isEmpty())) return;
            issuers.add(selected.placerGroupAssigner());
        }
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
                if (!copy.placerGroupAssigner().isEmpty()) {
                    issuers.add(copy.placerGroupAssigner());
                    if (issuers.size() > 1) return;
                }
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
}
