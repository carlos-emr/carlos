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
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.commn.dao.forms.Rourke2017Dao;
import io.github.carlos_emr.carlos.form.model.FormRourke2017;
import io.github.carlos_emr.carlos.form.model.FormRourke2017Constants;
import io.github.carlos_emr.carlos.form.util.JasperReportPdfPrint;
import io.github.carlos_emr.carlos.form.util.Rourke2017PdfReport;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;

import java.io.OutputStream;
import java.sql.SQLException;
import java.util.Calendar;
import java.util.Date;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import io.github.carlos_emr.carlos.form.structured.rourke.RourkeAdapter;
import io.github.carlos_emr.carlos.form.structured.rourke.RourkeReport;
import io.github.carlos_emr.carlos.form.structured.rourke.RourkeDemographics;
import java.util.List;
import java.util.Properties;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

public class FrmRourke2017Record extends FrmRecord implements JasperReportPdfPrint {
    private static final String HEAD_CIRCUMFERENCE_GRAPH = "HEAD_CIRC";
    private static final String LENGTH_GRAPH = "LENGTH";

    private String graphType;

    public Properties getFormRecord(LoggedInInfo loggedInInfo, int demographicNo, int existingID) {
        return loadRecord(loggedInInfo, demographicNo, existingID, false);
    }

    /** Only the legacy editor can request synchronization. Reports always use getFormRecord. */
    public Properties getEditorRecord(LoggedInInfo actor, int patient, int source) {
        if (source <= 0) return getFormRecord(actor, patient, source);
        return loadRecord(actor, patient, source, RourkeDemographics.canEdit(actor, patient));
    }

    private Properties loadRecord(LoggedInInfo loggedInInfo, int demographicNo, int existingID, boolean editing) {
        if (existingID > 0) {
            var installed = RourkeAdapter.selected(loggedInInfo, demographicNo, existingID);
            if (installed.isPresent()) {
                return RourkeAdapter.report(loggedInInfo, installed.get(), demographicNo, existingID);
            }
        }
        Properties props = new Properties();

        Demographic demo = demographicManager.getDemographic(loggedInInfo, demographicNo);
        if (existingID > 0 && (demo == null || !Integer.valueOf(demographicNo).equals(demo.getDemographicNo()))) {
            throw new SecurityException("Selected chart unavailable");
        }
        Date dob = null;
        boolean updated = false;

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
                if (form == null || !Integer.valueOf(demographicNo).equals(form.getDemographicNo())) {
                    throw new SecurityException("Exact form revision unavailable");
                }
                props = form.toProperties();
                dob = form.getC_birthDate();
                if (editing && !props.containsKey("__unavailableChoices")
                        && Integer.valueOf(existingID).equals(rourke2017Dao.latestRevision(demographicNo))) {
                    var changes = RourkeDemographics.changes(demo, props::getProperty);
                    props.putAll(changes);
                    updated = !changes.isEmpty();
                    if (changes.containsKey("c_birthDate")) {
                        dob = UtilDateUtilities.calcDate(demo.getYearOfBirth(), demo.getMonthOfBirth(),
                                demo.getDateOfBirth());
                    }
                }
                if (dob != null && form.getStartOfGestation() != null) {
                    props.setProperty("c_gestationalAge", gestationalAgeInWeeks(form.getStartOfGestation(), dob)
                            + " weeks");
                }
            }
        }
        props.setProperty("updated", Boolean.toString(updated));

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
        newForm.preserveBooleanValues(props, rourke2017Dao::find, FormRourke2017Constants.BOOLEAN_FIELD_NAMES,
                FormRourke2017Constants.BOOLEAN_FIELD_SUFFIXES);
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

    @Override
    public Properties getGraph(LoggedInInfo loggedInInfo, int demographicNo, int existingID) {
        Properties props = new Properties();

        if (existingID == 0) {
            return props;
        } else {
            String requestedGraph = graphType;
            boolean lengthGraph = LENGTH_GRAPH.equals(requestedGraph);
            if (!lengthGraph && !HEAD_CIRCUMFERENCE_GRAPH.equals(requestedGraph)) {
                throw new IllegalArgumentException("Unknown growth graph");
            }
            Properties saved = getFormRecord(loggedInInfo, demographicNo, existingID);
            LocalDate birth = RourkeGrowthHistory.addSnapshot(props, saved,
                    () -> demographicManager.getDemographic(loggedInInfo, demographicNo), demographicNo);
            RourkeGrowthHistory.addLatest(props, loggedInInfo, demographicNo);

            //now add measurements from Ht and Wt in measurements group
            //first set up cutoff for first page = 2 years of age
            //then set up cutoff for second page = 19 years of age
            //then we can compare measurement dates and slot them accordingly


            MeasurementDao measurementDao = (MeasurementDao) SpringUtils.getBean(MeasurementDao.class);


            Date mDateHt, mDateWt;
            Date dob = java.sql.Date.valueOf(birth);
            String date;
            int idx = 0;
            var pages = new RourkeGrowthPages(dob, ZoneId.systemDefault());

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

        }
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
        if (demographicNo == null || formId == null) throw new IllegalArgumentException("Missing record identity");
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
