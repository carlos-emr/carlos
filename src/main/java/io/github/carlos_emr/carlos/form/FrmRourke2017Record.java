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

import net.sf.jasperreports.engine.JREmptyDataSource;
import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.JasperCompileManager;
import net.sf.jasperreports.engine.JasperFillManager;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.JasperReport;
import net.sf.jasperreports.pdf.JRPdfExporter;
import net.sf.jasperreports.export.SimpleExporterInput;
import net.sf.jasperreports.export.SimpleOutputStreamExporterOutput;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import io.github.carlos_emr.carlos.commn.dao.forms.Rourke2017Dao;
import io.github.carlos_emr.carlos.form.model.FormRourke2017;
import io.github.carlos_emr.carlos.form.util.JasperReportPdfPrint;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;

import java.io.OutputStream;
import java.net.URISyntaxException;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

public class FrmRourke2017Record extends FrmRecord implements JasperReportPdfPrint {
    private final Logger logger = LoggerFactory.getLogger(FrmRourke2017Record.class);

    private static final String HEAD_CIRCUMFERENCE_GRAPH = "HEAD_CIRC";
    private static final String LENGTH_GRAPH = "LENGTH";
    private static final String DISPLAY_DATE = "dd/MM/yyyy";

    private String graphType;

    public Properties getFormRecord(LoggedInInfo loggedInInfo, int demographicNo, int existingID) {
        Properties props = new Properties();

        Demographic demo = demographicManager.getDemographic(loggedInInfo, demographicNo);
        String updated = "false";
        Date dob = null;

        if (demo != null) {
            if (existingID <= 0) {
                // Set form defaults
                props.setProperty("demographic_no", String.valueOf(demographicNo));
                props.setProperty("c_pName", demo.getFormattedName());
                props.setProperty("formCreated", UtilDateUtilities.DateToString(new Date(), DISPLAY_DATE));
                dob = UtilDateUtilities.calcDate(demo.getYearOfBirth(), demo.getMonthOfBirth(), demo.getDateOfBirth());
                props.setProperty("c_birthDate", UtilDateUtilities.DateToString(dob, DISPLAY_DATE));
                String postal = demo.getPostal();
                if (postal != null && postal.length() >= 6) {
                    postal = postal.replaceAll("\\s+", "");
                    postal = postal.substring(0, 3);
                } else {
                    postal = "";
                }

                props.setProperty("c_fsa", postal);

            } else {

                Rourke2017Dao rourke2017Dao = SpringUtils.getBean(Rourke2017Dao.class);
                FormRourke2017 form = rourke2017Dao.find(existingID);
                props = form.toProperties();
                String rourkeVal = props.getProperty("c_pName", "");
                String demoVal = demo.getFormattedName();

                if (!rourkeVal.equals(demoVal)) {
                    props.setProperty("c_pName", demoVal);
                    updated = "true";
                }

                rourkeVal = props.getProperty("c_birthDate", "");
                dob = UtilDateUtilities.calcDate(demo.getYearOfBirth(), demo.getMonthOfBirth(), demo.getDateOfBirth());
                demoVal = UtilDateUtilities.DateToString(dob, DISPLAY_DATE);

                if (!rourkeVal.equals(demoVal)) {
                    props.setProperty("c_birthDate", demoVal);
                    updated = "true";
                }

                String gestationalAge = "";
                if (form.getStartOfGestation() != null && dob != null) {
                    gestationalAge = calculateGestationalAgeInWeeks(form.getStartOfGestation(), dob) + " weeks";
                }
                props.setProperty("c_gestationalAge", gestationalAge);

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
            props.setProperty("__startDate", UtilDateUtilities.DateToString(cal.getTime(), DISPLAY_DATE));
        }

        //don't forget to set the xAxis scale for the 2 pages
        props.setProperty("__xDateScale_1", String.valueOf(Calendar.MONTH));
        props.setProperty("__xDateScale_2", String.valueOf(Calendar.YEAR));

        return props;
    }

    public int saveFormRecord(Properties props) throws SQLException {
        FrmRecordHelp frmRec = new FrmRecordHelp();
        frmRec.setDateFormat(DISPLAY_DATE);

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

    private static FormRourke2017 stored(Rourke2017Dao dao, int patient, int revision) {
        var row = dao.find(revision);
        if (row == null || row.getDemographicNo() != patient) {
            throw new SecurityException("Exact form revision unavailable");
        }
        return row;
    }

    @Override
    public Properties getGraph(LoggedInInfo loggedInInfo, int demographicNo, int existingID) {
        Properties props = new Properties();

        if (existingID == 0) {
            return props;
        }
        String requestedGraph = graphType;
        boolean lengthGraph = LENGTH_GRAPH.equals(requestedGraph);
        if (!lengthGraph && !HEAD_CIRCUMFERENCE_GRAPH.equals(requestedGraph)) {
            throw new IllegalArgumentException("Unknown growth graph");
        }
        Properties saved = stored(SpringUtils.getBean(Rourke2017Dao.class), demographicNo, existingID).toProperties();
        LocalDate birth = RourkeGrowthHistory.addSnapshot(props, saved,
                () -> demographicManager.getDemographic(loggedInInfo, demographicNo), demographicNo);
        RourkeGrowthHistory.addLatest(props, loggedInInfo, demographicNo);

        MeasurementDao measurementDao = SpringUtils.getBean(MeasurementDao.class);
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
            if (page.isEmpty()) {
                continue;
            }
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
                date = UtilDateUtilities.DateToString(mDateHt, DISPLAY_DATE);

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
                if (page.isEmpty()) {
                    continue;
                }
                int graphicPage = page.getAsInt();

                date = UtilDateUtilities.DateToString(mDateWt, DISPLAY_DATE);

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
    public void PrintJasperPdf(OutputStream os, LoggedInInfo loggedInInfo, Integer demographicNo, Integer formId, List<Integer> pagesToPrint) {
        final String RESOURCE_PATH = "/oscar/form/rourke2017/";
        ClassLoader cl = getClass().getClassLoader();

        Properties recordData = getFormRecord(loggedInInfo, demographicNo, formId);
        String checkImage = RESOURCE_PATH + "check.png";
        String crossImage = RESOURCE_PATH + "cross.png";
        recordData.setProperty("check_image", cl.getResource(checkImage).toString());
        recordData.setProperty("cross_image", cl.getResource(crossImage).toString());


        try {
            List<JasperPrint> pages = new ArrayList<>();
            for (Integer pageNumber : pagesToPrint) {
                String pageImage = RESOURCE_PATH + "page" + pageNumber + ".png";
                String reportUri = RESOURCE_PATH + "page" + pageNumber + ".jrxml";
                recordData.setProperty("background_image", cl.getResource(pageImage).toString());
                JasperReport report = JasperCompileManager.compileReport(cl.getResource(reportUri).toURI().getPath());
                JasperPrint jasperPrint = JasperFillManager.fillReport(report, (Map) recordData, new JREmptyDataSource());

                pages.add(jasperPrint);
            }

            JRPdfExporter exporter = new JRPdfExporter();
            exporter.setExporterInput(SimpleExporterInput.getInstance(pages));
            exporter.setExporterOutput(new SimpleOutputStreamExporterOutput(os));
            exporter.exportReport();

        } catch (URISyntaxException e) {
            logger.error("Could not get URI of the rourke2017 pages for " + pagesToPrint.toString(), e);
        } catch (NumberFormatException e) {
            logger.error("Could not parse formId for " + 0);
        } catch (JRException e) {
            logger.error("Could not parse Report Template for the rourke2017 form", e);
        }
    }

    private int calculateGestationalAgeInWeeks(Date pregnancyStartDate, Date birthDate) {
        return gestationalAgeInWeeks(pregnancyStartDate, birthDate);
    }

    /**
     * The gestational age the Rourke 2017 form prints, counted as this form always has: whole weeks
     * from the start of gestation that end before the birth date, less one.
     */
    public static int gestationalAgeInWeeks(Date pregnancyStartDate, Date birthDate) {

        if (birthDate.before(pregnancyStartDate)) {
            return 0;
        }

        Calendar cal = new GregorianCalendar();
        cal.setTime(pregnancyStartDate);
        int weeks = 0;
        while (cal.getTime().before(birthDate)) {
            // add another week
            cal.add(Calendar.WEEK_OF_YEAR, 1);
            weeks++;
        }
        return weeks - 1;
    }
}
