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


/*
 * Created on 2005-7-22
 */
package io.github.carlos_emr.carlos.report.data;

import java.sql.SQLException;
import java.util.Vector;

import io.github.carlos_emr.carlos.commn.dao.ReportConfigDao;
import io.github.carlos_emr.carlos.commn.model.ReportConfig;
import io.github.carlos_emr.carlos.utility.SpringUtils;


/**
 * @author yilee18
 */
public class RptReportConfigData {

    private final ReportConfigDao dao = SpringUtils.getBean(ReportConfigDao.class);

    static int parseReportId(String reportId) throws SQLException {
        try {
            return Integer.parseInt(reportId);
        } catch (NumberFormatException e) {
            throw new SQLException("Invalid report identifier", e);
        }
    }

    static String text(String value) {
        return value == null ? "" : value.trim();
    }

    // 0 - name; 1 - caption
    public Vector[] getConfigFieldName(String saveAs, String reportId) throws SQLException {
        Vector[] ret = {new Vector(), new Vector()};
        for (ReportConfig r : dao.findByReportIdAndSave(parseReportId(reportId), saveAs)) {
            String field = text(r.getName());
            if (field.matches(RptTableShadowFieldConst.fieldName)) continue;
            ret[0].add(text(r.getTableName()) + "." + field);
            ret[1].add(text(r.getCaption()).isEmpty() ? field : text(r.getCaption()));
        }
        return ret;
    }

    // 0 - name; 1 - caption
    public Vector[] getAllFieldNameValue(String saveAs, String reportId) throws SQLException {
        Vector[] ret = new Vector[2];
        //Vector vecFieldCaption = new Vector();
        //Vector vecFieldName = new Vector();
        Vector[] vecField = getConfigFieldName(saveAs, reportId);
        //vecFieldName.addAll(vecField[0]);
        //vecFieldCaption.addAll(vecField[1]);
        ret[0] = vecField[0]; //vecFieldName;
        ret[1] = vecField[1]; //vecFieldCaption;
        return ret;
    }
}
