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


// form_class - a part of class name
// c_lastVisited, formId - if the form has multiple pages
package io.github.carlos_emr.carlos.eform.util;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Properties;

import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.StringUtils;

import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.forms.FormGrowth0To36Dao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.form.model.FormGrowth0To36;
import io.github.carlos_emr.carlos.form.model.Growth0To36Measurement;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import io.github.carlos_emr.carlos.encounter.data.EctFormData;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;

public final class EFormPrintPDFUtil {
    private static final String HEAD_CIRCUMFERENCE_GRAPH = "HEAD_CIRC";
    private static final String LENGTH_GRAPH = "LENGTH";

    /** Heading of the notice shown when a growth graph cannot be drawn. */
    public static final String NOTICE_TITLE_KEY = "eform.growthChart.title";
    static final String UNKNOWN_TYPE_KEY = "eform.growthChart.unknownType";
    static final String NO_PATIENT_KEY = "eform.growthChart.noPatient";
    static final String NO_BIRTH_DATE_KEY = "eform.growthChart.noBirthDate";
    static final String NO_BIRTH_DATE_ADVICE_KEY = "eform.growthChart.noBirthDateAdvice";
    static final String NO_CHART_FOR_SEX_KEY = "eform.growthChart.noChartForSex";
    static final String NOTHING_CHANGED_KEY = "eform.growthChart.nothingChanged";

    /**
     * What the Rourke eForm's script asks for when the patient's recorded sex is neither M nor F:
     * it builds the chart name as {@code "GrowthChartRourke2009" + getBoyGirl() + "s..."}, and
     * {@code getBoyGirl()} returns nothing for any other value. No such file exists anywhere.
     */
    private static final String ROURKE_TEMPLATE_WITHOUT_SEX = "GrowthChartRourke2009undefined";

    /**
     * Collects what a growth graph plots for one patient: the measurements typed into the posted
     * Rourke eForm, the patient's latest Growth 0-36 form, and their stored height and weight
     * measurements, each slotted by the patient's age on the day it was taken.
     *
     * <p>Age is counted from the date of birth on the patient's record, so there is no graph
     * without one. That, an unknown patient and a graph type CARLOS does not draw are reported as
     * {@link GrowthGraphUnavailableException}, which the caller turns into a page the clinician can
     * read; each used to be a {@code NullPointerException} and a 500.</p>
     *
     * @param loggedInInfo LoggedInInfo the caller, for the patient lookup
     * @param full_props   Properties the posted form fields, with {@code demographic_no} (a whole
     *                     number) and {@code __graphType} ({@code LENGTH} or {@code HEAD_CIRC})
     * @param demographicManager DemographicManager used to load the patient record
     * @param measurementDao MeasurementDao used to load stored height and weight measurements
     * @param formGrowth0To36Dao FormGrowth0To36Dao used to load the patient's latest Growth 0-36 form
     * @return Properties the values to plot and print, never {@code null}
     * @throws GrowthGraphUnavailableException if the graph type is not one CARLOS draws, the
     *                                         form could not choose the boys' or the girls' chart,
     *                                         the patient is not on file, or the record has no
     *                                         complete date of birth
     */
    public static Properties getFrmRourkeGraph(LoggedInInfo loggedInInfo, Properties full_props,
                                               DemographicManager demographicManager, MeasurementDao measurementDao,
                                               FormGrowth0To36Dao formGrowth0To36Dao) {
        String graphType = full_props.getProperty("__graphType");
        if (!LENGTH_GRAPH.equals(graphType) && !HEAD_CIRCUMFERENCE_GRAPH.equals(graphType)) {
            throw new GrowthGraphUnavailableException(HttpServletResponse.SC_BAD_REQUEST, UNKNOWN_TYPE_KEY, null);
        }
        String template = full_props.getProperty("__template");
        if (template != null && template.trim().startsWith(ROURKE_TEMPLATE_WITHOUT_SEX)) {
            // Otherwise the PDF servlet would report "GrowthChartRourke2009undefineds0_24m.pdf" as
            // a file for an administrator to upload. The WHO charts exist for boys and girls only.
            throw new GrowthGraphUnavailableException(
                    HttpServletResponse.SC_CONFLICT, NO_CHART_FOR_SEX_KEY, NOTHING_CHANGED_KEY);
        }
        Integer demographicNo = Integer.valueOf(full_props.getProperty("demographic_no"));

        Demographic demographic = demographicManager.getDemographic(loggedInInfo, demographicNo);
        if (demographic == null) {
            throw new GrowthGraphUnavailableException(HttpServletResponse.SC_NOT_FOUND, NO_PATIENT_KEY, null);
        }
        Date dob = birthDate(demographic);
        if (dob == null) {
            // 409: nothing is wrong with the request; the record it names cannot be charted yet.
            throw new GrowthGraphUnavailableException(
                    HttpServletResponse.SC_CONFLICT, NO_BIRTH_DATE_KEY, NO_BIRTH_DATE_ADVICE_KEY);
        }

        String[] names = {"baby_name", "birthday", "birth_length", "birth_wt", "head_circ",
                "visit_date_1w", "visit_date_2w", "visit_date_1m", "visit_date_2m", "visit_date_4m", "visit_date_6m",
                "visit_date_9m", "visit_date_12m", "visit_date_15m", "visit_date_18m", "visit_date_2y", "visit_date_4y",
                "height_1w", "height_2w", "height_1m", "height_2m", "height_4m", "height_6m",
                "height_9m", "height_12m", "height_15m", "height_18m", "height_2y", "height_4y",
                "weight_1w", "weight_2w", "weight_1m", "weight_2m", "weight_4m", "weight_6m",
                "weight_9m", "weight_12m", "weight_15m", "weight_18m", "weight_2y", "weight_4y",
                "headcirc_1w", "headcirc_2w", "headcirc_1m", "headcirc_2m", "headcirc_4m", "headcirc_6m",
                "headcirc_9m", "headcirc_12m", "headcirc_15m", "headcirc_18m", "headcirc_2y"};

        Properties props = new Properties();
        for (String name : names) {
            if (full_props.getProperty(name) != null) {
                props.setProperty(name, full_props.getProperty(name));
            }
        }

        Date now = Calendar.getInstance().getTime();
        props.setProperty("c_Age", String.valueOf((now.getTime() - dob.getTime()) / 1000L / 60L / 60L / 24L));

        //now we add measurements from formGrowth0_36 form
        addMeasurementsInFormGrowth0_36(props, demographicNo, formGrowth0To36Dao);

        //now add measurements from Ht and Wt in measurements group
        // rbr2014.js posts the 2–19 year axes (Graphic7/8) as the sole page of this layout.
        boolean olderOnly = LENGTH_GRAPH.equals(graphType) && "1".equals(full_props.getProperty("__numPages", "1"))
                && full_props.getProperty("__template", "").trim().endsWith("2_19");
        addMeasurementsGroupHtWt(props, dob, demographicNo, graphType, olderOnly, measurementDao);

        return props;
    }

    /**
     * The date of birth on a patient's record, or {@code null} when the record holds no complete
     * one. Legacy and imported records can carry a blank or non-numeric year, month or day, which
     * {@link Demographic#getBirthDay()} reports as a {@code NumberFormatException}. A record saved
     * without a date of birth holds the placeholders {@code 0000}, {@code 00} and {@code 00}
     * ({@code DemographicEditController}), which that method would instead roll into a real date in the
     * year before year 1, as it would roll a 31st of a 30-day month into the 1st of the next: the
     * chart would plot every measurement at an age the patient never had. So the year, month and day
     * are checked as written, before the calendar sees them.
     */
    private static Date birthDate(Demographic demographic) {
        String year = demographic.getYearOfBirth();
        String month = demographic.getMonthOfBirth();
        String day = demographic.getDateOfBirth();
        if (year == null || month == null || day == null) {
            return null;
        }
        try {
            int y = Integer.parseInt(year);
            // YearMonth refuses month 00 or 13; isValidDay refuses day 00, 32 or 30 February. Neither
            // normalises them into a neighbouring date.
            if (y < 1 || !YearMonth.of(y, Integer.parseInt(month)).isValidDay(Integer.parseInt(day))) {
                return null;
            }
        } catch (NumberFormatException | DateTimeException incomplete) {
            return null;
        }
        // All three parts are present and form a real date, so this neither fails nor rolls over.
        return demographic.getBirthDay().getTime();
    }

    private static void addMeasurementsGroupHtWt(Properties props, Date dob, Integer demographicNo,
                                                  String graphType, boolean olderOnly, MeasurementDao measurementDao) {
        LocalDate birth = localDate(dob);
        props.setProperty("__startDate", birth.plusYears(2).toString());
        int idx = 0;
        List<Measurement> measurementsHt = measurementDao.findByType(demographicNo, "Ht");
        List<Measurement> measurementsWt = measurementDao.findByType(demographicNo, "Wt");

        for (Measurement mHt : measurementsHt) {
            Date mDateHt = measuredOn(mHt);
            int graphicPage = graphicPage(birth, localDate(mDateHt), olderOnly);
            if (graphicPage < 0) {
                continue;
            }

            if (graphType.equals(HEAD_CIRCUMFERENCE_GRAPH)) {
                for (Measurement mWt : measurementsWt) {
                    if (mDateHt.compareTo(measuredOn(mWt)) == 0) {
                        //name = elementName_num_section_page
                        props.setProperty("xVal_" + idx + "_1_" + graphicPage, mHt.getDataField());
                        props.setProperty("yVal_" + idx + "_1_" + graphicPage, mWt.getDataField());
                        break;
                    }
                }
            } else {
                String date = UtilDateUtilities.DateToString(mDateHt, "yyyy-MM-dd");

                //name = elementName_num_section_page
                props.setProperty("xVal_" + idx + "_1_" + graphicPage, date);
                props.setProperty("yVal_" + idx + "_1_" + graphicPage, mHt.getDataField());
            }

            ++idx;
        }

        if (graphType.equals(LENGTH_GRAPH)) {
            for (Measurement m : measurementsWt) {
                Date mDateWt = measuredOn(m);
                int graphicPage = graphicPage(birth, localDate(mDateWt), olderOnly);
                if (graphicPage < 0) {
                    continue;
                }

                String date = UtilDateUtilities.DateToString(mDateWt, "yyyy-MM-dd");
                props.setProperty("xVal_" + idx + "_0_" + graphicPage, date);
                props.setProperty("yVal_" + idx + "_0_" + graphicPage, m.getDataField());

                ++idx;
            }
        }

        //don't forget to set the xAxis scale for the 2 pages
        props.setProperty("__xDateScale_1", String.valueOf(Calendar.MONTH));
        props.setProperty("__xDateScale_2", String.valueOf(Calendar.YEAR));
    }

    private static void addMeasurementsInFormGrowth0_36(Properties props, Integer demographicNo,
                                                        FormGrowth0To36Dao formGrowth0To36Dao) {
        // The saved row the Growth 0-36 form's own "latest" shortcut opens: newest edit, then
        // highest ID. Not the newest-created form: every saved version keeps its form's creation
        // date, so a form created earlier but edited since would lose to an older version of a
        // newer form, and the chart would plot values the clinician has already replaced.
        EctFormData.PatientForm pfrm = EctFormData.getShortcutLatestPatientForm(
                String.valueOf(demographicNo), EctFormData.GROWTH_FORM_TABLE);
        if (pfrm == null || pfrm.formId == null) {
            return;
        }
        FormGrowth0To36 form = formGrowth0To36Dao.findForPatient(demographicNo, pfrm.formId);
        if (form == null) {
            return;
        }
        for (int slot = 1; slot <= FormGrowth0To36.VISIT_COUNT; slot++) {
            Growth0To36Measurement m = form.getMeasurement(slot);
            if (m == null) {
                continue;
            }
            if (m.getDate() != null) {
                props.setProperty("date_" + slot, UtilDateUtilities.DateToString(m.getDate(), "yyyy-MM-dd"));
            }
            props.setProperty("weight_" + slot, StringUtils.trimToEmpty(m.getWeight()));
            props.setProperty("length_" + slot, StringUtils.trimToEmpty(m.getLength()));
            props.setProperty("headCirc_" + slot, StringUtils.trimToEmpty(m.getHeadCirc()));
        }
    }

    private static Date measuredOn(Measurement measurement) {
        return measurement.getDateObserved() != null ? measurement.getDateObserved() : measurement.getCreateDate();
    }

    private static LocalDate localDate(Date date) {
        return Instant.ofEpochMilli(date.getTime()).atZone(ZoneId.systemDefault()).toLocalDate();
    }

    /** Zero-based page, or -1 outside the chart. Use birthdays so leap days do not move a point. */
    private static int graphicPage(LocalDate birth, LocalDate measured, boolean olderOnly) {
        if (measured.isAfter(birth.plusYears(19))) {
            return -1;
        }
        LocalDate secondBirthday = birth.plusYears(2);
        if (olderOnly) {
            return measured.isBefore(secondBirthday) ? -1 : 0;
        }
        return measured.isAfter(secondBirthday) ? 1 : 0;
    }
}
