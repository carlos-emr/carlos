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
import java.util.Date;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

import org.apache.commons.lang3.StringUtils;

import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import io.github.carlos_emr.SxmlMisc;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;

public class FrmBCAR2007Record extends FrmRecord {
    /**
     * The Edinburgh depression scale with its total, and the number of drinks of the TWEAK questions, also in the edition of
     * 2012. In each of them 0 is an answer, for example "Never" to thoughts of self-harm, so a question that nobody answered
     * must stay without a value at every save.
     */
    static final Set<String> SCALE_COLUMNS = Set.of("ar2_EPDS1", "ar2_EPDS2", "ar2_EPDS3", "ar2_EPDS4", "ar2_EPDS5", "ar2_EPDS6",
            "ar2_EPDS7", "ar2_EPDS8", "ar2_EPDS9", "ar2_EPDS10", "ar2_EPDSscore", "ar2_tweakT");

    private String _dateFormat = "dd/MM/yyyy";

    private DemographicExtDao demographicExtDao = SpringUtils.getBean(DemographicExtDao.class);

    public Properties getFormRecord(LoggedInInfo loggedInInfo, int demographicNo, int existingID) throws SQLException {

        Demographic demo = null;
        Properties props = new Properties();

        if (existingID <= 0) {

            demo = demographicManager.getDemographic(loggedInInfo, demographicNo);

            if (demo != null) {
                java.util.Date date = UtilDateUtilities.calcDate(demo.getYearOfBirth(), demo.getMonthOfBirth(), demo.getDateOfBirth());
                props.setProperty("demographic_no", demo.getDemographicNo().toString());
                props.setProperty("formCreated", UtilDateUtilities.DateToString(new Date(), _dateFormat));

                props.setProperty("c_surname", StringUtils.defaultString(demo.getLastName()));
                props.setProperty("c_givenName", StringUtils.defaultString(demo.getFirstName()));
                props.setProperty("c_address", StringUtils.defaultString(demo.getAddress()));
                props.setProperty("c_city", StringUtils.defaultString(demo.getCity()));
                props.setProperty("c_province", StringUtils.defaultString(demo.getProvince()));
                props.setProperty("c_postal", StringUtils.defaultString(demo.getPostal()));
                props.setProperty("c_phn", StringUtils.defaultString(demo.getHin()));
                props.setProperty("pg1_dateOfBirth", UtilDateUtilities.DateToString(date, _dateFormat));
                props.setProperty("pg1_age", String.valueOf(UtilDateUtilities.calcAge(date)));
                props.setProperty("c_phone", demo.getPhone());
                props.setProperty("c_phoneAlt1", demo.getPhone2());
                props.setProperty("pg1_formDate", UtilDateUtilities.DateToString(new Date(), _dateFormat));
                props.setProperty("pg2_formDate", UtilDateUtilities.DateToString(new Date(), _dateFormat));
                props.setProperty("pg3_formDate", UtilDateUtilities.DateToString(new Date(), _dateFormat));

                String rd = SxmlMisc.getXmlContent(demo.getFamilyDoctor(), "rd");
                rd = rd != null ? rd : "";
                props.setProperty("pg1_famPhy", rd);

                Map<String, String> demoExt = demographicExtDao.getAllValuesForDemo(demographicNo);
                String cell = demoExt.get("demo_cell");
                if (cell != null) {
                    props.setProperty("c_phoneAlt2", cell);
                }
            }
        } else {
            String sql = "SELECT * FROM formBCAR2007 WHERE demographic_no = ? AND ID = ?";
            FrmRecordHelp frh = new FrmRecordHelp();
            frh.setDateFormat(_dateFormat);
            props = (frh).getFormRecord(sql, demographicNo, existingID);

            demo = demographicManager.getDemographic(loggedInInfo, demographicNo);

            if (demo != null) {
                props.setProperty("c_surname_cur", StringUtils.defaultString(demo.getLastName()));
                props.setProperty("c_givenName_cur", StringUtils.defaultString(demo.getFirstName()));
                props.setProperty("c_address_cur", StringUtils.defaultString(demo.getAddress()));
                props.setProperty("c_city_cur", StringUtils.defaultString(demo.getCity()));
                props.setProperty("c_province_cur", StringUtils.defaultString(demo.getProvince()));
                props.setProperty("c_postal_cur", StringUtils.defaultString(demo.getPostal()));
                props.setProperty("c_phn_cur", StringUtils.defaultString(demo.getHin()));
                props.setProperty("c_phone_cur", demo.getPhone());
                props.setProperty("c_phoneAlt1_cur", demo.getPhone2());
                Map<String, String> demoExt = demographicExtDao.getAllValuesForDemo(demographicNo);
                String cell = demoExt.get("demo_cell");
                if (cell != null) {
                    props.setProperty("c_phoneAlt2_cur", cell);
                }
            }
        }
        return props;
    }

    public int saveFormRecord(Properties props) throws SQLException {
        String demographic_no = props.getProperty("demographic_no");
        String sql = "SELECT * FROM formBCAR2007 WHERE demographic_no=? AND ID=0";

        FrmRecordHelp frh = new FrmRecordHelp();
        frh.setDateFormat(_dateFormat);
        frh.setUnansweredWhenEmpty(SCALE_COLUMNS);
        return ((frh).saveFormRecord(props, sql, demographic_no));
    }

    public Properties getPrintRecord(int demographicNo, int existingID) throws SQLException {
        String sql = "SELECT * FROM formBCAR2007 WHERE demographic_no = ? AND ID = ?";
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
