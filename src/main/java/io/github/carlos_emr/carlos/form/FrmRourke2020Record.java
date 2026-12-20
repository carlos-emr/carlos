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

import net.sf.jasperreports.engine.JRException;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.forms.Rourke2020Dao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.form.model.FormRourke2020;
import io.github.carlos_emr.carlos.form.model.FormRourke2020Constants;
import io.github.carlos_emr.carlos.form.util.JasperReportPdfPrint;
import io.github.carlos_emr.carlos.form.structured.rourke.RourkeAdapter;
import io.github.carlos_emr.carlos.form.structured.rourke.RourkeDemographics;
import io.github.carlos_emr.carlos.form.structured.rourke.RourkeReport;
import io.github.carlos_emr.carlos.form.util.Rourke2020PdfReport;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;

import java.io.OutputStream;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.sql.SQLException;
import java.time.ZoneId;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Properties;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

public class FrmRourke2020Record extends FrmRecord implements JasperReportPdfPrint {

    private static final String HEAD_CIRCUMFERENCE_GRAPH = "HEAD_CIRC";
    private static final String LENGTH_GRAPH = "LENGTH";

    private static final String DISPLAY_DATE = "dd/MM/yyyy";
    private static final String BIRTH_DATE = "c_birthDate";

    private String graphType;

    /** A saved report or read-only view must use the identity recorded with that revision. */
    @Override
    public Properties getFormRecord(LoggedInInfo actor, int patient, int source) {
        return loadRecord(actor, patient, source, false);
    }

    /** Only the legacy editor may offer current chart data for an existing form. */
    public Properties getEditorRecord(LoggedInInfo actor, int patient, int source) {
        return loadRecord(actor, patient, source, source > 0 && RourkeDemographics.canEdit(actor, patient));
    }

    private Properties loadRecord(LoggedInInfo actor, int patient, int source, boolean editing) {
        if (source > 0) {
            var installed = RourkeAdapter.selected2020(actor, patient, source);
            if (installed.isPresent()) {
                return RourkeAdapter.report(actor, installed.get(), patient, source);
            }
        }
        // Keep the demographic read authorization for both historical and editable records.
        Demographic chart = demographicManager.getDemographic(actor, patient);
        if (source <= 0) return newRecord(chart, patient);
        if (chart == null || !Integer.valueOf(patient).equals(chart.getDemographicNo())) {
            throw new SecurityException("Selected chart unavailable");
        }

        var dao = SpringUtils.getBean(Rourke2020Dao.class);
        var form = stored(dao, patient, source);
        var props = form.toProperties();
        Date dob = form.getC_birthDate();
        boolean updated = false;
        if (editing && !props.containsKey("__unavailableChoices") && dao.isLatestActiveRevision(patient, source)) {
            var changes = RourkeDemographics.changes(chart, props::getProperty);
            props.putAll(changes);
            updated = !changes.isEmpty();
            if (changes.containsKey(BIRTH_DATE)) dob = chartBirthDate(chart);
        }

        Date start = form.getStartOfGestation();
        props.setProperty("c_gestationalAge", start == null || dob == null ? ""
                : calculateGestationalAgeInWeeks(start, dob) + " weeks");
        return withDisplaySettings(props, dob, updated);
    }

    private static Properties newRecord(Demographic chart, int patient) {
        var props = new Properties();
        Date dob = null;
        if (chart != null) {
            props.setProperty("demographic_no", Integer.toString(patient));
            props.setProperty("c_pName", chart.getFormattedName());
            props.setProperty("formCreated", UtilDateUtilities.DateToString(new Date(), DISPLAY_DATE));
            dob = chartBirthDate(chart);
            props.setProperty(BIRTH_DATE, UtilDateUtilities.DateToString(dob, DISPLAY_DATE));
            String postal = chart.getPostal();
            if (postal != null) postal = postal.replaceAll("\\s+", "");
            props.setProperty("c_fsa", postal != null && postal.length() >= 6 ? postal.substring(0, 3) : "");
        }
        return withDisplaySettings(props, dob, false);
    }

    private static Date chartBirthDate(Demographic chart) {
        return UtilDateUtilities.calcDate(chart.getYearOfBirth(), chart.getMonthOfBirth(), chart.getDateOfBirth());
    }

    private static Properties withDisplaySettings(Properties props, Date dob, boolean updated) {
        props.setProperty("updated", Boolean.toString(updated));
        if (dob != null) {
            //set startdate for second page as defined in config file
            Calendar cal = Calendar.getInstance();
            cal.setTime(dob);
            cal.add(Calendar.YEAR, 2);
            props.setProperty("__startDate", UtilDateUtilities.DateToString(cal.getTime(), DISPLAY_DATE));
        }

        //don't forget to set the xAxis scale for the 2 pages
        props.setProperty("__xDateScale_1", String.valueOf(Calendar.MONTH));
        props.setProperty("__xDateScale_2", String.valueOf(Calendar.YEAR));

        return props;
    }

    public int saveFormRecord(Properties props) throws SQLException {
        FrmRecordHelp frmRec = new FrmRecordHelp();
        frmRec.setDateFormat("dd/MM/yyyy");

        FormRourke2020 newForm = new FormRourke2020(props);
        newForm.createBooleanValueMapFromFormProperties(props);
        Rourke2020Dao rourke2020Dao = SpringUtils.getBean(Rourke2020Dao.class);
        newForm.preserveBooleanValues(props, rourke2020Dao::find, FormRourke2020Constants.BOOLEAN_FIELD_NAMES,
                FormRourke2020Constants.BOOLEAN_FIELD_SUFFIXES);
        rourke2020Dao.saveEntity(newForm);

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

    /** Use the exact printed revision. The legacy editor refreshes demographics for editing only. */
    private Properties savedGrowthRecord(LoggedInInfo actor, int patient, int revision) {
        var release = RourkeAdapter.selected2020(actor, patient, revision);
        if (release.isPresent()) return RourkeAdapter.report(actor, release.get(), patient, revision);
        return stored(SpringUtils.getBean(Rourke2020Dao.class), patient, revision).toProperties();
    }

    private static FormRourke2020 stored(Rourke2020Dao dao, int patient, int revision) {
        var row = dao.find(revision);
        if (row == null || !Integer.valueOf(patient).equals(row.getDemographicNo())) {
            throw new SecurityException("Exact form revision unavailable");
        }
        return row;
    }

    @Override
    public Properties getGraph(LoggedInInfo loggedInInfo, int demographicNo, int existingID) {
        var props = new Properties();
        if (existingID == 0) return props;
        String requestedGraph = graphType;
        boolean lengthGraph = LENGTH_GRAPH.equals(requestedGraph);
        if (!lengthGraph && !HEAD_CIRCUMFERENCE_GRAPH.equals(requestedGraph)) {
            throw new IllegalArgumentException("Unknown growth graph");
        }
        var saved = savedGrowthRecord(loggedInInfo, demographicNo, existingID);
        LocalDate birth = RourkeGrowthHistory.addSnapshot(props, saved,
                () -> demographicManager.getDemographic(loggedInInfo, demographicNo), demographicNo);
        RourkeGrowthHistory.addLatest(props, loggedInInfo, demographicNo);

        var measurementDao = SpringUtils.getBean(MeasurementDao.class);
        Date mDateHt, mDateWt;
        String date;
        int idx = 0;
        var pages = new RourkeGrowthPages(java.sql.Date.valueOf(birth), ZoneId.systemDefault());
        List<Measurement> measurementsHt = measurementDao.findByType(demographicNo, "Ht");
        List<Measurement> measurementsWt = measurementDao.findByType(demographicNo, "Wt");

        for (Measurement mHt : measurementsHt) {
            if (mHt.getDateObserved() != null) {
                mDateHt = mHt.getDateObserved();
            } else {
                mDateHt = mHt.getCreateDate();
            }

            var page = pages.page(mDateHt);
            if (page.isEmpty()) continue;
            int graphicPage = page.getAsInt();

            if (!lengthGraph) {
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
            } else {
                date = UtilDateUtilities.DateToString(mDateHt, "dd/MM/yyyy");

                //name = elementName_num_section_page
                props.setProperty("xVal_" + idx + "_1_" + graphicPage, date);
                props.setProperty("yVal_" + idx + "_1_" + graphicPage, mHt.getDataField());
            }

            ++idx;
        }

        if (lengthGraph) {
            for (Measurement m : measurementsWt) {
                if (m.getDateObserved() != null) {
                    mDateWt = m.getDateObserved();
                } else {
                    mDateWt = m.getCreateDate();
                }

                var page = pages.page(mDateWt);
                if (page.isEmpty()) continue;
                int graphicPage = page.getAsInt();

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
    }

    public String findActionValue(String submit) throws SQLException {
        return ((new FrmRecordHelp()).findActionValue(submit));
    }

    public String createActionURL(String where, String action, String demoId, String formId) throws SQLException {
        return ((new FrmRecordHelp()).createActionURL(where, action, demoId, formId));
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
        if (demographicNo == null || formId == null) {
            throw new IllegalArgumentException("Missing record identity");
        }
        try {
            if (formId > 0) {
                var release = RourkeAdapter.selected2020(loggedInInfo, demographicNo, formId);
                if (release.isPresent()) {
                    var definition = release.get();
                    RourkeReport.write(os, definition, RourkeAdapter.report(loggedInInfo, definition,
                            demographicNo, formId), pagesToPrint);
                    return;
                }
            }
            Rourke2020PdfReport.write(os, getFormRecord(loggedInInfo, demographicNo, formId), pagesToPrint);
        } catch (JRException | java.io.IOException e) {
            throw new IllegalStateException("Could not print the Rourke 2020 form", e);
        }
    }

    /** Counts completed calendar weeks, including a birth exactly on a weekly boundary. */
    public static int calculateGestationalAgeInWeeks(Date pregnancyStartDate, Date birthDate) {
        Calendar start = Calendar.getInstance();
        start.setTime(pregnancyStartDate);
        Calendar end = Calendar.getInstance();
        end.setTime(birthDate);
        // Calendar fields also support java.sql.Date, whose toInstant() is unsupported.
        LocalDate first = LocalDate.of(start.get(Calendar.YEAR), start.get(Calendar.MONTH) + 1,
                start.get(Calendar.DAY_OF_MONTH));
        LocalDate last = LocalDate.of(end.get(Calendar.YEAR), end.get(Calendar.MONTH) + 1,
                end.get(Calendar.DAY_OF_MONTH));
        return (int) Math.max(0, ChronoUnit.WEEKS.between(first, last));
    }
}
