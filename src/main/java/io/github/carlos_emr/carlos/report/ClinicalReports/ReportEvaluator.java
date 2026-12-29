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
import java.util.ArrayList;
import java.util.Collection;
import java.util.Hashtable;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.apache.commons.csv.CSVFormat;
import io.github.carlos_emr.carlos.utility.SpreadsheetCsv;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.ReportRun;

import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementsDataBean;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementsDataBeanHandler;
import io.github.carlos_emr.carlos.mds.data.ProviderData;

/**
 * @author Jay
 */
public class ReportEvaluator {

    /**
     * Creates a new instance of ReportEvaluator
     */
    int denominatorCount = 0;
    int numeratorCount = 0;
    Denominator denominator = null;
    Numerator numerator = null;
    Numerator numerator2 = null;
    Numerator[] numerators = new Numerator[11];

    private ArrayList<Hashtable<String, Object>> reportResultList = null;

    private boolean metadataSnapshotted = false;
    private String numeratorNameSnapshot = null;
    private String denominatorNameSnapshot = null;
    private boolean hasReplaceableValuesSnapshot = false;
    private String[] replaceableKeysSnapshot = null;
    private Map<String, Object> replaceableValuesSnapshot = null;

    // Names this run report in the session's Clinical Reports list. "Del" posts it, so a repeated or stale
    // post cannot remove whichever report has since moved into a position.
    private final String key = UUID.randomUUID().toString();


    public ReportEvaluator() {
    }

    /**
     * @return a random key, fixed for this run report, that the Clinical Reports page posts to remove it
     */
    public String getKey() {
        return key;
    }

    public void evaluate(LoggedInInfo loggedInInfo, Denominator deno, Numerator numer) {
        evaluate(loggedInInfo, deno, numer, null, null, true);
    }

    public void evaluate(LoggedInInfo loggedInInfo, Denominator deno, Numerator numer, Numerator[] numer2) {
        evaluate(loggedInInfo, deno, numer, numer2, null, true);
    }

    public void evaluate(LoggedInInfo loggedInInfo, Denominator deno, Numerator numer, List<Map.Entry<String, String>> additionalFields) {
        evaluate(loggedInInfo, deno, numer, null, additionalFields, true);
    }

    /**
     * Evaluates denominator entries against the primary and additional numerators
     * and adds the resulting report rows.
     *
     * @param loggedInInfo LoggedInInfo the current login context
     * @param deno Denominator the denominator whose entries are evaluated
     * @param numer Numerator the primary numerator
     * @param numers Numerator[] at least eleven additional numerator slots,
     *               checked at indices 0 through 10; individual slots may be null
     * @param additionalFields List&lt;Map.Entry&lt;String, String&gt;&gt; measurement fields
     *                         to add; may be null
     * @param includeFalseResults boolean whether to include rows with false results
     */
    public void evaluate(LoggedInInfo loggedInInfo, Denominator deno, Numerator numer, Numerator[] numers, List<Map.Entry<String, String>> additionalFields, boolean includeFalseResults) {
        denominator = deno;
        numerator = numer;
        this.numerators = numers;
        this.numeratorNameSnapshot = numer.getNumeratorName();
        this.denominatorNameSnapshot = deno.getDenominatorName();
        this.hasReplaceableValuesSnapshot = deno.hasReplaceableValues();
        if (this.hasReplaceableValuesSnapshot) {
            String[] keys = deno.getReplaceableKeys();
            this.replaceableKeysSnapshot = keys == null ? new String[0] : keys.clone();
            Hashtable<?, ?> vals = deno.getReplaceableValues();
            Map<String, Object> copy = new java.util.HashMap<>();
            if (vals != null) {
                vals.forEach((k, v) -> copy.put(String.valueOf(k), v));
            }
            this.replaceableValuesSnapshot = java.util.Collections.unmodifiableMap(copy);
        }
        this.metadataSnapshotted = true;
        try {
            // One database session for the whole report. A login for every patient and numerator is
            // slow, and could end the report part way through when other users run reports.
            ReportRun.call(() -> {
                evaluatePatients(loggedInInfo, deno, numer, numers, additionalFields, includeFalseResults);
                return null;
            });
        } catch (SQLException e) {
            throw new IllegalStateException("Clinical report could not be completed; narrow the filters or retry", e);
        }
    }

    private void evaluatePatients(LoggedInInfo loggedInInfo, Denominator deno, Numerator numer, Numerator[] numers,
                                  List<Map.Entry<String, String>> additionalFields, boolean includeFalseResults)
            throws SQLException {
        List demoList = deno.getDenominatorList();
        // Some numerators never query SQL. They must not keep the session from other reports.
        ReportRun.release();
        denominatorCount = demoList.size();
        setReportResultList(new ArrayList<Hashtable<String, Object>>());
        for (int i = 0; i < demoList.size(); i++) {
            String demo = (String) demoList.get(i);
            boolean bool = numer.evaluate(loggedInInfo, demo);

            boolean bool2 = true;
            for (int x = 0; x < 11; x++) {
                if (numers[x] != null) {
                    boolean res = numers[x].evaluate(loggedInInfo, demo);
                    if (!res) {
                        bool2 = false;
                    }
                }
            }

            //Object obj = numer.getOutputValues();  // PROBLEM IS THAT THIS WILL ALWAYS HAVE A VALUE
            Hashtable<String, Object> h = new Hashtable<String, Object>();
            h.put("_demographic_no", demo);
            h.put("_report_result", Boolean.valueOf(bool && bool2));

            if (additionalFields != null) {
                for (Map.Entry<String, String> field : additionalFields) {
                    String key = field.getKey();
                    String val = field.getValue();

                    EctMeasurementsDataBeanHandler ect = new EctMeasurementsDataBeanHandler(Integer.valueOf(demo), val, false);
                    Collection<EctMeasurementsDataBean> v = ect.getMeasurementsDataVector();
                    //Execute for the value and attach it to the key in the hashtable
                    //Object obj =
                    if (v.iterator().hasNext()) {
                        h.put(key, v.iterator().next());
                    }

                }
            }


            if (includeFalseResults) {
                getReportResultList().add(h);
            } else {
                if (bool && bool2) {
                    getReportResultList().add(h);
                }
            }

//            if (obj != null){
//                getReportResultList().add(obj);
//            }
            if (bool && bool2) {
                numeratorCount++;
            }

        }

    }

    public int getDenominatorCount() {
        return denominatorCount;
    }

    public int getNumeratorCount() {
        return numeratorCount;
    }

    public float getPercentage() {
        float percentage = 0;
        try {
            percentage = ((float) getNumeratorCount() / (float) getDenominatorCount()) * 100;
        } catch (java.lang.ArithmeticException arithEx) {
            MiscUtils.getLogger().error("Error", arithEx);
            //request.setAttribute("divisionByZero",denominatorId);
            percentage = 0;
        }
        return percentage;
    }

    public int getPercentageInt() {
        return Float.valueOf(getPercentage()).intValue();
    }


    //TODO:HACK for now! replace with something more flexible
    public String getCSV() {
        List<String> cells = new ArrayList<>();
        if (metadataSnapshotted) {
            if (hasReplaceableValuesSnapshot) {
                String providerNo = (String) replaceableValuesSnapshot.get("provider_no");
                cells.add(getProviderStringName(providerNo));
            }
        } else if (denominator != null && denominator.hasReplaceableValues()) {
            Hashtable<?, ?> vals = denominator.getReplaceableValues();
            String providerNo = vals == null ? null : (String) vals.get("provider_no");
            cells.add(getProviderStringName(providerNo));
        }
        cells.add(String.valueOf(getNumeratorCount()));
        cells.add(String.valueOf(getDenominatorCount()));
        cells.add(String.valueOf(getPercentageInt()));
        return CSVFormat.DEFAULT.format(cells.stream().map(SpreadsheetCsv::sanitizeCell).toArray());
    }


    public String getName() {
        StringBuilder name = new StringBuilder();
        if (metadataSnapshotted) {
            name.append(numeratorNameSnapshot);
            name.append("/");
            name.append(denominatorNameSnapshot);
            if (hasReplaceableValuesSnapshot) {
                name.append(" (");
                for (String repKey : replaceableKeysSnapshot) {
                    MiscUtils.getLogger().debug("repKeys " + repKey);
                    if ("provider_no".equals(repKey)) {
                        name.append("Provider: " + getProviderStringName("" + replaceableValuesSnapshot.get(repKey)));
                    } else {
                        name.append(repKey + ":" + replaceableValuesSnapshot.get(repKey));
                    }
                }
                name.append(")");
            }
        } else {
            name.append(numerator != null ? numerator.getNumeratorName() : "");
            name.append("/");
            name.append(denominator != null ? denominator.getDenominatorName() : "");
            if (denominator != null && denominator.hasReplaceableValues()) {
                name.append(" (");
                String[] repKeys = denominator.getReplaceableKeys();
                Hashtable<?, ?> repVals = denominator.getReplaceableValues();
                if (repKeys != null && repVals != null) {
                    for (String repKey : repKeys) {
                        if ("provider_no".equals(repKey)) {
                            name.append("Provider: " + getProviderStringName("" + repVals.get(repKey)));
                        } else {
                            name.append(repKey + ":" + repVals.get(repKey));
                        }
                    }
                }
                name.append(")");
            }
        }

        return name.toString();
    }

    private String getProviderStringName(String providerNo) {
        return ProviderData.getProviderName(providerNo);
    }

    //private String getProvider

    public ArrayList<Hashtable<String, Object>> getReportResultList() {
        return reportResultList;
    }

    public void setReportResultList(ArrayList<Hashtable<String, Object>> reportResultList) {
        this.reportResultList = reportResultList;
    }
}
