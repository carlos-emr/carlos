/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */


package io.github.carlos_emr.carlos.encounter.pageUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsTemporalReadService;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData.Prescription;
import io.github.carlos_emr.carlos.provider.web.CppPreferencesUIBean;
import io.github.carlos_emr.carlos.util.DateUtils;

/**
 * The order and the dates of a patient's medications in the chart: the medication panel of the eChart and the
 * ChartSpace block list them alike.
 *
 * @since 2026-12-29
 */
public final class ChartMedications {

    private ChartMedications() {
    }

    private static String startDateDisplay(CdsTemporalReadService medicationDates, Prescription medication, Locale locale) {
        if (medication.getCdsCurrentness() == null) return DateUtils.formatDate(medication.getRxDate(), locale);
        return medicationDates.medicationStart(medication.getDrugId(), medication.getRxDate(),
                medication.getStartDateUnknown()).display();
    }

    /**
     * The dates a provider's CPP preferences add after a medication's name: {@code " Start Date:..."}
     * and, for a medication that is not long-term, {@code " End Date:..."}. Empty when the
     * preferences add neither. Shared with ChartSpace's Medications box (#4349).
     *
     * @param medicationDates the CDS-aware start date reader
     * @param medication      the medication
     * @param locale          the date format's locale
     * @param prefsBean       the provider's CPP preferences; {@code null} adds nothing
     * @return the text to append, starting with a space, or empty
     */
    public static String preferenceDates(CdsTemporalReadService medicationDates, Prescription medication, Locale locale,
                                         CppPreferencesUIBean prefsBean) {
        String dates = "";
        if (prefsBean != null && "on".equals(prefsBean.getMedicationStartDate())) {
            dates += " Start Date:" + startDateDisplay(medicationDates, medication, locale);
        }
        if (prefsBean != null && "on".equals(prefsBean.getMedicationEndDate()) && !medication.isLongTerm()) {
            dates += " End Date:" + (medication.getCdsCurrentness() != null && medication.getEndDate() == null
                    ? "Unknown" : DateUtils.formatDate(medication.getEndDate(), locale));
        }
        return dates;
    }

    /**
     * Determines whether a prescription is considered active for display purposes.
     *
     * <p>A drug is active if it is current and not archived, or if it is long-term.
     * This definition is shared between {@link #stablePartitionActiveFirst(List)}
     * and the CSS class assignment in {@code EctDisplayRxController.getClassColour}.</p>
     *
     * <p><b>Note:</b> This method does not filter archived long-term drugs — it will
     * return {@code true} for a drug that is long-term even if archived. In
     * {@code EctDisplayRxController.getInfo}, archived drugs are filtered during iteration <em>after</em>
     * the {@code stablePartitionActiveFirst} call and are therefore not displayed.
     * If using this method in other contexts, additional checks (for example,
     * {@code !drug.isArchived()}) may be required to exclude archived items.</p>
     *
     * @param drug Prescription the prescription to evaluate
     * @return boolean {@code true} if the drug is considered active
     */
    static boolean isActiveDrug(Prescription drug) {
        return (!drug.isArchived() && drug.isCurrent()) || drug.isLongTerm();
    }

    /**
     * Reorders {@code drugs} in-place so that active prescriptions come first,
     * preserving the original relative order within each group (stable partition).
     *
     * <p>Calls {@link #isActiveDrug(Prescription)} exactly once per element
     * (O(n)), avoiding the repeated {@link java.util.GregorianCalendar} allocations
     * that would occur if the same check were used inside a sort comparator.</p>
     *
     * @param drugs List the mutable list of prescriptions to reorder
     */
    public static void stablePartitionActiveFirst(List<Prescription> drugs) {
        List<Prescription> active = new ArrayList<>(drugs.size());
        List<Prescription> inactive = new ArrayList<>(drugs.size());
        for (Prescription drug : drugs) {
            if (isActiveDrug(drug)) {
                active.add(drug);
            } else {
                inactive.add(drug);
            }
        }
        drugs.clear();
        drugs.addAll(active);
        drugs.addAll(inactive);
    }
}
