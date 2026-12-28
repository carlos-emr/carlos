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
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.function.BooleanSupplier;

/** Both Rx interfaces share the patient record and must check NKDA under the same lock. */
public final class CarlosRxAllergyWrite {
    private CarlosRxAllergyWrite() {}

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
            Allergy[] active = includeLinkedCharts(caller, owner, primary, merges, patient.getActiveAllergies(), false);
            Allergy[] remaining = Arrays.stream(active)
                    .filter(entry -> replacing == null || !replacing.equals(entry.getId()))
                    .toArray(Allergy[]::new);
            return CarlosRxAllergyStatus.from(remaining).canReactivate(incoming) && write.getAsBoolean();
        }));
    }

    /** Expand the authorized owner's list for the reaction form, including legacy nested merges. */
    public static Allergy[] forReview(LoggedInInfo caller, int owner, Allergy[] visible) {
        return readLinkedCharts(caller, owner, visible, false);
    }

    /** Only the informational sidebar can show a partial list. Checks and edits need the full review. */
    public record Sidebar(java.util.List<Allergy> records, boolean complete) {
        public Allergy[] entries() {
            return records.toArray(Allergy[]::new);
        }
    }

    /**
     * Returns the merged review for display. On access or merge-resolution failure only the
     * supplied reactions remain, without NKDA. A caller must warn when {@code complete} is false.
     */
    public static Sidebar forSidebar(LoggedInInfo caller, int owner, Allergy[] visible) {
        try {
            return new Sidebar(java.util.List.of(forReview(caller, owner, visible)), true);
        } catch (SecurityException | IllegalStateException unavailable) {
            // A linked chart is inaccessible or the merge cannot be resolved. Keep the known
            // reactions visible, but never assert NKDA from an incomplete list.
            return new Sidebar(java.util.List.of(withoutNkda(visible)), false);
        }
    }

    /** Keep archived entries available for owner review, separate from active warnings. */
    public static Allergy[] history(LoggedInInfo caller, int owner, Allergy[] visible) {
        return readLinkedCharts(caller, owner, visible, true);
    }

    private static Allergy[] readLinkedCharts(LoggedInInfo caller, int owner, Allergy[] visible, boolean includeArchived) {
        var merges = SpringUtils.getBean(DemographicMergeResolver.class);
        Integer primary = merges.findHead(owner);
        Allergy[] result = includeLinkedCharts(caller, owner, primary, merges, visible, includeArchived);
        // A merge into another primary while reading the tail can leave out that primary's
        // allergies. The sidebar may show known reactions, but cannot assert a complete review.
        if (!java.util.Objects.equals(primary, merges.findHead(owner))) {
            throw new IllegalStateException("Primary chart changed during allergy review");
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

    private static Allergy[] withoutNkda(Allergy[] active) {
        return Arrays.stream(active).filter(entry -> !CarlosRxAllergyStatus.isNkda(entry)).toArray(Allergy[]::new);
    }

    private static Allergy[] includeLinkedCharts(LoggedInInfo caller, int owner, Integer primary,
                                                  DemographicMergeResolver merges, Allergy[] visible,
                                                  boolean includeArchived) {
        if (primary == null) throw new IllegalStateException("Cannot resolve merged allergy records");
        // A chart can join the group between the initial DAO read and this membership lookup.
        // Only skip linked charts whose rows were actually returned by the merged DAO.
        var additional = new LinkedHashSet<Integer>();
        additional.add(primary);
        for (String child : merges.getTail(primary)) additional.add(Integer.valueOf(child));
        additional.remove(owner);
        if (additional.isEmpty()) return visible;
        for (Allergy entry : visible) additional.remove(entry.getDemographicNo());
        // The DAO already applied the display order for the owner's entire result.
        if (additional.isEmpty()) return visible;
        var entries = new ArrayList<>(Arrays.asList(visible));
        for (int chart : additional) {
            RxRequestedPatientAccess.requirePatient(SpringUtils.getBean(SecurityInfoManager.class),
                    caller, chart, "_allergy", "r");
            var dao = SpringUtils.getBean(AllergyDao.class);
            (includeArchived ? dao.findAllergies(chart) : dao.findActiveAllergies(chart)).stream()
                    .filter(entry -> entry.getDemographicNo() == chart).forEach(entries::add);
        }
        // Each DAO result is ordered separately. Re-establish that order across the whole chart.
        entries.sort(AllergyAlerts.DISPLAY_ORDER);
        return entries.toArray(Allergy[]::new);
    }
}
