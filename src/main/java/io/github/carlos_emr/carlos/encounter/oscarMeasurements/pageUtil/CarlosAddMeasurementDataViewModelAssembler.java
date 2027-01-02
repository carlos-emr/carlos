/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.Validations;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementFlowSheet;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypeBeanHandler;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypesBean;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementsDataBeanHandler;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementsDataBeanHandler.EntryRow;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosAddMeasurementDataViewModel.MeasurementRow;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosAddMeasurementDataViewModel.SavedSummary;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosAddMeasurementDataViewModel.SelectOption;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosAddMeasurementDataViewModel.Settings;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.MeasurementDropdownOptions;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Assembles {@link CarlosAddMeasurementDataViewModel} for {@code AddMeasurementData.jsp}.
 *
 * @since 2027-01-02
 */
@Component
public class CarlosAddMeasurementDataViewModelAssembler {

    private static final Set<String> ALLOWED_CALENDAR_LANGS = Set.of(
            "calendar-en.js", "calendar-es.js", "calendar-fr.js", "calendar-pl.js", "calendar-pt.js");

    private final DemographicManager demographicManager;
    private final EctMeasurementTypeBeanHandler measurementTypeBeanHandler;

    /**
     * Creates the add-measurement view model assembler.
     *
     * @param demographicManager         DemographicManager for formatting the patient name and age label
     * @param measurementTypeBeanHandler EctMeasurementTypeBeanHandler for resolving measurement entry rules
     */
    public CarlosAddMeasurementDataViewModelAssembler(DemographicManager demographicManager,
                                                      EctMeasurementTypeBeanHandler measurementTypeBeanHandler) {
        this.demographicManager = demographicManager;
        this.measurementTypeBeanHandler = measurementTypeBeanHandler;
    }

    /**
     * Builds the view model for entering measurements or viewing/deleting a saved reading.
     *
     * @param request    HttpServletRequest current request
     * @param user       LoggedInInfo authenticated caller
     * @param locale     Locale active user locale
     * @param mFlowsheet MeasurementFlowSheet resolved by the controller, or {@code null} when absent
     * @return CarlosAddMeasurementDataViewModel immutable view model
     */
    public CarlosAddMeasurementDataViewModel assemble(HttpServletRequest request,
                                                      LoggedInInfo user,
                                                      Locale locale,
                                                      MeasurementFlowSheet mFlowsheet) {
        String demographicNo = request.getParameter("demographic_no");
        int demoId = Integer.parseInt(demographicNo);
        String id = request.getParameter("id");
        boolean readOnly = id != null;
        String[] measurements = request.getParameterValues("measurement");
        String templateName = request.getParameter("template");

        EctMeasurementsDataBeanHandler.EntryForm entries =
                EctMeasurementsDataBeanHandler.getEntryForm(measurements, measurementTypeBeanHandler);
        List<EntryRow> entryRows = entries.rows();
        List<String> unavailable = entries.unavailable();

        String prevDate = UtilDateUtilities.getToday("yyyy-MM-dd H:mm");
        String val = "";
        String comment = "";
        String saveAction = "/encounter/Measurements";
        Measurement saved = null;
        SavedSummary savedSummary = null;

        if (readOnly) {
            saveAction = "/encounter/oscarMeasurements/DeleteData";
            if (measurements != null && measurements.length == 1) {
                saved = EctMeasurementsDataBeanHandler.getSavedReading(id, demoId, measurements[0]);
            }
            if (saved != null) {
                prevDate = ConversionUtils.toTimestampString(saved.getDateObserved());
                val = StringUtils.defaultString(saved.getDataField());
                comment = StringUtils.defaultString(saved.getComments());
                if (entryRows.isEmpty()) {
                    savedSummary = new SavedSummary(
                            StringUtils.defaultString(saved.getType()),
                            StringUtils.defaultString(prevDate),
                            val,
                            StringUtils.defaultString(saved.getMeasuringInstruction()),
                            comment);
                }
            }
        }

        boolean showForm = readOnly ? saved != null : !entryRows.isEmpty();
        String masterDateValue = StringUtils.defaultString(prevDate);
        int masterDateIndex = entryRows.size();
        boolean showMasterDate = showForm && masterDateIndex > 1;
        int calendarCount = showMasterDate ? masterDateIndex + 1 : masterDateIndex;

        String formSubmissionToken = "";
        if (showForm && !readOnly) {
            formSubmissionToken = FormSubmissionGuard.issue(
                    request.getSession(), FormSubmissionGuard.Scope.ENCOUNTER_MEASUREMENTS, String.valueOf(demoId));
        }

        EctMeasurementsForm ectMeasurementsForm = (EctMeasurementsForm) request.getAttribute("EctMeasurementsForm");
        List<MeasurementRow> rows = new ArrayList<>();
        for (int ctr = 0; ctr < entryRows.size(); ctr++) {
            EntryRow row = entryRows.get(ctr);
            int sourceIndex = row.sourceIndex();
            String measurement = measurements[sourceIndex];
            Map<String, String> h2 = mFlowsheet != null ? mFlowsheet.getMeasurementFlowSheetInfo(measurement) : null;
            EctMeasurementTypesBean mtypeBean = row.type();
            Validations validations = row.validations();

            if (ectMeasurementsForm != null && !ectMeasurementsForm.isEmpty()) {
                prevDate = (String) ectMeasurementsForm.getValue("date-" + sourceIndex);
                val = (String) ectMeasurementsForm.getValue("inputValue-" + sourceIndex);
                comment = (String) ectMeasurementsForm.getValue("comments-" + sourceIndex);
            }

            boolean dropdown = false;
            boolean legacyValue = false;
            List<SelectOption> options = List.of();
            if (validations != null && validations.getRegularExp() != null
                    && (validations.getRegularExp().contains("|") || "Yes".equals(validations.getRegularExp()))) {
                dropdown = true;
                List<String> rawOptions = MeasurementDropdownOptions.forValidation(validations);
                legacyValue = MeasurementDropdownOptions.isLegacyValue(rawOptions, val);
                List<SelectOption> built = new ArrayList<>(rawOptions.size());
                for (String option : rawOptions) {
                    built.add(new SelectOption(option, option, option != null && option.equals(val)));
                }
                options = built;
            } else if (validations != null && validations.getName() != null
                    && validations.getName().startsWith("Integer")
                    && validations.getMinValue() != null && validations.getMaxValue() != null) {
                dropdown = true;
                int min = validations.getMinValue().intValue();
                int max = validations.getMaxValue().intValue();
                List<SelectOption> built = new ArrayList<>();
                for (int v = min; v <= max; v++) {
                    String option = Integer.toString(v);
                    built.add(new SelectOption(option, option, option.equals(val)));
                }
                options = built;
            }

            rows.add(new MeasurementRow(
                    ctr,
                    measurement,
                    StringUtils.defaultString(mtypeBean.getType()),
                    StringUtils.defaultString(mtypeBean.getTypeDisplayName()),
                    StringUtils.defaultString(mtypeBean.getValidation()),
                    StringUtils.defaultString(mtypeBean.getMeasuringInstrc()),
                    h2 != null ? StringUtils.defaultString(h2.get("value_name")) : "",
                    StringUtils.defaultString(prevDate),
                    StringUtils.defaultString(val),
                    StringUtils.defaultString(comment),
                    dropdown,
                    options,
                    legacyValue));
        }

        String unconfirmed = LocaleUtils.getMessage(locale, "oscarEncounter.measurements.confirmSubmission");
        if (unconfirmed == null) {
            unconfirmed = "";
        }

        return new CarlosAddMeasurementDataViewModel(
                demographicNo,
                CarlosTemplateFlowsheetPrintViewModelAssembler.formatPatientNameAge(
                        demographicManager, user, demographicNo),
                StringUtils.defaultString(templateName),
                StringUtils.defaultString(id),
                readOnly,
                showForm,
                saveAction,
                formSubmissionToken,
                entryRows.size(),
                showMasterDate,
                masterDateIndex,
                masterDateValue,
                resolveCalendarLang(locale),
                unavailable,
                savedSummary,
                rows,
                new Settings(readOnly, entryRows.size(), calendarCount, unconfirmed));
    }

    private static String resolveCalendarLang(Locale locale) {
        String candidate = LocaleUtils.getMessage(locale, "global.javascript.calendar");
        return candidate != null && ALLOWED_CALENDAR_LANGS.contains(candidate) ? candidate : "calendar-en.js";
    }
}
