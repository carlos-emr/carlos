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

import java.sql.SQLException;
import java.time.DateTimeException;
import java.time.YearMonth;
import java.util.Calendar;
import java.util.Date;
import java.util.Enumeration;
import java.util.List;
import java.util.Properties;

import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import io.github.carlos_emr.carlos.form.FrmRecord;
import io.github.carlos_emr.carlos.form.FrmRecordFactory;
import io.github.carlos_emr.carlos.encounter.data.EctFormData;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;

public final class EFormPrintPDFUtil {
    private static final String HEAD_CIRCUMFERENCE_GRAPH = "HEAD_CIRC";
    private static final String LENGTH_GRAPH = "LENGTH";

    private static DemographicManager demographicManager = SpringUtils.getBean(DemographicManager.class);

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
     * @return Properties the values to plot and print, never {@code null}
     * @throws GrowthGraphUnavailableException if the graph type is not one CARLOS draws, the
     *                                         form could not choose the boys' or the girls' chart,
     *                                         the patient is not on file, or the record has no
     *                                         complete date of birth
     */
    public static Properties getFrmRourkeGraph(LoggedInInfo loggedInInfo, Properties full_props) {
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
        addMeasurementsInFormGrowth0_36(loggedInInfo, props, demographicNo);

        //now add measurements from Ht and Wt in measurements group
        addMeasurementsGroupHtWt(props, dob, demographicNo, graphType);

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

    private static void addMeasurementsGroupHtWt(Properties props, Date dob, Integer demographicNo, String graphType) {
        //first set up cutoff for first page = 2 years of age
        //then set up cutoff for second page = 19 years of age
        //then we can compare measurement dates and slot them accordingly

        MeasurementDao measurementDao = (MeasurementDao) SpringUtils.getBean(MeasurementDao.class);

        Date mDateHt, mDateWt;
        String date;
        int idx = 0;
        String graphicPage;
        float age = 0;

        //set startdate for second page as defined in config file
        Calendar cal = Calendar.getInstance();
        cal.setTime(dob);
        cal.add(Calendar.YEAR, 2);
        Date startDate = cal.getTime();
        date = UtilDateUtilities.DateToString(startDate, "yyyy-MM-dd");
        props.setProperty("__startDate", date);
        List<Measurement> measurementsHt = measurementDao.findByType(demographicNo, "Ht");
        List<Measurement> measurementsWt = measurementDao.findByType(demographicNo, "Wt");

        for (Measurement mHt : measurementsHt) {
            graphicPage = null;

            if (mHt.getDateObserved() != null) {
                mDateHt = mHt.getDateObserved();
            } else {
                mDateHt = mHt.getCreateDate();
            }

            age = calcYears(dob, mDateHt);

            if (age <= 2) graphicPage = "0";
            else if (age <= 19) graphicPage = "1";
            else continue;

            if (graphType.equals(HEAD_CIRCUMFERENCE_GRAPH)) {
                for (Measurement mWt : measurementsWt) {
                    if (mWt.getDateObserved() != null) {
                        mDateWt = mWt.getDateObserved();
                    } else {
                        mDateWt = mWt.getCreateDate();
                    }

                    if (mDateHt.compareTo(mDateWt) == 0) {
                        //name = elementName_num_section_page
                        props.setProperty("xVal_" + idx + "_1_" + graphicPage, mHt.getDataField());
                        props.setProperty("yVal_" + idx + "_1_" + graphicPage, mWt.getDataField());
                        break;
                    }
                }
            } else if (graphType.equals(LENGTH_GRAPH)) {
                date = UtilDateUtilities.DateToString(mDateHt, "yyyy-MM-dd"); //dd/MM/yyyy

                //name = elementName_num_section_page
                props.setProperty("xVal_" + idx + "_1_" + graphicPage, date);
                props.setProperty("yVal_" + idx + "_1_" + graphicPage, mHt.getDataField());
            }

            ++idx;
        }

        if (graphType.equals(LENGTH_GRAPH)) {
            for (Measurement m : measurementsWt) {
                graphicPage = null;
                if (m.getDateObserved() != null) {
                    mDateWt = m.getDateObserved();
                } else {
                    mDateWt = m.getCreateDate();
                }

                age = calcYears(dob, mDateWt);
                if (age <= 2) graphicPage = "0";
                else if (age <= 19) graphicPage = "1";
                else continue;

                date = UtilDateUtilities.DateToString(mDateWt, "yyyy-MM-dd"); //dd/MM/yyyy
                props.setProperty("xVal_" + idx + "_0_" + graphicPage, date);
                props.setProperty("yVal_" + idx + "_0_" + graphicPage, m.getDataField());

                ++idx;
            }
        }

        //don't forget to set the xAxis scale for the 2 pages
        props.setProperty("__xDateScale_1", String.valueOf(Calendar.MONTH));
        props.setProperty("__xDateScale_2", String.valueOf(Calendar.YEAR));
    }

    private static void addMeasurementsInFormGrowth0_36(LoggedInInfo loggedInInfo, Properties props, Integer demographicNo) {
        // The saved row the Growth 0-36 form's own "latest" shortcut opens: newest edit, then
        // highest ID. Not the newest-created form: every saved version keeps its form's creation
        // date, so a form created earlier but edited since would lose to an older version of a
        // newer form, and the chart would plot values the clinician has already replaced.
        EctFormData.PatientForm pfrm = EctFormData.getShortcutLatestPatientForm(
                String.valueOf(demographicNo), EctFormData.GROWTH_FORM_TABLE);
        if (pfrm != null) {
            FrmRecord rec = (new FrmRecordFactory()).factory("Growth0_36");

            try {
                java.util.Properties growthProps = rec.getFormRecord(loggedInInfo, demographicNo, pfrm.formId);
                Enumeration<Object> keys = growthProps.keys();
                String key;
                String value;
                String date;
                while (keys.hasMoreElements()) {
                    key = (String) keys.nextElement();
                    if (key.startsWith("date_")) {
                        value = growthProps.getProperty(key, "");
                        if (!value.equals("")) {
                            date = value.replace("/", "-");
                            props.setProperty(key, date);
                        }
                    } else if (key.startsWith("weight_") || key.startsWith("length_") || key.startsWith("headCirc_")) {
                        props.setProperty(key, growthProps.getProperty(key, ""));
                    }
                }
            } catch (SQLException e) {
                MiscUtils.getLogger().error("", e);
            }
        }
    }

    private static float calcYears(Date startDate, Date endDate) {
        Calendar startCalendar = Calendar.getInstance();
        startCalendar.setTime(startDate);

        Calendar endCalendar = Calendar.getInstance();
        endCalendar.setTime(endDate);

        long time = endCalendar.getTimeInMillis() - startCalendar.getTimeInMillis();
        float years = time / 1000.0f / 60.0f / 60.0f / 24.0f / 365.0f;

        return years;

    }
}
