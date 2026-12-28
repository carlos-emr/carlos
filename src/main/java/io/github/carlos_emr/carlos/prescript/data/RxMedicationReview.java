/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.prescript.data;

import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.demographic.data.DemographicMergeResolver;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.IntFunction;

/** Complete medication reads for an already authorized open chart, including nested and parent charts. */
public final class RxMedicationReview {
    private RxMedicationReview() {}

    /**
     * The merged DAO includes immediate children only. Keep its ordering, fetch missing owners
     * once, and never treat an ambiguous or incomplete chart group as a completed review.
     */
    public static List<Drug> complete(LoggedInInfo caller, int owner, List<Drug> initial,
                                      IntFunction<List<Drug>> lookup) {
        var merges = SpringUtils.getBean(DemographicMergeResolver.class);
        var charts = members(merges, owner);
        var loaded = new HashSet<Integer>();
        loaded.add(owner);
        for (Drug drug : initial) {
            if (!charts.contains(drug.getDemographicId())) {
                throw new IllegalStateException("Medication owner changed during review");
            }
            loaded.add(drug.getDemographicId());
        }
        var result = new ArrayList<>(initial);
        for (int chart : charts) {
            if (chart == owner) continue;
            RxRequestedPatientAccess.requirePatient(SpringUtils.getBean(SecurityInfoManager.class),
                    caller, chart, "_rx", "r");
            if (loaded.contains(chart)) continue;
            // Each query can also return the chart's children, including the open chart.
            for (Drug drug : lookup.apply(chart)) {
                if (Integer.valueOf(chart).equals(drug.getDemographicId())) result.add(drug);
            }
        }
        if (!charts.equals(members(merges, owner))) {
            throw new IllegalStateException("Linked charts changed during medication review");
        }
        return result;
    }

    private static Set<Integer> members(DemographicMergeResolver merges, int owner) {
        Integer primary = merges.findHead(owner);
        if (primary == null) throw new IllegalStateException("Cannot resolve medication chart");
        var charts = new LinkedHashSet<Integer>();
        charts.add(primary);
        for (String child : merges.getTail(primary)) {
            int chart = Integer.parseInt(child);
            if (chart != owner && !primary.equals(merges.findHead(chart))) {
                throw new IllegalStateException("Ambiguous medication chart");
            }
            charts.add(chart);
        }
        if (!charts.contains(owner)) throw new IllegalStateException("Missing medication chart");
        return charts;
    }
}
