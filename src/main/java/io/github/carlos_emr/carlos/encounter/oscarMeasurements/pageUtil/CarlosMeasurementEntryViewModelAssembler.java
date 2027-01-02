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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.commn.dao.MeasurementCSSLocationDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementGroupDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementGroupStyleDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.MeasurementCSSLocation;
import io.github.carlos_emr.carlos.commn.model.MeasurementGroup;
import io.github.carlos_emr.carlos.commn.model.MeasurementGroupStyle;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.demographic.data.DemographicNameAgeString;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosMeasurementEntryViewModel.Row;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosMeasurementEntryViewModel.Settings;
import io.github.carlos_emr.carlos.managers.MeasurementManager;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpSession;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.text.MessageFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Assembles {@link CarlosMeasurementEntryViewModel} for {@code Measurements.jsp}.
 *
 * @since 2027-01-01
 */
@Component
public class CarlosMeasurementEntryViewModelAssembler {

    private static final String DEFAULT_CALENDAR_LANG = "calendar-en.js";
    private static final Set<String> ALLOWED_CALENDAR_LANGS = Set.of(
            "calendar-en.js", "calendar-es.js", "calendar-fr.js", "calendar-pl.js", "calendar-pt.js");
    private static final String RADIO_PREFIX = "Choose radio";
    private static final String STREAM_STYLESHEET_PREFIX = "StreamStyleSheet?cssfilename=";

    private final MeasurementGroupDao measurementGroupDao;
    private final MeasurementTypeDao measurementTypeDao;
    private final MeasurementDao measurementDao;
    private final MeasurementGroupStyleDao measurementGroupStyleDao;
    private final MeasurementCSSLocationDao measurementCSSLocationDao;
    private final MeasurementManager measurementManager;

    /**
     * Creates the assembler with injected measurement DAOs and manager.
     *
     * @param measurementGroupDao      MeasurementGroupDao group member lookup
     * @param measurementTypeDao       MeasurementTypeDao type definition lookup
     * @param measurementDao           MeasurementDao latest reading lookup
     * @param measurementGroupStyleDao MeasurementGroupStyleDao group style assignment lookup
     * @param measurementCSSLocationDao MeasurementCSSLocationDao style sheet file lookup
     * @param measurementManager       MeasurementManager decision-support template loader
     */
    public CarlosMeasurementEntryViewModelAssembler(MeasurementGroupDao measurementGroupDao,
                                                    MeasurementTypeDao measurementTypeDao,
                                                    MeasurementDao measurementDao,
                                                    MeasurementGroupStyleDao measurementGroupStyleDao,
                                                    MeasurementCSSLocationDao measurementCSSLocationDao,
                                                    MeasurementManager measurementManager) {
        this.measurementGroupDao = measurementGroupDao;
        this.measurementTypeDao = measurementTypeDao;
        this.measurementDao = measurementDao;
        this.measurementGroupStyleDao = measurementGroupStyleDao;
        this.measurementCSSLocationDao = measurementCSSLocationDao;
        this.measurementManager = measurementManager;
    }

    /**
     * Builds the immutable page model for a patient's measurement-entry popup.
     *
     * @param session   HttpSession current user session for issuing the submission token; may be {@code null}
     * @param user      LoggedInInfo signed-in provider context
     * @param patient   String canonical demographic identifier
     * @param groupName String configured measurement group name
     * @param locale    Locale request locale for calendar and prompt messages
     * @return CarlosMeasurementEntryViewModel immutable page model
     */
    public CarlosMeasurementEntryViewModel assemble(HttpSession session, LoggedInInfo user, String patient,
                                                    String groupName, Locale locale) {
        Locale effectiveLocale = locale != null ? locale : Locale.ENGLISH;
        int demographicNo = ConversionUtils.fromIntString(patient);
        String demo = demographicNo > 0 ? Integer.toString(demographicNo) : "";
        String patientNameAge = demo.isEmpty()
                ? ""
                : StringUtils.defaultString(DemographicNameAgeString.getInstance().getNameAgeString(user, demographicNo));
        String token = session == null
                ? ""
                : FormSubmissionGuard.issue(session, FormSubmissionGuard.Scope.ENCOUNTER_MEASUREMENTS, demo);
        String css = resolveCssPath(groupName);
        String dsHtml = StringUtils.defaultString(measurementManager.getDShtml(groupName));
        String calendarLang = resolveCalendarLang(effectiveLocale);
        String calculatorUrl = LocalAddress.of("/encounter/ViewCalculators").with("demo", demo).toString();
        List<Row> rows = buildRows(groupName, demographicNo, demo);

        String parentChangedPattern = LocaleUtils.getMessage(effectiveLocale,
                "encounter.oscarMeasurements.Measurements.msgParentChanged");
        String parentChangedMessage = MessageFormat.format(parentChangedPattern, patientNameAge);
        String unconfirmedMeasurement = LocaleUtils.getMessage(effectiveLocale,
                "oscarEncounter.measurements.confirmSubmission");
        return new CarlosMeasurementEntryViewModel(
                demo,
                groupName,
                patientNameAge,
                token,
                css,
                dsHtml,
                calendarLang,
                calculatorUrl,
                rows,
                new Settings(parentChangedMessage, unconfirmedMeasurement));
    }

    private String resolveCssPath(String groupName) {
        String cssLocation = null;
        for (MeasurementGroupStyle style : measurementGroupStyleDao.findByGroupName(groupName)) {
            MeasurementCSSLocation location = measurementCSSLocationDao.find(style.getCssId());
            if (location != null) {
                cssLocation = STREAM_STYLESHEET_PREFIX + location.getLocation();
            }
        }
        return cssLocation;
    }

    private List<Row> buildRows(String groupName, int demographicNo, String demo) {
        List<Row> rows = new ArrayList<>();
        for (MeasurementGroup groupMember : measurementGroupDao.findByName(groupName)) {
            List<String> instructions = new ArrayList<>();
            MeasurementType type = null;
            for (MeasurementType candidate : measurementTypeDao.findByTypeDisplayName(groupMember.getTypeDisplayName())) {
                instructions.add(candidate.getMeasuringInstruction());
                type = candidate;
            }
            if (type == null) {
                continue;
            }
            Measurement last = measurementDao.findLastEntered(demographicNo, type.getType());
            String instruction = StringUtils.defaultString(type.getMeasuringInstruction());
            boolean radioValue = instruction.startsWith(RADIO_PREFIX);
            List<String> radioOptions = radioValue
                    ? Arrays.stream(instruction.substring(RADIO_PREFIX.length()).split(","))
                            .map(String::trim)
                            .toList()
                    : List.of();
            String historyUrl = LocalAddress.of("/encounter/oscarMeasurements/SetupDisplayHistory")
                    .with("type", type.getType())
                    .with("demographicNo", demo)
                    .toString();
            rows.add(new Row(
                    type.getType(),
                    type.getTypeDisplayName(),
                    type.getTypeDescription(),
                    type.getValidation(),
                    instructions,
                    radioValue,
                    radioOptions,
                    last != null ? last.getDataField() : null,
                    last != null ? last.getMeasuringInstruction() : null,
                    last != null ? ConversionUtils.toDateString(last.getCreateDate()) : null,
                    last != null ? last.getComments() : null,
                    historyUrl));
        }
        return rows;
    }

    private static String resolveCalendarLang(Locale locale) {
        String configured = LocaleUtils.getMessage(locale, "global.javascript.calendar");
        return ALLOWED_CALENDAR_LANGS.contains(configured) ? configured : DEFAULT_CALENDAR_LANG;
    }
}
