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

import java.sql.SQLException;
import java.util.Collections;
import java.util.Hashtable;

import io.github.carlos_emr.carlos.db.ReusableReportConnection;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import io.github.carlos_emr.carlos.report.data.ConfiguredReportQuery;
import io.github.carlos_emr.carlos.report.data.ReportLimitNotice;

/**
 * The class should evaluate a query that has a count returned.  If the count is = 0 then false is returned if >0 is returned true
 *
 * @author jay
 */
public class SQLNumerator implements Numerator {
    String sql = null;
    String identifier = "count";
    String name = null;
    String id = null;
    String[] outputfields = null;
    Hashtable outputValues = null;

    String processString = "demographic_no";

    /**
     * Creates a new instance of SQLNumerator
     */
    public SQLNumerator() {

    }

    public void setSQL(String sql) {
        this.sql = sql;
    }

    public void setIdentifier(String identifier) {
        this.identifier = identifier;
    }

    public void parseOutputFields(String str) {
        if (str != null) {
            try {
                if (str.indexOf(",") != -1) {
                    outputfields = str.split(",");
                } else {
                    outputfields = new String[1];
                    outputfields[0] = str;
                }
            } catch (Exception e) {
                MiscUtils.getLogger().error("Clinical report numerator query failed — patient may be excluded from results", e);
            }
        }
    }

    public String[] getOutputFields() {

        return outputfields;
    }

    public Hashtable getOutputValues() {
        return outputValues;
    }


    //TODO:Do i change this to pull fields out of the query?
    public boolean evaluateOLD(String demographicNo) {
        requireSafePreventionSql(demographicNo);
        boolean evalTrue = false;

        try {

            ClinicalReportSqlTemplate.Bound query = boundFor(demographicNo);
            MiscUtils.getLogger().debug("SQL Statement: " + sql);
            for (var row : ConfiguredReportQuery.read(query.sql(), query.parameterArray()).rows()) {
                if (row.integer(identifier) > 0) evalTrue = true;
            }
            MiscUtils.getLogger().debug("demo " + demographicNo + " eval: " + evalTrue);
        } catch (Exception e) {
            // A row, size or time refusal is the user's to fix: RunClinicalReport2Action logs it once as a
            // warning and the error page names the limit. Only other failures are errors here.
            if (ReportLimitNotice.find(e) == null) {
                MiscUtils.getLogger().error("Clinical report numerator query failed", e);
            }
            throw new IllegalStateException("Clinical report could not be completed; narrow the filters or retry", e);
        }

        return evalTrue;
    }


    //The difference between this version of evaluate is that it evaluates true if there are any rows returned from the query.
    //as apposed to looking for the value of count(*).
    // change to get a list of params
    public boolean evaluate(LoggedInInfo loggedInInfo, String demographicNo) {
        return evaluate(demographicNo, ConfiguredReportQuery::readFirst);
    }

    /** Evaluates one of a report's many patients on the session that the report keeps for them. */
    boolean evaluate(String demographicNo, ReusableReportConnection session) {
        return evaluate(demographicNo, (query, values) -> ConfiguredReportQuery.readFirst(session, query, values));
    }

    @FunctionalInterface
    private interface FirstRow {
        ConfiguredReportQuery.Result read(String query, Object... values) throws SQLException;
    }

    private boolean evaluate(String demographicNo, FirstRow firstRow) {
        requireSafePreventionSql(demographicNo);
        boolean evalTrue = false;

        outputValues = null;
        try {

            ClinicalReportSqlTemplate.Bound query = boundFor(demographicNo);
            MiscUtils.getLogger().debug("SQL Statement: " + sql);
            var rows = firstRow.read(query.sql(), query.parameterArray()).rows();
            if (!rows.isEmpty()) {
                evalTrue = true;
                if (outputfields != null) {
                    outputValues = new Hashtable();
                    for (String field : outputfields) outputValues.put(field, rows.get(0).text(field));
                    outputValues.put("_evaluation", Boolean.TRUE);
                }
            }
            MiscUtils.getLogger().debug("demo " + demographicNo + " eval: " + evalTrue);
        } catch (Exception e) {
            // A row, size or time refusal is the user's to fix: RunClinicalReport2Action logs it once as a
            // warning and the error page names the limit. Only other failures are errors here.
            if (ReportLimitNotice.find(e) == null) {
                MiscUtils.getLogger().error("Clinical report numerator query failed", e);
            }
            throw new IllegalStateException("Clinical report could not be completed; narrow the filters or retry", e);
        }

        return evalTrue;
    }

    private void requireSafePreventionSql(String demographicNo) {
        if (io.github.carlos_emr.carlos.prevention.PreventionReadSafetyService.readsPreventions(sql)) {
            io.github.carlos_emr.carlos.prevention.PreventionData.requireExactDates(Integer.valueOf(demographicNo));
        }
    }


    public String getId() {
        return id;
    }

    public String getNumeratorName() {
        return name;
    }

    public void setNumeratorName(String name) {
        this.name = name;
    }

    public void setId(String id) {
        this.id = id;
    }

    String[] replaceKeys = null;
    Hashtable replaceableValues = null;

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
                MiscUtils.getLogger().error("Clinical report numerator query failed — patient may be excluded from results", e);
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

    /**
     * The query with the patient's number bound to every {@code ${demographic_no}}. The shipped queries
     * quote the placeholder ({@code '${demographic_no}'}), as OSCAR pasted the number into the SQL; the
     * quoted literal is bound whole, so it is a bind marker and not the text {@code '?'} (#6942).
     *
     * @param demographicNo the patient's number
     * @return the statement and its values, in bind-marker order
     */
    private ClinicalReportSqlTemplate.Bound boundFor(String demographicNo) {
        return ClinicalReportSqlTemplate.bind(sql, Collections.singletonMap(processString, demographicNo));
    }

    /** The statement {@link #evaluate} runs, whichever patient it is for. */
    String parameterizedSqlForProcessString() {
        return boundFor("").sql();
    }

}
