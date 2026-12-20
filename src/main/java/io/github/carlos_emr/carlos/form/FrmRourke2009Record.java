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

import java.sql.SQLException;
import java.time.ZoneId;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.Map;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Objects;
import java.util.Properties;
import java.util.Set;

import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.form.structured.rourke.RourkeDemographics;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import io.github.carlos_emr.carlos.commn.dao.forms.Rourke2009DAO;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import org.springframework.jdbc.UncategorizedSQLException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

public class FrmRourke2009Record extends FrmRecord {
    private static final String HEAD_CIRCUMFERENCE_GRAPH = "HEAD_CIRC";
    private static final String LENGTH_GRAPH = "LENGTH";

    private String graphType;

    private static final String DISPLAY_DATE = "dd/MM/yyyy";
    private static final String BIRTH_DATE = "c_birthDate";
    private static final DateTimeFormatter GRAPH_DATE = DateTimeFormatter.ofPattern("dd/MM/uuuu", Locale.ROOT)
            .withResolverStyle(ResolverStyle.STRICT);

    @Override
    public Properties getFormRecord(LoggedInInfo actor, int patient, int source) throws SQLException {
        return loadRecord(actor, patient, source, false);
    }

    /** Only the writable editor for the current revision may suggest changed chart information. */
    public Properties getEditorRecord(LoggedInInfo actor, int patient, int source) throws SQLException {
        return loadRecord(actor, patient, source, source > 0 && RourkeDemographics.canEdit(actor, patient));
    }

    private Properties loadRecord(LoggedInInfo actor, int patient, int source, boolean editing) throws SQLException {
        Demographic chart = demographicManager.getDemographic(actor, patient);
        Properties props;
        boolean updated = false;
        if (source <= 0) {
            props = newVisit(chart, patient);
        } else {
            var reader = new FrmRecordHelp();
            reader.setDateFormat(DISPLAY_DATE);
            props = reader.getFormRecord("SELECT * FROM formRourke2009 WHERE demographic_no = ? AND ID = ?",
                    patient, source);
            if (props.isEmpty()) throw new SecurityException("Exact form revision unavailable");
            if (editing && chart != null && Integer.valueOf(patient).equals(chart.getDemographicNo())
                    && Integer.valueOf(source).equals(SpringUtils.getBean(Rourke2009DAO.class).latestRevision(patient))) {
                var changes = RourkeDemographics.changes(chart, props::getProperty);
                props.putAll(changes);
                updated = !changes.isEmpty();
            }
        }
        props.setProperty("updated", Boolean.toString(updated));
        String birth = props.getProperty(BIRTH_DATE);
        if (!RourkeGrowthHistory.missingPlotDate(birth)) {
            props.setProperty("__startDate", LocalDate.parse(birth, GRAPH_DATE).plusYears(2).format(GRAPH_DATE));
        }
        props.setProperty("__xDateScale_1", String.valueOf(Calendar.MONTH));
        props.setProperty("__xDateScale_2", String.valueOf(Calendar.YEAR));
        return props;
    }

    private static Properties newVisit(Demographic chart, int patient) {
        var props = new Properties();
        if (chart == null) return props;
        props.setProperty("demographic_no", Integer.toString(patient));
        props.setProperty("c_pName", chart.getFormattedName());
        props.setProperty("formCreated", LocalDate.now(ZoneId.systemDefault()).format(GRAPH_DATE));
        var birth = UtilDateUtilities.calcDate(chart.getYearOfBirth(), chart.getMonthOfBirth(), chart.getDateOfBirth());
        props.setProperty(BIRTH_DATE, UtilDateUtilities.DateToString(birth, DISPLAY_DATE));
        String postal = chart.getPostal();
        String compact = postal != null && postal.length() >= 6 ? postal.replaceAll("\\s+", "") : "";
        props.setProperty("c_fsa", compact.length() >= 3 ? compact.substring(0, 3) : "");
        return props;
    }

    @Override
    public int saveFormRecord(Properties props) throws SQLException {
        var transaction = new TransactionTemplate(SpringUtils.getBean(PlatformTransactionManager.class));
        try {
            return Objects.requireNonNull(transaction.execute(_ -> {
                var writer = new FrmRecordHelp(Set.of(), Rourke2009ChoiceHistory::retained);
                writer.setDateFormat(DISPLAY_DATE);
                try {
                    return writer.saveFormRecord(props,
                            "SELECT * FROM formRourke2009 WHERE demographic_no=? AND ID=0",
                            props.getProperty("demographic_no"));
                } catch (SQLException failure) {
                    // Signal rollback before restoring the checked exception expected by the legacy caller.
                    throw new UncategorizedSQLException("Append Rourke 2009 visit", null, failure);
                }
            }));
        } catch (UncategorizedSQLException failure) {
            throw failure.getSQLException();
        }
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

    /** Use the recorded birth date for both axes. Only consult the current chart if it is absent. */
    static Properties growthProperties(Map<String, String> saved, LocalDate birth) {
        var values = new Properties();
        saved.forEach((key, value) -> {
            if (key.contains("_date")) {
                if (RourkeGrowthHistory.missingPlotDate(value)) return;
                value = LocalDate.parse(value).format(GRAPH_DATE);
            }
            values.setProperty(key, value);
        });
        values.setProperty(BIRTH_DATE, birth.format(GRAPH_DATE));
        values.setProperty("c_Age", Long.toString(ChronoUnit.DAYS.between(birth, LocalDate.now(ZoneId.systemDefault()))));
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
                String recorded = saved.get(BIRTH_DATE);
                LocalDate birth = RourkeGrowthHistory.missingPlotDate(recorded)
                        ? RourkeGrowthHistory.plotBirthDate("", () -> demographicManager.getDemographic(loggedInInfo, demographicNo),
                                demographicNo)
                        : LocalDate.parse(recorded);
                Properties props = growthProperties(saved, birth);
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
                        date = UtilDateUtilities.DateToString(mDateHt, DISPLAY_DATE);

                        //name = elementName_num_section_page
                        props.setProperty("xVal_" + idx + "_1_" + graphicPage, date);
                        props.setProperty("yVal_" + idx + "_1_" + graphicPage, mHt.getDataField());
                    }

                    ++idx;
                }


                if (graphType.equals(FrmRourke2009Record.LENGTH_GRAPH)) {
                    for (Measurement m : measurementsWt) {
                        if (m.getDateObserved() != null) {
                            mDateWt = m.getDateObserved();
                        } else {
                            mDateWt = m.getCreateDate();
                        }

                        var page = pages.page(mDateWt);
                        if (page.isEmpty()) continue;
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
            } catch (java.time.DateTimeException _) {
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

    public String getGraphType() {
        return graphType;
    }

    public void setGraphType(String graphType) {
        this.graphType = graphType;
    }
}
