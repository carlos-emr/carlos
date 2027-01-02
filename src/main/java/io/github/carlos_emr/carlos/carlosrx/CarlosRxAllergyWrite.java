/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.carlosrx;

import io.github.carlos_emr.carlos.commn.dao.AllergyDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.demographic.data.DemographicMergeResolver;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.medication.AllergyAlerts;
import io.github.carlos_emr.carlos.prescript.data.RxPatientData;
import io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;

/** Both Rx interfaces share the patient record and must check NKDA under the same lock. */
public final class CarlosRxAllergyWrite {
    private CarlosRxAllergyWrite() {}

    private enum Review { ACTIVE, HISTORY, WARNINGS }

    /**
     * A window can remain open across changes to the patient's allergy list. Serialize by
     * patient even if there is no allergy row yet. For a replacement, compare against the
     * entries that will remain active if the conditional amendment succeeds.
     */
    public static boolean apply(LoggedInInfo caller, RxPatientData.Patient patient,
                                Allergy incoming, Integer replacing, BooleanSupplier write) {
        int owner = patient.getDemographicNo();
        var merges = SpringUtils.getBean(DemographicMergeResolver.class);
        // Resolve before starting the transaction so a waiting writer does not establish
        // a repeatable-read snapshot until it holds the same lock as the primary chart.
        Integer primary = merges.findHead(owner);
        if (primary == null) return false;
        var transaction = new TransactionTemplate(SpringUtils.getBean(PlatformTransactionManager.class));
        return Boolean.TRUE.equals(transaction.execute(status -> {
            if (SpringUtils.getBean(DemographicDao.class).findForUpdate(primary) == null
                    || !primary.equals(merges.findHead(owner))) {
                return false;
            }
            var active = includeLinkedCharts(caller, owner, primary, merges, patient.getActiveAllergies(), Review.ACTIVE);
            if (!active.complete()) return false;
            Allergy[] remaining = active.records().stream()
                    .filter(entry -> replacing == null || !replacing.equals(entry.getId()))
                    .toArray(Allergy[]::new);
            return CarlosRxAllergyStatus.from(remaining).canReactivate(incoming) && write.getAsBoolean();
        }));
    }

    /** Expand the authorized owner's list for the reaction form, including legacy nested merges. */
    public static Allergy[] forReview(LoggedInInfo caller, int owner, Allergy[] visible) {
        return readLinkedCharts(caller, owner, visible, Review.ACTIVE).entries();
    }

    /** Incomplete reactions are for warning displays only, never for matching or editing. */
    public record Sidebar(List<Allergy> records, boolean complete) {
        public Allergy[] entries() {
            return records.toArray(Allergy[]::new);
        }
    }

    /** Show all readable reactions. A caller must warn when {@code complete} is false. */
    public static Sidebar forSidebar(LoggedInInfo caller, int owner, Allergy[] visible) {
        try {
            return readLinkedCharts(caller, owner, visible, Review.WARNINGS);
        } catch (RuntimeException unavailable) {
            // The initial DAO can include linked rows. If membership cannot be established,
            // only the open chart's reactions are safe to attribute to this patient.
            MiscUtils.getLogger().warn("Allergy review incomplete ({})", unavailable.getClass().getSimpleName());
            return new Sidebar(Arrays.stream(visible)
                    .filter(entry -> entry.getDemographicNo() == owner && !CarlosRxAllergyStatus.isNkda(entry))
                    .toList(), false);
        }
    }

    /** Keep archived entries available for owner review, separate from active warnings. */
    public static Allergy[] history(LoggedInInfo caller, int owner, Allergy[] visible) {
        return readLinkedCharts(caller, owner, visible, Review.HISTORY).entries();
    }

    private static Sidebar readLinkedCharts(LoggedInInfo caller, int owner, Allergy[] visible, Review review) {
        var merges = SpringUtils.getBean(DemographicMergeResolver.class);
        Integer primary = merges.findHead(owner);
        if (primary == null) throw new IllegalStateException("Cannot resolve merged allergy records");
        var result = includeLinkedCharts(caller, owner, primary, merges, visible, review);
        if (review != Review.WARNINGS && !result.complete()) {
            throw new IllegalStateException("Cannot resolve merged allergy records");
        }
        return result;
    }

    /** An inconsistent NKDA must not appear as reassurance on the profile or printout. */
    public static Allergy[] summary(LoggedInInfo caller, int owner, Allergy[] visible) {
        return summary(forReview(caller, owner, visible));
    }

    /** Filter only the displayed summary. Amendment forms need the complete review list. */
    public static Allergy[] summary(Allergy[] active) {
        return CarlosRxAllergyStatus.from(active).hasDrugAllergy() ? withoutNkda(active) : active;
    }

    /** Immutable display model for one active allergy row in the Rx sidebars. */
    public record SidebarEntry(
            String description,
            boolean nkda,
            String severity,
            String reaction,
            boolean severe,
            boolean nonDrug) {
    }

    /** Immutable display model for the active allergies sidebar fragments. */
    public record SidebarView(
            boolean complete,
            boolean nkdaConflict,
            List<SidebarEntry> entries,
            List<SidebarEntry> summaryEntries) {
    }

    /**
     * Builds the display model shared by both active allergy sidebars.
     *
     * @param active Allergy[] active allergy entries for the patient
     * @param complete boolean whether every linked chart could be reviewed
     * @return SidebarView immutable sidebar view for JSTL rendering
     */
    public static SidebarView sidebarView(Allergy[] active, boolean complete) {
        Allergy[] safeActive = active == null ? new Allergy[0] : active;
        CarlosRxAllergyStatus status = CarlosRxAllergyStatus.from(safeActive);
        boolean nkdaConflict = status.hasDrugAllergy() && status.nkdaCount() > 0;
        List<SidebarEntry> entries = Arrays.stream(safeActive)
                .map(CarlosRxAllergyWrite::toSidebarEntry)
                .toList();
        List<SidebarEntry> summaryEntries = Arrays.stream(summary(safeActive))
                .map(CarlosRxAllergyWrite::toSidebarEntry)
                .toList();
        return new SidebarView(complete, nkdaConflict, entries, summaryEntries);
    }

    private static SidebarEntry toSidebarEntry(Allergy entry) {
        String reaction = entry.getReaction();
        return new SidebarEntry(
                entry.getDescription(),
                CarlosRxAllergyStatus.isNkda(entry),
                entry.getSeverityOfReactionDesc(),
                reaction == null || reaction.isBlank() ? "" : reaction,
                "3".equals(entry.getSeverityOfReaction()),
                Boolean.TRUE.equals(entry.isNonDrug()));
    }

    private static Allergy[] withoutNkda(Allergy[] active) {
        return Arrays.stream(active).filter(entry -> !CarlosRxAllergyStatus.isNkda(entry)).toArray(Allergy[]::new);
    }

    private static Set<Integer> linkedCharts(DemographicMergeResolver merges, int primary) {
        var charts = new LinkedHashSet<Integer>();
        charts.add(primary);
        for (String child : merges.getTail(primary)) charts.add(Integer.valueOf(child));
        return charts;
    }

    // A reverse link can exist under two primaries. Only a unique forward path
    // to this primary can establish that the reactions belong here.
    private static boolean samePrimary(DemographicMergeResolver merges, Integer primary, int chart, Review review) {
        try {
            return primary.equals(merges.findHead(chart));
        } catch (RuntimeException unavailable) {
            if (review != Review.WARNINGS) throw unavailable;
            MiscUtils.getLogger().warn("Linked chart membership unavailable ({})", unavailable.getClass().getSimpleName());
            return false;
        }
    }

    private static Sidebar includeLinkedCharts(LoggedInInfo caller, int owner, Integer primary,
                                               DemographicMergeResolver merges, Allergy[] visible, Review review) {
        var charts = linkedCharts(merges, primary);
        var verified = new HashSet<Integer>();
        verified.add(owner);
        // The merged DAO may have returned rows before a chart was detached. Reuse those
        // rows only after verifying membership, even when no additional query is needed.
        var preloaded = new HashSet<Integer>();
        for (Allergy entry : visible) preloaded.add(entry.getDemographicNo());
        var entries = new ArrayList<>(Arrays.asList(visible));
        for (int chart : charts) {
            if (chart == owner || !samePrimary(merges, primary, chart, review)) continue;
            try {
                RxRequestedPatientAccess.requirePatient(SpringUtils.getBean(SecurityInfoManager.class),
                        caller, chart, "_allergy", "r");
                if (!preloaded.contains(chart)) {
                    var dao = SpringUtils.getBean(AllergyDao.class);
                    var rows = review == Review.HISTORY ? dao.findAllergies(chart) : dao.findActiveAllergies(chart);
                    rows.stream().filter(entry -> entry.getDemographicNo() == chart).forEach(entries::add);
                }
                verified.add(chart);
            } catch (RuntimeException unavailable) {
                if (review != Review.WARNINGS) throw unavailable;
                // One unavailable chart must not suppress reactions from any other readable chart.
                MiscUtils.getLogger().warn("Linked allergy review incomplete ({})", unavailable.getClass().getSimpleName());
            }
        }
        var current = linkedCharts(merges, primary);
        boolean ownerStable = current.contains(owner) && primary.equals(merges.findHead(owner));
        if (!ownerStable) {
            verified.retainAll(Set.of(owner));
        } else {
            verified.retainAll(current);
            // A new second parent need not change this primary's reverse links.
            verified.removeIf(chart -> chart != owner && !samePrimary(merges, primary, chart, review));
        }
        boolean droppedRows = entries.removeIf(entry -> !verified.contains(entry.getDemographicNo()));
        boolean complete = ownerStable && !droppedRows && verified.equals(charts) && charts.equals(current);
        if (!complete) entries.removeIf(CarlosRxAllergyStatus::isNkda);
        if (entries.size() > visible.length || !complete) entries.sort(AllergyAlerts.DISPLAY_ORDER);
        return new Sidebar(List.copyOf(entries), complete);
    }
}
