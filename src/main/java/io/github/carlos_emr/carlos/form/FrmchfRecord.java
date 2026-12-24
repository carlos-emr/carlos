/**
 * Copyright (c) 2007 Peter Hutten-Czapski based on OSCAR general requirements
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

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Date;
import java.util.Properties;

import java.util.Locale;

import io.github.carlos_emr.Misc;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import io.github.carlos_emr.carlos.db.LegacyJdbcQuery;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

public class FrmchfRecord extends FrmRecord {
    /** Non-persisted property carrying the patient's current chart sex for eGFR verification. */
    public static final String CHART_SEX_PROPERTY = "chartSex";

    /**
     * Normalizes a sex code to {@code "M"}, {@code "F"}, or {@code ""} when unrecognized.
     *
     * @param sex String raw demographic or form sex value
     * @return String normalized code ({@code "M"}, {@code "F"}, or empty string)
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public static String normalizeSex(String sex) {
        if (sex == null) {
            return "";
        }
        return switch (sex.strip().toUpperCase(Locale.ROOT)) {
            case "M", "MALE" -> "M";
            case "F", "FEMALE" -> "F";
            default -> "";
        };
    }

    /**
     * Returns {@code true} when a reopened CHF record's stored sex disagrees with or lacks the
     * patient's valid chart sex ({@code M} or {@code F}), such as legacy records corrupted by the
     * historical {@code sex.value = "F"} assignment bug.
     *
     * @param recordSex String the sex stored on the CHF form row
     * @param chartSex  String the current chart sex from {@code demographic.sex}
     * @return boolean {@code true} if clinician verification is required before recalculating eGFR
     */
    public static boolean needsSexVerification(String recordSex, String chartSex) {
        String normalizedChart = normalizeSex(chartSex);
        if (normalizedChart.isEmpty()) {
            return false;
        }
        return !normalizedChart.equals(normalizeSex(recordSex));
    }

    public Properties getFormRecord(LoggedInInfo loggedInInfo, int demographicNo, int existingID) throws SQLException {
        Properties props = new Properties();

        if (existingID <= 0) {
            String sql = "SELECT demographic_no, CONCAT(last_name, ', ', first_name) AS pName, "
                    + "sex, year_of_birth, month_of_birth, date_of_birth "
                    + "FROM demographic WHERE demographic_no = ?";
            try (ResultSet rs = LegacyJdbcQuery.getPreparedResultSet(sql, demographicNo)) {
                if (rs.next()) {
                    java.util.Date dob = UtilDateUtilities.calcDate(Misc.getString(rs, "year_of_birth"), rs
                            .getString("month_of_birth"), Misc.getString(rs, "date_of_birth"));
                    String chartSex = Misc.getString(rs, "sex");

                    props.setProperty("demographic_no", Misc.getString(rs, "demographic_no"));
                    props.setProperty("pName", Misc.getString(rs, "pName"));
                    props.setProperty("formCreated", UtilDateUtilities.DateToString(new Date(),
                            "yyyy/MM/dd"));
                    props.setProperty("birthDate", UtilDateUtilities.DateToString(dob, "yyyy/MM/dd"));
                    props.setProperty("sex", chartSex);
                    props.setProperty(CHART_SEX_PROPERTY, chartSex);
                }
            }
        } else {
            String sql = "SELECT * FROM formchf WHERE demographic_no = ? AND ID = ?";
            props = (new FrmRecordHelp()).getFormRecord(sql, demographicNo, existingID);
            if (!props.isEmpty()) {
                props.setProperty(CHART_SEX_PROPERTY, loadChartSex(demographicNo));
            }
        }

        return props;
    }

    private static String loadChartSex(int demographicNo) throws SQLException {
        String sql = "SELECT sex FROM demographic WHERE demographic_no = ?";
        try (ResultSet rs = LegacyJdbcQuery.getPreparedResultSet(sql, demographicNo)) {
            if (rs.next()) {
                return Misc.getString(rs, "sex");
            }
        }
        return "";
    }

    public int saveFormRecord(Properties props) throws SQLException {
        String demographic_no = props.getProperty("demographic_no");
        //
        String sql = "SELECT * FROM formchf WHERE demographic_no=? AND ID=0";

        return ((new FrmRecordHelp()).saveFormRecord(props, sql, demographic_no));
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String findActionValue(String submit) throws SQLException {
        if (submit != null && submit.equalsIgnoreCase("print")) {
            return "print";
        } else if (submit != null && submit.equalsIgnoreCase("save")) {
            return "save";
        } else if (submit != null && submit.equalsIgnoreCase("exit")) {
            return "exit";
        } else {
            return "failure";
        }
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String createActionURL(String where, String action, String demoId, String formId) throws SQLException {
        String temp = null;

        if (action.equalsIgnoreCase("print")) {
            temp = where + "?demoNo=" + demoId + "&formId=" + formId; // + "&study_no=" + studyId +
            // "&study_link" + studyLink;
        } else if (action.equalsIgnoreCase("save")) {
            temp = where + "?demographic_no=" + demoId + "&formId=" + formId; // "&study_no=" +
            // studyId +
            // "&study_link" +
            // studyLink; //+
        } else if (action.equalsIgnoreCase("exit")) {
            temp = where;
        } else {
            temp = where;
        }

        return temp;
    }

}
