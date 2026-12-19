/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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

import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.Map;
import java.util.Calendar;
import java.util.Date;
import java.util.Enumeration;
import java.util.List;
import java.util.Properties;

import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import io.github.carlos_emr.carlos.commn.dao.forms.Rourke2009DAO;
import io.github.carlos_emr.carlos.encounter.data.EctFormData;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

public class FrmRourke2009Record extends FrmRecord {
    private static final String HEAD_CIRCUMFERENCE_GRAPH = "HEAD_CIRC";
    private static final String LENGTH_GRAPH = "LENGTH";

    private String graphType;

    public Properties getFormRecord(LoggedInInfo loggedInInfo, int demographicNo, int existingID)
            throws SQLException {
        Properties props = new Properties();

        Demographic demo = demographicManager.getDemographic(loggedInInfo, demographicNo);
        String updated = "false";
        java.util.Date dob = null;

        if (existingID <= 0) {

            if (demo != null) {
                props.setProperty("demographic_no", String.valueOf(demographicNo));
                props.setProperty("c_pName", demo.getFormattedName());
                //props.setProperty("formDate", UtilDateUtilities.DateToString(new Date(), "yyyy/MM/dd"));
                props.setProperty("formCreated", UtilDateUtilities.DateToString(new Date(), "dd/MM/yyyy"));
                //props.setProperty("formEdited", UtilDateUtilities.DateToString(new Date(), "yyyy/MM/dd"));
                dob = UtilDateUtilities.calcDate(demo.getYearOfBirth(), demo.getMonthOfBirth(), demo.getDateOfBirth());
                props.setProperty("c_birthDate", UtilDateUtilities.DateToString(dob, "dd/MM/yyyy"));
                //props.setProperty("age", String.valueOf(UtilDateUtilities.calcAge(dob)));
                String postal = demo.getPostal();
                if (postal != null && postal.length() >= 6) {
                    postal = postal.replaceAll("\\s+", "");
                    postal = postal.substring(0, 3);
                } else {
                    postal = "";
                }

                props.setProperty("c_fsa", postal);
            }

        } else {

            String sql = "SELECT * FROM formRourke2009 WHERE demographic_no = ? AND ID = ?";
            FrmRecordHelp frmRec = new FrmRecordHelp();
            frmRec.setDateFormat("dd/MM/yyyy");
            props = frmRec.getFormRecord(sql, demographicNo, existingID);
            sql = "SELECT demographic_no, CONCAT(last_name, ', ', first_name) AS pName, "
                    + "year_of_birth, month_of_birth, date_of_birth, sex, postal "
                    + "FROM demographic WHERE demographic_no = ?";
            demo = demographicManager.getDemographic(loggedInInfo, demographicNo);

            if (demo != null) {
                String rourkeVal = props.getProperty("c_pName", "");
                String demoVal = demo.getFormattedName();

                if (!rourkeVal.equals(demoVal)) {
                    props.setProperty("c_pName", demoVal);
                    updated = "true";
                }

                rourkeVal = props.getProperty("c_birthDate", "");
                dob = UtilDateUtilities.calcDate(demo.getYearOfBirth(), demo.getMonthOfBirth(), demo.getDateOfBirth());
                demoVal = UtilDateUtilities.DateToString(dob, "dd/MM/yyyy");

                if (!rourkeVal.equals(demoVal)) {
                    props.setProperty("c_birthDate", demoVal);
                    updated = "true";
                }

                demoVal = demo.getPostal();
                if (demoVal != null && demoVal.length() >= 6) {
                    demoVal = demoVal.replaceAll("\\s+", "");
                    demoVal = demoVal.substring(0, 3);
                    rourkeVal = props.getProperty("c_fsa", "");
                    if (!rourkeVal.equals(demoVal)) {
                        props.setProperty("c_fsa", demoVal);
                        updated = "true";
                    }
                }
            }
        }
        props.setProperty("updated", updated);

        if (dob != null) {
            //set startdate for second page as defined in config file
            Calendar cal = Calendar.getInstance();
            cal.setTime(dob);
            cal.add(Calendar.YEAR, 2);
            props.setProperty("__startDate", UtilDateUtilities.DateToString(cal.getTime(), "dd/MM/yyyy"));
        }

        //don't forget to set the xAxis scale for the 2 pages
        props.setProperty("__xDateScale_1", String.valueOf(Calendar.MONTH));
        props.setProperty("__xDateScale_2", String.valueOf(Calendar.YEAR));

        return props;
    }

    public int saveFormRecord(Properties props) throws SQLException {
        String demographic_no = props.getProperty("demographic_no");
        String sql = "SELECT * FROM formRourke2009 WHERE demographic_no=? AND ID=0";
        FrmRecordHelp frmRec = new FrmRecordHelp();
        frmRec.setDateFormat("dd/MM/yyyy");

        return frmRec.saveFormRecord(props, sql, demographic_no);
    }

    //////////////new/ Done By Jay////
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public boolean isFemale(LoggedInInfo loggedInInfo, int demoNo) {
        boolean retval = false;
        Demographic demo = demographicManager.getDemographic(loggedInInfo, demoNo);

        if (demo != null && demo.getSex().equalsIgnoreCase("F")) {
            retval = true;
        }
        return retval;
    }

    private static final DateTimeFormatter GRAPH_DATE = DateTimeFormatter.ofPattern("dd/MM/uuuu", Locale.ROOT);

    /** Use the recorded birth date for both axes. Only consult the current chart if it is absent. */
    static Properties growthProperties(Map<String, String> saved, LocalDate birth) {
        var values = new Properties();
        saved.forEach((key, value) -> {
            if (key.contains("_date")) {
                if (value.isBlank()) return;
                value = LocalDate.parse(value).format(GRAPH_DATE);
            }
            values.setProperty(key, value);
        });
        values.setProperty("c_birthDate", birth.format(GRAPH_DATE));
        values.setProperty("c_Age", Long.toString(ChronoUnit.DAYS.between(birth, LocalDate.now())));
        values.setProperty("__startDate", birth.plusYears(2).format(GRAPH_DATE));
        return values;
    }

    @Override
    public Properties getGraph(LoggedInInfo loggedInInfo, int demographicNo, int existingID) {
        if (existingID == 0) {
            return new Properties();
        } else {
            try {
                if (!LENGTH_GRAPH.equals(graphType) && !HEAD_CIRCUMFERENCE_GRAPH.equals(graphType)) {
                    throw new IllegalArgumentException("Unknown growth graph");
                }
                var saved = SpringUtils.getBean(Rourke2009DAO.class).findGrowthMeasurements(demographicNo, existingID);
                String recorded = saved.get("c_birthDate");
                LocalDate birth = recorded == null || recorded.isBlank()
                        ? FrmRourke2017Record.plotBirthDate("", () -> demographicManager.getDemographic(loggedInInfo, demographicNo),
                                demographicNo)
                        : LocalDate.parse(recorded);
                Properties props = growthProperties(saved, birth);
                String formClass = "Growth0_36";

                //now we add measurements from formGrowth0_36 form

                EctFormData.PatientForm[] pforms = EctFormData.getPatientFormsFromLocalAndRemote(loggedInInfo, String.valueOf(demographicNo), "formGrowth0_36");
                if (pforms.length > 0) {
                    EctFormData.PatientForm pfrm = pforms[0];
                    FrmRecord rec = (new FrmRecordFactory()).factory(formClass);

                    try {
                        java.util.Properties growthProps = rec.getFormRecord(loggedInInfo, demographicNo, pfrm.formId);
                        Enumeration<Object> keys = growthProps.keys();
                        String key;
                        String value;
                        String[] dates;
                        String date;
                        while (keys.hasMoreElements()) {
                            key = (String) keys.nextElement();
                            if (key.startsWith("date_")) {
                                value = growthProps.getProperty(key, "");
                                if (!value.equals("")) {
                                    dates = value.split("\\/");
                                    if (dates.length == 3) {
                                        date = dates[2] + "/" + dates[1] + "/" + dates[0];
                                        props.setProperty(key, date);
                                    }
                                }
                            } else if (key.startsWith("weight_") || key.startsWith("length_") || key.startsWith("headCirc_")) {
                                props.setProperty(key, growthProps.getProperty(key, ""));
                            }

                        }
                    } catch (SQLException e) {

                        MiscUtils.getLogger().error("", e);
                    }
                }

                //now add measurements from Ht and Wt in measurements group
                //first set up cutoff for first page = 2 years of age
                //then set up cutoff for second page = 19 years of age
                //then we can compare measurement dates and slot them accordingly

                MeasurementDao measurementDao = (MeasurementDao) SpringUtils.getBean(MeasurementDao.class);


                Date mDateHt, mDateWt;
                Date dob = java.sql.Date.valueOf(birth);
                String date;
                int idx = 0;
                String graphicPage;
                float age;

                List<Measurement> measurementsHt = measurementDao.findByType(demographicNo, "Ht");
                List<Measurement> measurementsWt = measurementDao.findByType(demographicNo, "Wt");

                for (Measurement mHt : measurementsHt) {
                    graphicPage = null;


                    if (mHt.getDateObserved() != null) {
                        mDateHt = mHt.getDateObserved();
                    } else {
                        mDateHt = mHt.getCreateDate();
                    }

                    age = this.calcYears(dob, mDateHt);
                    MiscUtils.getLogger().info("Age " + age);
                    if (age <= 2) {
                        graphicPage = "0";
                    } else if (age <= 19) {
                        graphicPage = "1";
                    } else {
                        continue;
                    }

                    if (graphType.equals(FrmRourke2009Record.HEAD_CIRCUMFERENCE_GRAPH)) {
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
                    } else if (graphType.equals(FrmRourke2009Record.LENGTH_GRAPH)) {
                        date = UtilDateUtilities.DateToString(mDateHt, "dd/MM/yyyy");

                        //name = elementName_num_section_page
                        props.setProperty("xVal_" + idx + "_1_" + graphicPage, date);
                        props.setProperty("yVal_" + idx + "_1_" + graphicPage, mHt.getDataField());
                    }

                    ++idx;
                }


                if (graphType.equals(FrmRourke2009Record.LENGTH_GRAPH)) {
                    for (Measurement m : measurementsWt) {
                        graphicPage = null;
                        if (m.getDateObserved() != null) {
                            mDateWt = m.getDateObserved();
                        } else {
                            mDateWt = m.getCreateDate();
                        }

                        age = this.calcYears(dob, mDateWt);
                        if (age <= 2) {
                            graphicPage = "0";
                        } else if (age <= 19) {
                            graphicPage = "1";
                        } else {
                            continue;
                        }

                        date = UtilDateUtilities.DateToString(mDateWt, "dd/MM/yyyy");


                        props.setProperty("xVal_" + idx + "_0_" + graphicPage, date);
                        props.setProperty("yVal_" + idx + "_0_" + graphicPage, m.getDataField());

                        ++idx;
                    }

                }
                //don't forget to set the xAxis scale for the 2 pages
                props.setProperty("__xDateScale_1", String.valueOf(Calendar.MONTH));
                props.setProperty("__xDateScale_2", String.valueOf(Calendar.YEAR));

                return props;
            } catch (java.time.DateTimeException invalidDate) {
                throw new IllegalStateException("A valid date is required to plot growth");
            }
        }
    }

    public String findActionValue(String submit) throws SQLException {
        return ((new FrmRecordHelp()).findActionValue(submit));
    }

    public String createActionURL(String where, String action, String demoId, String formId) throws SQLException {
        return ((new FrmRecordHelp()).createActionURL(where, action, demoId, formId));
    }

    private float calcYears(Date startDate, Date endDate) {
        Calendar startCalendar = Calendar.getInstance();
        startCalendar.setTime(startDate);

        Calendar endCalendar = Calendar.getInstance();
        endCalendar.setTime(endDate);

        long time = endCalendar.getTimeInMillis() - startCalendar.getTimeInMillis();
        float years = time / 1000.0f / 60.0f / 60.0f / 24.0f / 365.0f;

        return years;

    }

    public String getGraphType() {
        return graphType;
    }

    public void setGraphType(String graphType) {
        this.graphType = graphType;
    }
}
