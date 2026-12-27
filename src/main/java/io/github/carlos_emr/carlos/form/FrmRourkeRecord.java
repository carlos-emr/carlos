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
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import io.github.carlos_emr.carlos.db.LegacyJdbcQuery;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

public class FrmRourkeRecord extends FrmRecord {
    private static Logger logger = MiscUtils.getLogger();


    public Properties getFormRecord(LoggedInInfo loggedInInfo, int demographicNo, int existingID)
            throws SQLException {
        Properties props = new Properties();

        if (existingID <= 0) {

            String sql = "SELECT demographic_no, CONCAT(last_name, ', ', first_name) AS pName, "
                    + "year_of_birth, month_of_birth, date_of_birth, sex "
                    + "FROM demographic WHERE demographic_no = ?";
            ResultSet rs = LegacyJdbcQuery.getPreparedResultSet(sql, demographicNo);
            if (rs.next()) {
                props.setProperty("demographic_no", Misc.getString(rs, "demographic_no"));
                props.setProperty("c_pName", Misc.getString(rs, "pName"));
                props.setProperty("formDate", UtilDateUtilities.DateToString(new Date(), "yyyy/MM/dd"));
                props.setProperty("formCreated", UtilDateUtilities.DateToString(new Date(), "yyyy/MM/dd"));
                //props.setProperty("formEdited", UtilDateUtilities.DateToString(new Date(), "yyyy/MM/dd"));
                java.util.Date dob = UtilDateUtilities.calcDate(Misc.getString(rs, "year_of_birth"), Misc.getString(rs, "month_of_birth"), Misc.getString(rs, "date_of_birth"));
                props.setProperty("c_birthDate", UtilDateUtilities.DateToString(dob, "yyyy/MM/dd"));
                //props.setProperty("age", String.valueOf(UtilDateUtilities.calcAge(dob)));
            }
            rs.close();
        } else {
            String sql = "SELECT * FROM formRourke WHERE demographic_no = ? AND ID = ?";
            props = (new FrmRecordHelp()).getFormRecord(sql, demographicNo, existingID);
        }

        return props;
    }

    public int saveFormRecord(Properties props) throws SQLException {
        String demographic_no = props.getProperty("demographic_no");
        String sql = "SELECT * FROM formRourke WHERE demographic_no=? AND ID=0";

        return ((new FrmRecordHelp()).saveFormRecord(props, sql, demographic_no));
    }

    //////////////new/ Done By Jay////
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public boolean isFemale(int demo) {
        boolean retval = false;
        ResultSet rs;
        String str = "M";
        try {
            rs = LegacyJdbcQuery.getPreparedResultSet("select sex from demographic where demographic_no = ?", demo);
            if (rs.next()) {
                str = Misc.getString(rs, "sex");
                if (str.equalsIgnoreCase("F")) {
                    retval = true;
                }
            }
            rs.close();
        } catch (Exception exc) {
            MiscUtils.getLogger().error("Error", exc);
        }
        return retval;
    }
///////////////////////////////////

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    @Override
    public Properties getGraph(int demographicNo, int existingID) {
        if (existingID == 0) return new Properties();
        return SpringUtils.getBean(RourkeGrowthDao.class).original(demographicNo, existingID);
    }

    public static double age(String dob, String today) {
        double age = -1;

        try {
            Date tToday = (UtilDateUtilities.StringToDate(today, "yyyy/MM/dd"));

            Date tDob = (UtilDateUtilities.StringToDate(dob, "yyyy/MM/dd"));

            age = (tToday.getTime() - tDob.getTime()) / (1000 * 3600 * 24);
            double daysPerMonth = 30.4375;
            age = age / daysPerMonth; // the approximate number of days in a month
        } catch (Exception ex) {
            logger.error("", ex);
        }
        return age;
    }


    public String findActionValue(String submit) throws SQLException {
        return ((new FrmRecordHelp()).findActionValue(submit));
    }

    public String createActionURL(String where, String action, String demoId, String formId) throws SQLException {
        return ((new FrmRecordHelp()).createActionURL(where, action, demoId, formId));
    }

}
