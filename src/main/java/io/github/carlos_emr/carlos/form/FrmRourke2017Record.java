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
 * Modifications by CARLOS Contributors, 2026.
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */


package io.github.carlos_emr.carlos.form;

import net.sf.jasperreports.engine.JRException;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.commn.dao.forms.Rourke2017Dao;
import io.github.carlos_emr.carlos.form.model.FormRourke2017;
import io.github.carlos_emr.carlos.form.util.JasperReportPdfPrint;
import io.github.carlos_emr.carlos.form.util.Rourke2017PdfReport;
import io.github.carlos_emr.carlos.encounter.data.EctFormData;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;

import java.io.OutputStream;
import java.sql.SQLException;
import java.util.Calendar;
import java.util.Date;
import java.util.Enumeration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import io.github.carlos_emr.carlos.form.structured.rourke.RourkeAdapter;
import io.github.carlos_emr.carlos.form.structured.rourke.RourkeReport;
import java.util.List;
import java.util.Properties;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

public class FrmRourke2017Record extends FrmRecord implements JasperReportPdfPrint {
    private static final String HEAD_CIRCUMFERENCE_GRAPH = "HEAD_CIRC";
    private static final String LENGTH_GRAPH = "LENGTH";

    private String graphType;

    public Properties getFormRecord(LoggedInInfo loggedInInfo, int demographicNo, int existingID) {
        if (existingID > 0) {
            var installed = RourkeAdapter.selected(loggedInInfo, demographicNo, existingID);
            if (installed.isPresent()) {
                return RourkeAdapter.report(loggedInInfo, installed.get(), demographicNo, existingID);
            }
        }
        Properties props = new Properties();

        Demographic demo = demographicManager.getDemographic(loggedInInfo, demographicNo);
        Date dob = null;

        if (demo != null) {
            if (existingID <= 0) {
                // Set form defaults
                props.setProperty("demographic_no", String.valueOf(demographicNo));
                props.setProperty("c_pName", demo.getFormattedName());
                props.setProperty("formCreated", UtilDateUtilities.DateToString(new Date(), "dd/MM/yyyy"));
                dob = UtilDateUtilities.calcDate(demo.getYearOfBirth(), demo.getMonthOfBirth(), demo.getDateOfBirth());
                props.setProperty("c_birthDate", UtilDateUtilities.DateToString(dob, "dd/MM/yyyy"));
                String postal = demo.getPostal();
                if (postal != null) postal = postal.replaceAll("\\s+", "");
                if (postal != null && postal.length() >= 6) {
                    postal = postal.substring(0, 3);
                } else {
                    postal = "";
                }

                props.setProperty("c_fsa", postal);

            } else {

                Rourke2017Dao rourke2017Dao = SpringUtils.getBean(Rourke2017Dao.class);
                FormRourke2017 form = rourke2017Dao.find(existingID);
                if (form == null || form.getDemographicNo() != demographicNo) {
                    throw new SecurityException("Exact form revision unavailable");
                }
                props = form.toProperties();
                dob = form.getC_birthDate();
                if (dob != null && form.getStartOfGestation() != null) {
                    props.setProperty("c_gestationalAge", gestationalAgeInWeeks(form.getStartOfGestation(), dob)
                            + " weeks");
                }
            }
        }
        props.setProperty("updated", "false");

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
        FrmRecordHelp frmRec = new FrmRecordHelp();
        frmRec.setDateFormat("dd/MM/yyyy");

        FormRourke2017 newForm = new FormRourke2017(props);
        newForm.createBooleanValueMapFromFormProperties(props);
        Rourke2017Dao rourke2017Dao = SpringUtils.getBean(Rourke2017Dao.class);
        rourke2017Dao.saveEntity(newForm);

        return newForm.getId();
    }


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

    private static final java.time.format.DateTimeFormatter PLOT_DATE =
            java.time.format.DateTimeFormatter.ofPattern("dd/MM/uuuu", java.util.Locale.ROOT)
                    .withResolverStyle(java.time.format.ResolverStyle.STRICT);

    /** Only the plotting projection may consult the authorized chart for a missing saved date. */
    static LocalDate plotBirthDate(String recorded, java.util.function.Supplier<Demographic> chart, int patient) {
        if (!recorded.isBlank()) return LocalDate.parse(recorded, PLOT_DATE);
        var demo = chart.get();
        if (demo == null || !Integer.valueOf(patient).equals(demo.getDemographicNo())) {
            throw new SecurityException("Growth chart unavailable");
        }
        try {
            return LocalDate.of(Integer.parseInt(demo.getYearOfBirth()), Integer.parseInt(demo.getMonthOfBirth()),
                    Integer.parseInt(demo.getDateOfBirth()));
        } catch (NumberFormatException | java.time.DateTimeException invalid) {
            throw new IllegalStateException("A valid birth date is required to plot growth");
        }
    }

    public Properties getGraph(LoggedInInfo loggedInInfo, int demographicNo, int existingID) {
        String formClass = "Growth0_36";
        Properties props = new Properties();

        if (existingID == 0) {
            return props;
        } else {
            if (!LENGTH_GRAPH.equals(graphType) && !HEAD_CIRCUMFERENCE_GRAPH.equals(graphType)) {
                throw new IllegalArgumentException("Unknown growth graph");
            }
            Properties saved = getFormRecord(loggedInInfo, demographicNo, existingID);
            for (String name : saved.stringPropertyNames()) {
                if (name.matches("c_(pName|birthDate|birthWeight|headCirc|length)|p[1-4]_(date|wt|ht|hc)[0-9]+[wm]")) {
                    props.setProperty(name, saved.getProperty(name));
                }
            }
            String recorded = saved.getProperty("c_birthDate", "");
            LocalDate birth = plotBirthDate(recorded, () -> demographicManager.getDemographic(loggedInInfo, demographicNo),
                    demographicNo);
            if (recorded.isBlank()) {
                props.setProperty("c_birthDate", birth.format(PLOT_DATE));
            }
            props.setProperty("c_Age", Long.toString(ChronoUnit.DAYS.between(birth, LocalDate.now())));

            //now we add measurements from formGrowth0_36 form

            EctFormData.PatientForm[] pforms = EctFormData.getPatientFormsFromLocalAndRemote(
                    loggedInInfo, String.valueOf(demographicNo), "formGrowth0_36");
            if (pforms.length > 0) {
                EctFormData.PatientForm pfrm = pforms[0];
                FrmRecord rec = (new FrmRecordFactory()).factory(formClass);

                try {
                    Properties growthProps = rec.getFormRecord(loggedInInfo, demographicNo, pfrm.formId);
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

                    // An optional history read cannot discard the revision or chart measurements.
                    MiscUtils.getLogger().warn("Growth0_36 history unavailable for growth plot (SQL state {})",
                            e.getSQLState());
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

            //set startdate for second page as defined in config file
            Calendar cal = Calendar.getInstance();
            cal.setTime(dob);
            cal.add(Calendar.YEAR, 2);
            Date startDate = cal.getTime();
            date = UtilDateUtilities.DateToString(startDate, "dd/MM/yyyy");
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

                age = this.calcYears(dob, mDateHt);
                if (age <= 2) {
                    graphicPage = "0";
                } else if (age <= 19) {
                    graphicPage = "1";
                } else {
                    continue;
                }

                if (graphType.equals(FrmRourke2017Record.HEAD_CIRCUMFERENCE_GRAPH)) {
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
                } else if (graphType.equals(FrmRourke2017Record.LENGTH_GRAPH)) {
                    date = UtilDateUtilities.DateToString(mDateHt, "dd/MM/yyyy");

                    //name = elementName_num_section_page
                    props.setProperty("xVal_" + idx + "_1_" + graphicPage, date);
                    props.setProperty("yVal_" + idx + "_1_" + graphicPage, mHt.getDataField());
                }

                ++idx;
            }


            if (graphType.equals(FrmRourke2017Record.LENGTH_GRAPH)) {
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

        }
        return props;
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

    @Override
    public void PrintJasperPdf(OutputStream os, LoggedInInfo loggedInInfo, Integer demographicNo,
                               Integer formId, List<Integer> pagesToPrint) {
        try {
            if (loggedInInfo != null) {
                var release = RourkeAdapter.selected(loggedInInfo, demographicNo, formId);
                if (release.isPresent()) {
                    var definition = release.get();
                    RourkeReport.write(os, definition, RourkeAdapter.report(loggedInInfo, definition,
                            demographicNo, formId), pagesToPrint);
                    return;
                }
            }
            Rourke2017PdfReport.write(os, getFormRecord(loggedInInfo, demographicNo, formId), pagesToPrint);
        } catch (JRException | java.io.IOException e) {
            throw new IllegalStateException("Could not print the Rourke 2017 form", e);
        }
    }

    /** Count complete seven-day intervals using local civil dates, including exact weeks. */
    public static int gestationalAgeInWeeks(Date pregnancyStartDate, Date birthDate) {
        LocalDate start = civilDate(pregnancyStartDate);
        LocalDate birth = civilDate(birthDate);
        return Math.max(0, Math.toIntExact(ChronoUnit.WEEKS.between(start, birth)));
    }

    private static LocalDate civilDate(Date value) {
        return value instanceof java.sql.Date date ? date.toLocalDate()
                : value.toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
    }
}
