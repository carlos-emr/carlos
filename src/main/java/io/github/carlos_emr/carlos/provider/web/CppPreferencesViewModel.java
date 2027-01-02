/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/provider/cpp_preferences.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.provider.web;

import java.util.List;

/**
 * Immutable view model for {@code provider/cpp_preferences.jsp}.
 *
 * @param enableName    form field name for enabling custom CPP eChart
 * @param enableChecked whether custom CPP eChart is enabled
 * @param sections      ordered CPP preference rows matching the legacy form layout
 * @since 2027-01-01
 */
public record CppPreferencesViewModel(
        String enableName,
        boolean enableChecked,
        List<Section> sections) {

    /** Creates an immutable copy of section rows. */
    public CppPreferencesViewModel {
        sections = List.copyOf(sections);
    }

    /**
     * One row of the CPP preferences table.
     *
     * @param titleKey   message bundle key for the row label
     * @param selectName form field name for the position or display selector
     * @param options    selectable options with current selection state
     * @param checkboxes optional detail checkboxes displayed below the selector
     */
    public record Section(
            String titleKey,
            String selectName,
            List<Option> options,
            List<Checkbox> checkboxes) {

        /** Creates immutable copies of options and checkboxes. */
        public Section {
            options = List.copyOf(options);
            checkboxes = List.copyOf(checkboxes);
        }
    }

    /**
     * One {@code <option>} element for a CPP position or display selector.
     *
     * @param label    display text matching legacy {@link CppPreferencesUIBean} labels
     * @param value    option value submitted in the form
     * @param selected whether this option is currently selected
     */
    public record Option(String label, String value, boolean selected) {
    }

    /**
     * One checkbox displayed below a CPP section selector.
     *
     * @param labelKey message bundle key for the checkbox text
     * @param name     form field name submitted when checked
     * @param checked  whether the checkbox is currently checked
     */
    public record Checkbox(String labelKey, String name, boolean checked) {
    }

    /**
     * Builds the immutable page view model from loaded {@link CppPreferencesUIBean} state.
     *
     * @param bean CppPreferencesUIBean populated via {@link CppPreferencesUIBean#loadValues()}
     * @return CppPreferencesViewModel immutable view model
     */
    public static CppPreferencesViewModel from(CppPreferencesUIBean bean) {
        return new CppPreferencesViewModel(
                CppPreferencesUIBean.ENABLE,
                isOn(bean.getEnable()),
                List.of(
                        new Section("encounter.socHistory.title", CppPreferencesUIBean.SOCIAL_HISTORY_POS,
                                positionOptions(bean.getSocialHxPosition()),
                                List.of(
                                        checkbox("provider.cppPrefs.showStartDate", CppPreferencesUIBean.SOC_HX_START_DATE, bean.getSocialHxStartDate()),
                                        checkbox("provider.cppPrefs.showResolutionDate", CppPreferencesUIBean.SOC_HX_RES_DATE, bean.getSocialHxResDate()))),
                        new Section("encounter.medHistory.title", CppPreferencesUIBean.MEDICAL_HISTORY_POS,
                                positionOptions(bean.getMedicalHxPosition()),
                                List.of(
                                        checkbox("provider.cppPrefs.showStartDate", CppPreferencesUIBean.MED_HX_START_DATE, bean.getMedHxStartDate()),
                                        checkbox("provider.cppPrefs.showResolutionDate", CppPreferencesUIBean.MED_HX_RES_DATE, bean.getMedHxResDate()),
                                        checkbox("provider.cppPrefs.showTreatment", CppPreferencesUIBean.MED_HX_TREATMENT, bean.getMedHxTreatment()),
                                        checkbox("provider.cppPrefs.showProcedureDate", CppPreferencesUIBean.MED_HX_PROCEDURE_DATE, bean.getMedHxProcedureDate()))),
                        new Section("encounter.onGoing.title", CppPreferencesUIBean.ONGOING_CONCERNS_POS,
                                positionOptions(bean.getOngoingConcernsPosition()),
                                List.of(
                                        checkbox("provider.cppPrefs.showStartDate", CppPreferencesUIBean.ONGOING_START_DATE, bean.getOngoingConcernsStartDate()),
                                        checkbox("provider.cppPrefs.showResolutionDate", CppPreferencesUIBean.ONGOING_RES_DATE, bean.getOngoingConcernsResDate()),
                                        checkbox("provider.cppPrefs.showProblemStatus", CppPreferencesUIBean.ONGOING_PROBLEM_STATUS, bean.getOngoingConcernsProblemStatus()))),
                        new Section("encounter.reminders.title", CppPreferencesUIBean.REMINDERS_POS,
                                positionOptions(bean.getRemindersPosition()),
                                List.of(
                                        checkbox("provider.cppPrefs.showStartDate", CppPreferencesUIBean.REMINDERS_START_DATE, bean.getRemindersStartDate()),
                                        checkbox("provider.cppPrefs.showResolutionDate", CppPreferencesUIBean.REMINDERS_RES_DATE, bean.getRemindersResDate()))),
                        new Section("encounter.Preventions.title", CppPreferencesUIBean.PREVENTIONS_DSP,
                                displayOptions(bean.getPreventionsDisplay()), List.of()),
                        new Section("provider.cppPrefs.diseaseRegistry", CppPreferencesUIBean.DX_REGISTRY_DSP,
                                displayOptions(bean.getDxRegistryDisplay()), List.of()),
                        new Section("encounter.Index.msgForms", CppPreferencesUIBean.FORMS_DSP,
                                displayOptions(bean.getFormsDisplay()), List.of()),
                        new Section("global.eForms", CppPreferencesUIBean.EFORMS_DSP,
                                displayOptions(bean.getEformsDisplay()), List.of()),
                        new Section("encounter.Index.msgDocuments", CppPreferencesUIBean.DOCUMENTS_DSP,
                                displayOptions(bean.getDocumentsDisplay()), List.of()),
                        new Section("encounter.LeftNavBar.Labs", CppPreferencesUIBean.LABS_DSP,
                                displayOptions(bean.getLabsDisplay()), List.of()),
                        new Section("encounter.Index.measurements", CppPreferencesUIBean.MEASUREMENTS_DSP,
                                displayOptions(bean.getMeasurementsDisplay()), List.of()),
                        new Section("encounter.oscarConsultationRequest.ConsultChoice.msgTitle", CppPreferencesUIBean.CONSULTATIONS_DSP,
                                displayOptions(bean.getConsultationsDisplay()), List.of()),
                        new Section("encounter.Index.msgHRMDocuments", CppPreferencesUIBean.HRM_DSP,
                                displayOptions(bean.getHrmDisplay()), List.of()),
                        new Section("encounter.NavBar.Allergy", CppPreferencesUIBean.ALLERGIES_DSP,
                                displayOptions(bean.getAllergiesDisplay()),
                                List.of(
                                        checkbox("provider.cppPrefs.showStartDate", CppPreferencesUIBean.ALLERGY_START_DATE, bean.getAllergyStartDate()),
                                        checkbox("provider.cppPrefs.showSeverity", CppPreferencesUIBean.ALLERGY_SEVERITY, bean.getAllergySeverity()))),
                        new Section("encounter.NavBar.Medications", CppPreferencesUIBean.MEDICATIONS_DSP,
                                displayOptions(bean.getMedicationsDisplay()),
                                List.of(
                                        checkbox("provider.cppPrefs.showStartDate", CppPreferencesUIBean.MEDICATION_START_DATE, bean.getMedicationStartDate()),
                                        checkbox("provider.cppPrefs.showEndDate", CppPreferencesUIBean.MEDICATION_END_DATE, bean.getMedicationEndDate()),
                                        checkbox("provider.cppPrefs.showQty", CppPreferencesUIBean.MEDICATION_QTY, bean.getMedicationQty()),
                                        checkbox("provider.cppPrefs.showRepeats", CppPreferencesUIBean.MEDICATION_REPEATS, bean.getMedicationRepeats()))),
                        new Section("encounter.NavBar.OtherMeds", CppPreferencesUIBean.OTHER_MEDS_DSP,
                                displayOptions(bean.getOtherMedsDisplay()),
                                List.of(
                                        checkbox("provider.cppPrefs.showStartDate", CppPreferencesUIBean.OTHER_MEDS_START_DATE, bean.getOtherMedsStartDate()),
                                        checkbox("provider.cppPrefs.showResolutionDate", CppPreferencesUIBean.OTHER_MEDS_RES_DATE, bean.getOtherMedsResDate()))),
                        new Section("encounter.riskFactors.title", CppPreferencesUIBean.RISK_FACTORS_DSP,
                                displayOptions(bean.getRiskFactorsDisplay()),
                                List.of(
                                        checkbox("provider.cppPrefs.showStartDate", CppPreferencesUIBean.RISK_FACTORS_START_DATE, bean.getRiskFactorsStartDate()),
                                        checkbox("provider.cppPrefs.showResolutionDate", CppPreferencesUIBean.RISK_FACTORS_RES_DATE, bean.getRiskFactorsResDate()))),
                        new Section("encounter.famHistory.title", CppPreferencesUIBean.FAMILY_HISTORY_DSP,
                                displayOptions(bean.getFamilyHxDisplay()),
                                List.of(
                                        checkbox("provider.cppPrefs.showStartDate", CppPreferencesUIBean.FAMILY_HISTORY_START_DATE, bean.getFamilyHistoryStartDate()),
                                        checkbox("provider.cppPrefs.showResolutionDate", CppPreferencesUIBean.FAMILY_HISTORY_RES_DATE, bean.getFamilyHistoryResDate()),
                                        checkbox("provider.cppPrefs.showTreatment", CppPreferencesUIBean.FAMILY_HISTORY_TREATMENT, bean.getFamilyHistoryTreatment()),
                                        checkbox("provider.cppPrefs.showRelationship", CppPreferencesUIBean.FAMILY_HISTORY_RELATIONSHIP, bean.getFamilyHistoryRelationship()))),
                        new Section("encounter.NavBar.unresolvedIssues", CppPreferencesUIBean.UNRESOLVED_ISSUES_DSP,
                                displayOptions(bean.getUnresolvedIssuesDisplay()), List.of()),
                        new Section("encounter.NavBar.resolvedIssues", CppPreferencesUIBean.RESOLVED_ISSUES_DSP,
                                displayOptions(bean.getResolvedIssuesDisplay()), List.of()),
                        new Section("global.episode", CppPreferencesUIBean.EPISODES_DSP,
                                displayOptions(bean.getEpisodesDisplay()), List.of())));
    }

    private static List<Option> positionOptions(String currentValue) {
        return List.of(
                new Option("Hide", "", "".equals(currentValue)),
                new Option("Row 1, Column 1", "R1I1", "R1I1".equals(currentValue)),
                new Option("Row 1, Column 2", "R1I2", "R1I2".equals(currentValue)),
                new Option("Row 2, Column 1", "R2I1", "R2I1".equals(currentValue)),
                new Option("Row 2, Column 2", "R2I2", "R2I2".equals(currentValue)));
    }

    private static List<Option> displayOptions(String currentValue) {
        return List.of(
                new Option("Hide", "", "".equals(currentValue)),
                new Option("Show", "SHOW", "SHOW".equals(currentValue)));
    }

    private static Checkbox checkbox(String labelKey, String name, String currentValue) {
        return new Checkbox(labelKey, name, isOn(currentValue));
    }

    private static boolean isOn(String currentValue) {
        return "on".equals(currentValue);
    }
}
