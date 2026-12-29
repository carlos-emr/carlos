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


package io.github.carlos_emr.carlos.report.ClinicalReports;

import java.util.ArrayList;
import java.util.Enumeration;
import java.util.Hashtable;
import java.util.List;

import io.github.carlos_emr.carlos.utility.MiscUtils;

import io.github.carlos_emr.carlos.report.data.ConfiguredReportQuery;
import io.github.carlos_emr.carlos.report.data.ReportBusyNotice;
import io.github.carlos_emr.carlos.report.data.ReportLimitNotice;

/**
 * This is for straight SQLDenominators  not sure if it should return a more specialised list
 *
 * @author jay
 */
public class SQLDenominator implements Denominator {
    String sql = null;
    String exeSql = null;
    String resultString = "demographic_no";
    String name;
    String id;
    String[] replaceKeys = null;
    Hashtable replaceableValues = null;


    /**
     * Creates a new instance of SQLDenominator
     */
    public SQLDenominator() {
    }

    public void setSQL(String sql) {
        this.sql = sql;
    }

    public void setResultString(String str) {
        this.resultString = str;
    }

    public SQLDenominator copy() {
        SQLDenominator clone = new SQLDenominator();
        clone.id = this.id;
        clone.name = this.name;
        clone.sql = this.sql;
        clone.resultString = this.resultString;
        clone.replaceKeys = this.replaceKeys == null ? null : this.replaceKeys.clone();
        return clone;
    }

    public List getDenominatorList() {
        ArrayList list = new ArrayList();
        try {
            Object[] paramValues;
            String executedSql;
            if (replaceableValues != null) {
                MiscUtils.getLogger().debug("has replaceablevalues {}", replaceableValues.size());
                MiscUtils.getLogger().debug("before replace \n{}", sql);
                // The shipped queries quote the placeholder ('${provider_no}'); a quoted literal is bound
                // whole, so it is a bind marker and not the text '?' (#6942).
                ClinicalReportSqlTemplate.Bound query = ClinicalReportSqlTemplate.bind(sql, replaceableValues);
                executedSql = query.sql();
                paramValues = query.parameterArray();
            } else {
                MiscUtils.getLogger().debug("doesn't have replaceablevalues");
                executedSql = sql;
                paramValues = new Object[0];
                MiscUtils.getLogger().debug("sql {}", sql);
            }

            MiscUtils.getLogger().debug("SQL Statement: " + executedSql);
            list.addAll(ConfiguredReportQuery.identifierColumn(executedSql, resultString, paramValues));
        } catch (Exception e) {
            // A row, size or time refusal is the user's to fix: RunClinicalReportController logs it once as a
            // warning and the error page names the limit. A busy refusal only needs another try, and is also
            // logged once as a warning. Only other failures are errors here.
            if (ReportLimitNotice.find(e) == null && !ReportBusyNotice.causedBy(e)) {
                MiscUtils.getLogger().error("Clinical report denominator query failed", e);
            }
            throw new IllegalStateException("Clinical report could not be completed; narrow the filters or retry", e);
        }
        return list;
    }

    public String getDenominatorName() {
        return this.name;
    }

    public void setDenominatorName(String name) {
        this.name = name;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String replaceAll(String str, Hashtable replacers) {
        Enumeration e = replacers.keys();
        while (e.hasMoreElements()) {
            String processString = (String) e.nextElement();
            String replaceValue = (String) replacers.get(processString);
            str = str.replaceAll("\\$\\{" + processString + "\\}", replaceValue);
            MiscUtils.getLogger().debug(str);

        }
        return str;
    }

    public String[] getReplaceableKeys() {
        return replaceKeys;
    }

    public void parseReplaceValues(String str) {
        if (str != null) {
            try {
                MiscUtils.getLogger().debug("parsing string " + str);
                if (str.indexOf(",") != -1) {
                    replaceKeys = str.split(",");
                } else {
                    replaceKeys = new String[1];
                    replaceKeys[0] = str;
                }
            } catch (Exception e) {
                MiscUtils.getLogger().error("Error", e);
            }
        }
    }

    public boolean hasReplaceableValues() {
        boolean repVal = false;
        if (replaceKeys != null) {
            repVal = true;
        }
        return repVal;
    }

    public void setReplaceableValues(Hashtable vals) {
        replaceableValues = vals;
    }

    public Hashtable getReplaceableValues() {
        return replaceableValues;
    }


}
