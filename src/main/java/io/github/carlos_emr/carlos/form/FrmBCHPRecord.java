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

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Date;
import java.util.Properties;

import org.apache.commons.lang3.StringUtils;

import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import io.github.carlos_emr.carlos.login.DBHelp;
import io.github.carlos_emr.carlos.db.LegacyJdbcQuery;
import io.github.carlos_emr.carlos.phone.PhoneColumn;
import io.github.carlos_emr.carlos.providers.data.ProviderData;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;

public class FrmBCHPRecord extends FrmRecord {
    private String _dateFormat = "dd/MM/yyyy";

    public Properties getFormRecord(LoggedInInfo loggedInInfo, int demographicNo, int existingID) throws SQLException {
        Properties props = new Properties();

        if (existingID <= 0) {

            String providerNo = null;
            try (ResultSet rs = LegacyJdbcQuery.getPreparedResultSet("SELECT demographic_no, last_name, first_name, phone, phone2, hin,provider_no FROM demographic WHERE demographic_no = ?",
                    demographicNo)) {
                if (rs.next()) {
                    props.setProperty("demographic_no", rs.getString("demographic_no"));
                    props.setProperty("formCreated", UtilDateUtilities.DateToString(new Date(),
                            _dateFormat));
                    // props.setProperty("formEdited",
                    // UtilDateUtilities.DateToString(new Date(),_dateFormat));
                    props.setProperty("pg1_patientName", rs.getString("last_name") + ", " + rs.getString("first_name"));
                    props.setProperty("pg1_phn", StringUtils.defaultString(rs.getString("hin")));
                    props.setProperty("pg1_phone", chartPhones(rs));
                    props.setProperty("pg1_formDate", UtilDateUtilities
                            .DateToString(new Date(), _dateFormat));
                    providerNo = rs.getString("provider_no");
                }
            }

            if (providerNo != null && !providerNo.trim().equals("")) {
                ProviderData proData = new ProviderData();
                proData.getProvider(providerNo);

                props.setProperty("pg1_msp", StringUtils.defaultString(proData.getOhip_no()));
                props.setProperty("pg1_md", "Dr. " + proData.getLast_name());

            }
        } else {
            String sql = "SELECT * FROM formBCHP WHERE demographic_no = ? AND ID = ?";
            FrmRecordHelp frh = new FrmRecordHelp();
            frh.setDateFormat(_dateFormat);
            props = (frh).getFormRecord(sql, demographicNo, existingID);

            ResultSet rs = DBHelp.searchDBRecord("SELECT last_name, first_name, address, city, province, postal, phone,phone2, hin FROM demographic WHERE demographic_no = ?",
                    demographicNo);
            if (rs.next()) {
                props.setProperty("pg1_patientName_cur", rs.getString("last_name") + ", " + rs.getString("first_name"));
                props.setProperty("pg1_phn_cur", StringUtils.defaultString(rs.getString("hin")));
                props.setProperty("pg1_phone_cur", chartPhones(rs));
            }
        }
        return props;
    }

    private static String chartPhones(ResultSet row) throws SQLException {
        return StringUtils.defaultString(PhoneColumn.shown(row.getString("phone"))) + "  "
                + StringUtils.defaultString(PhoneColumn.shown(row.getString("phone2")));
    }

    public int saveFormRecord(Properties props) throws SQLException {
        String demographic_no = props.getProperty("demographic_no");
        String sql = "SELECT * FROM formBCHP WHERE demographic_no=? AND ID=0";

        FrmRecordHelp frh = new FrmRecordHelp();
        frh.setDateFormat(_dateFormat);
        return ((frh).saveFormRecord(props, sql, demographic_no));
    }

    public Properties getPrintRecord(int demographicNo, int existingID) throws SQLException {
        String sql = "SELECT * FROM formBCHP WHERE demographic_no = ? AND ID = ?";
        FrmRecordHelp frh = new FrmRecordHelp();
        frh.setDateFormat(_dateFormat);
        return ((frh).getPrintRecord(sql, demographicNo, existingID));
    }

    public String findActionValue(String submit) throws SQLException {
        FrmRecordHelp frh = new FrmRecordHelp();
        frh.setDateFormat(_dateFormat);
        return ((frh).findActionValue(submit));
    }

    public String createActionURL(String where, String action, String demoId, String formId) throws SQLException {
        FrmRecordHelp frh = new FrmRecordHelp();
        frh.setDateFormat(_dateFormat);
        return ((frh).createActionURL(where, action, demoId, formId));
    }

}
