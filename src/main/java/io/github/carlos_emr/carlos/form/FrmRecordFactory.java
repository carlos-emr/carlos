/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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


package io.github.carlos_emr.carlos.form;

import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import java.util.Arrays;
import java.util.Collections;
import java.util.Set;
import java.util.TreeSet;

/**
 * Factory for the active legacy {@link FrmRecord} implementations.
 *
 * <p>Only the three retained built-in clinical forms are instantiated directly through an explicit
 * {@code switch} without reflection. Retired form class suffixes remain listed in
 * {@link #RETIRED_FORM_CLASSES} so save endpoints can distinguish retired forms from unknown
 * names and return a clear explanation.</p>
 *
 * @since 2002-01-01
 */
public class FrmRecordFactory {

    /**
     * Whitelist of active form class name suffixes (the segment between "Frm" and "Record").
     */
    public static final Set<String> ALLOWED_FORM_CLASSES = Set.of(
            "CounsellorAssessment",
            "DischargeSummary",
            "ReceptionAssessment"
    );

    /**
     * Retired legacy form class name suffixes retained so stale save submissions receive an
     * explanation via {@code RemovedForms} instead of a bare 400 error.
     */
    public static final Set<String> RETIRED_FORM_CLASSES =
            Collections.unmodifiableSortedSet(new TreeSet<>(Arrays.asList(
                    "2MinWalk",
                    "AdfV2",
                    "Alpha",
                    "Annual",
                    "AnnualV2",
                    "BCAR",
                    "BCAR2007",
                    "BCAR2012",
                    "BCAR2020",
                    "BCBirthSumMo2008",
                    "BCBrithSumMo",
                    "BCClientChartChecklist",
                    "BCHP",
                    "BCINR",
                    "BCNewBorn",
                    "BCNewBorn2008",
                    "CESD",
                    "Caregiver",
                    "Consultant",
                    "CostQuestionnaire",
                    "Counseling",
                    "Falls",
                    "GripStrength",
                    "Growth0_36",
                    "GrowthChart",
                    "HomeFalls",
                    "ImmunAllergy",
                    "IntakeInfo",
                    "InternetAccess",
                    "Invoice",
                    "LabReq",
                    "LabReq07",
                    "LabReq10",
                    "LateLifeFDIDisability",
                    "LateLifeFDIFunction",
                    "MMSE",
                    "MentalHealth",
                    "MentalHealthForm1",
                    "MentalHealthForm14",
                    "MentalHealthForm42",
                    "PalliativeCare",
                    "PeriMenopausal",
                    "PositionHazard",
                    "RhImmuneGlobulin",
                    "SF36",
                    "SF36Caregiver",
                    "SatisfactionScale",
                    "SelfAdministered",
                    "SelfAssessment",
                    "SelfEfficacy",
                    "SelfManagement",
                    "TreatmentPref",
                    "chf"
            )));

    /**
     * Returns whether {@code which} identifies a retired legacy form class suffix.
     *
     * @param which String candidate form class suffix; may be {@code null}
     * @return boolean {@code true} if {@code which} is in {@link #RETIRED_FORM_CLASSES}
     */
    public static boolean isRetired(String which) {
        return which != null && RETIRED_FORM_CLASSES.contains(which);
    }

    /**
     * Instantiates the {@link FrmRecord} subclass identified by {@code which}.
     *
     * <p>{@code which} must be a member of {@link #ALLOWED_FORM_CLASSES}; any other value
     * (including {@code null} and retired names) is rejected and {@code null} is returned.</p>
     *
     * @param which String the form class name suffix (the part between "Frm" and "Record")
     * @return FrmRecord the instantiated record, or {@code null} if {@code which} is not active
     */
    @SuppressWarnings("rawtypes")
    public FrmRecord factory(String which) {
        if (which == null || !ALLOWED_FORM_CLASSES.contains(which)) {
            MiscUtils.getLogger().warn("Rejected disallowed form class name: {}", LogSafe.sanitize(which));
            return null;
        }
        return switch (which) {
            case "CounsellorAssessment" -> new FrmCounsellorAssessmentRecord();
            case "DischargeSummary" -> new FrmDischargeSummaryRecord();
            case "ReceptionAssessment" -> new ClinicalForm(ClinicalForms.RECEPTION_ASSESSMENT);
            default -> null;
        };
    }
}
