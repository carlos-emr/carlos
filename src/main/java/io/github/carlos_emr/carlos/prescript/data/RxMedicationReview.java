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
import java.util.function.Function;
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
        return complete(caller, owner, initial, lookup, Function.identity()).rows();
    }

    /** Keep the verified owners with the rows so a joined script can check its own stored owner. */
    record Review<T>(List<T> rows, Set<Integer> owners) {}

    static <T> Review<T> complete(LoggedInInfo caller, int owner, List<T> initial,
                                  IntFunction<List<T>> lookup, Function<T, Drug> drugOf) {
        var merges = SpringUtils.getBean(DemographicMergeResolver.class);
        var charts = members(merges, owner);
        var loaded = new HashSet<Integer>();
        loaded.add(owner);
        for (T row : initial) {
            Integer chart = drugOf.apply(row).getDemographicId();
            if (!charts.contains(chart)) {
                throw new IllegalStateException("Medication owner changed during review");
            }
            loaded.add(chart);
        }
        var result = new ArrayList<>(initial);
        for (int chart : charts) {
            if (chart == owner) continue;
            RxRequestedPatientAccess.requirePatient(SpringUtils.getBean(SecurityInfoManager.class),
                    caller, chart, "_rx", "r");
            if (loaded.contains(chart)) continue;
            // Each query can also return the chart's children, including the open chart.
            for (T row : lookup.apply(chart)) {
                if (Integer.valueOf(chart).equals(drugOf.apply(row).getDemographicId())) result.add(row);
            }
        }
        if (!charts.equals(members(merges, owner))) {
            throw new IllegalStateException("Linked charts changed during medication review");
        }
        return new Review<>(result, charts);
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
