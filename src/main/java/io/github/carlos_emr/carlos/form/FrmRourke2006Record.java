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

import io.github.carlos_emr.carlos.commn.dao.forms.RourkeGrowthDao;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Date;
import java.util.Properties;

import io.github.carlos_emr.Misc;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import io.github.carlos_emr.carlos.db.LegacyJdbcQuery;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

public class FrmRourke2006Record extends FrmRecord {
    public Properties getFormRecord(LoggedInInfo loggedInInfo, int demographicNo, int existingID)
            throws SQLException {
        Properties props = new Properties();

        String updated = "false";
        if (existingID <= 0) {
            String sql = "SELECT demographic_no, CONCAT(last_name, ', ', first_name) AS pName, "
                    + "year_of_birth, month_of_birth, date_of_birth, sex "
                    + "FROM demographic WHERE demographic_no = ?";
            try (ResultSet rs = LegacyJdbcQuery.getPreparedResultSet(sql, demographicNo)) {
                if (rs.next()) {
                    props.setProperty("demographic_no", Misc.getString(rs, "demographic_no"));
                    props.setProperty("c_pName", Misc.getString(rs, "pName"));
                    //props.setProperty("formDate", UtilDateUtilities.DateToString(new Date(), "yyyy/MM/dd"));
                    props.setProperty("formCreated", UtilDateUtilities.DateToString(new Date(), "dd/MM/yyyy"));
                    //props.setProperty("formEdited", UtilDateUtilities.DateToString(new Date(), "yyyy/MM/dd"));
                    java.util.Date dob = UtilDateUtilities.calcDate(Misc.getString(rs, "year_of_birth"), Misc.getString(rs, "month_of_birth"), Misc.getString(rs, "date_of_birth"));
                    props.setProperty("c_birthDate", UtilDateUtilities.DateToString(dob, "dd/MM/yyyy"));
                    //props.setProperty("age", String.valueOf(UtilDateUtilities.calcAge(dob)));
                }
            }
        } else {
            String sql = "SELECT * FROM formRourke2006 WHERE demographic_no = ? AND ID = ?";
            FrmRecordHelp frmRec = new FrmRecordHelp();
            frmRec.setDateFormat("dd/MM/yyyy");
            props = frmRec.getFormRecord(sql, demographicNo, existingID);
            sql = "SELECT demographic_no, CONCAT(last_name, ', ', first_name) AS pName, "
                    + "year_of_birth, month_of_birth, date_of_birth, sex "
                    + "FROM demographic WHERE demographic_no = ?";
            try (ResultSet rs = LegacyJdbcQuery.getPreparedResultSet(sql, demographicNo)) {

                if (rs.next()) {
                    String rourkeVal = props.getProperty("c_pName", "");
                    String demoVal = Misc.getString(rs, "pName");

                    if (!rourkeVal.equals(demoVal)) {
                        props.setProperty("c_pName", demoVal);
                        updated = "true";
                    }

                    rourkeVal = props.getProperty("c_birthDate", "");
                    java.util.Date dob = UtilDateUtilities.calcDate(Misc.getString(rs, "year_of_birth"), Misc.getString(rs, "month_of_birth"), Misc.getString(rs, "date_of_birth"));
                    demoVal = UtilDateUtilities.DateToString(dob, "dd/MM/yyyy");

                    if (!rourkeVal.equals(demoVal)) {
                        props.setProperty("c_birthDate", demoVal);
                        updated = "true";
                    }
                }
            }
        }
        props.setProperty("updated", updated);
        return props;
    }

    public int saveFormRecord(Properties props) throws SQLException {
        String demographic_no = props.getProperty("demographic_no");
        String sql = "SELECT * FROM formRourke2006 WHERE demographic_no=? AND ID=0";
        FrmRecordHelp frmRec = new FrmRecordHelp();
        frmRec.setDateFormat("dd/MM/yyyy");

        return frmRec.saveFormRecord(props, sql, demographic_no);
    }

    //////////////new/ Done By Jay////
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public boolean isFemale(int demo) {
        boolean retval = false;
        String str = "M";
        try {
            try (ResultSet rs = LegacyJdbcQuery.getPreparedResultSet("select sex from demographic where demographic_no = ?", demo)) {
                if (rs.next()) {
                    str = Misc.getString(rs, "sex");
                    if (str.equalsIgnoreCase("F")) {
                        retval = true;
                    }
                }
            }
        } catch (Exception exc) {
            MiscUtils.getLogger().error("Error", exc);
        }
        return retval;
    }

    /** Read growth data for the chart and saved revision already authorized by Frm2Action. */
    @Override
    public Properties getGraph(LoggedInInfo actor, int patient, int source) {
        if (actor == null || patient <= 0 || source <= 0) throw new IllegalArgumentException("Invalid growth chart");
        return getGraph(patient, source);
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    @Override
    public Properties getGraph(int demographicNo, int existingID) {
        if (existingID == 0) return new Properties();
        return SpringUtils.getBean(RourkeGrowthDao.class).fourGuide(demographicNo, existingID);
    }

    public String findActionValue(String submit) throws SQLException {
        return ((new FrmRecordHelp()).findActionValue(submit));
    }

    public String createActionURL(String where, String action, String demoId, String formId) throws SQLException {
        return ((new FrmRecordHelp()).createActionURL(where, action, demoId, formId));
    }

}
