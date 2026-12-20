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


package io.github.carlos_emr.carlos.encounter.oscarMeasurements.util;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.demographic.data.DemographicData;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementsDataBean;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementsDataBeanHandler;

import java.util.*;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * @author jay
 */
public class MeasurementDSHelper {
    private static Logger log = MiscUtils.getLogger();

    EctMeasurementsDataBean mdb = null;
    java.util.Date dob = null;
    String sex = null;
    String demographic_no = null;
    boolean problem = false;
    private boolean inRange = false;

    /**
     * Creates a new instance of MeasurementDSHelper
     */
    public MeasurementDSHelper() {
    }

    public void log(String logMessage) {
        log.debug(logMessage);
    }

    public MeasurementDSHelper(LoggedInInfo loggedInInfo, String demo) {
        log.debug("sdfsdf ==" + demo);
        demographic_no = demo;
        DemographicData dd = new DemographicData();
        dob = dd.getDemographicDOB(loggedInInfo, demo);
        sex = dd.getDemographicSex(loggedInInfo, demo);

        log.debug("goin out");
    }

    public MeasurementDSHelper(LoggedInInfo loggedInInfo, EctMeasurementsDataBean mdb) {
        this.mdb = mdb;
        DemographicData dd = new DemographicData();
        dob = dd.getDemographicDOB(loggedInInfo, mdb.getDemo());
        sex = dd.getDemographicSex(loggedInInfo, mdb.getDemo());

    }

    /**
     * Selects the first measurement in the handler's existing order without loading unused lab provenance.
     * @param measurementType measurement type to select
     * @return true when a measurement was selected
     */
    public boolean setMeasurement(String measurementType) {
        boolean setM = false;
        log.debug("demo " + this.demographic_no + " type " + measurementType);
        EctMeasurementsDataBeanHandler mdbh = new EctMeasurementsDataBeanHandler(Integer.valueOf(this.demographic_no), measurementType, false);
        Collection col = mdbh.getMeasurementsDataVector();
        if (col.size() > 0) {
            this.mdb = (EctMeasurementsDataBean) col.iterator().next();
            setM = true;
        }


        return setM;
    }

    /**
     * Selects a measurement within the existing observation-date window without reading lab provenance.
     * @param measurementType measurement type to select
     * @param startDate start of the observation window
     * @param endDate end of the observation window
     * @return true when a measurement was selected
     */
    public boolean setMeasurement(String measurementType, Date startDate, Date endDate) {
        boolean setM = false;
        log.debug("demo " + this.demographic_no + " type " + measurementType);
        EctMeasurementsDataBeanHandler mdbh = new EctMeasurementsDataBeanHandler(Integer.valueOf(this.demographic_no), measurementType, false);

        List<EctMeasurementsDataBean> col2 = new ArrayList<EctMeasurementsDataBean>();
        for (Object o : mdbh.getMeasurementsDataVector()) {
            EctMeasurementsDataBean edb = (EctMeasurementsDataBean) o;
            Date d = edb.getDateObservedAsDate();
            if (d != null) {

                if (startDate == null && endDate == null) {
                    col2.add(edb);
                }

                if (startDate != null && endDate != null) {
                    if (d.after(startDate) && d.before(endDate)) {
                        col2.add(edb);
                    }
                } else if (startDate != null && endDate == null) {
                    if (d.after(startDate)) {
                        col2.add(edb);
                    }
                } else if (startDate == null && endDate != null) {
                    if (d.before(endDate)) {
                        col2.add(edb);
                    }
                }

            }
        }
        if (col2.size() > 0) {
            this.mdb = col2.iterator().next();
            setM = true;
        }


        return setM;
    }


    public boolean hasProblem() {
        return problem;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public boolean isMale() {
        boolean ismale = false;
        if (sex != null && sex.trim().equalsIgnoreCase("M")) {
            ismale = true;
        }
        return ismale;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public boolean isFemale() {
        boolean isfemale = false;
        if (sex != null && sex.trim().equalsIgnoreCase("F")) {
            isfemale = true;
        }
        return isfemale;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public boolean isDataEqualTo(String str) {
        boolean equal = false;
        try {
            equal = mdb != null && mdb.getDataField() != null && mdb.getDataField().equalsIgnoreCase(str);
        } catch (Exception e) {
            MiscUtils.getLogger().error("Error processing " + str, e);
            problem = true;
        }
        return equal;
    }

    public double getDataAsDouble() {
        log.debug("dataAsDouble");

        String raw = mdb == null ? null : mdb.getDataField();
        if (raw != null) {
            // Historical labs sometimes store comparators with the numeric result.
            String value = raw.replace("<", "").replace(">", "").strip();
            if (!value.isEmpty()) {
                try {
                    double parsed = Double.parseDouble(value);
                    if (Double.isFinite(parsed)) {
                        return A1cPercent.appliesTo(mdb.getType()) ? A1cPercent.toPercent(parsed) : parsed;
                    }
                } catch (NumberFormatException ignored) {
                    // The rule's problem guard below handles unparseable measurements.
                }
            }
        }
        problem = true;
        return -1;
    }

    public double getNumberFromSplit(String delimiter, int number) {
        double component = numericComponent(delimiter, number);
        if (Double.isNaN(component)) {
            problem = true;
            return -1;
        }
        return component;
    }

    /**
     * Reads a component for a numeric target comparison. An unreadable component cannot
     * match a threshold and leaves the other component available to independent rules.
     *
     * @param delimiter the separator used by the measurement
     * @param index zero-based component index
     * @return the finite value, or NaN when the requested component is unknown
     */
    public double numericComponent(String delimiter, int index) {
        String data = mdb == null ? null : mdb.getDataField();
        if (data == null || delimiter == null || index < 0) return Double.NaN;
        try {
            String[] components = data.split(delimiter, -1);
            if (index >= components.length || components[index].isBlank()) return Double.NaN;
            double number = Double.parseDouble(components[index]);
            return Double.isFinite(number) ? number : Double.NaN;
        } catch (IllegalArgumentException ignored) {
            return Double.NaN;
        }
    }

    public void setIndicationColor(String c) {
        log.debug("SETTING COLOUR TO {}", c);
        if (mdb != null) {
            mdb.setIndicationColour(c);
        } else {
            log.warn("setIndicationColor('{}') called but no measurement data is loaded (mdb is null); colour will be lost", c);
        }
    }

    public boolean isInRange() {
        return inRange;
    }

    public void setInRange(boolean inRange) {
        this.inRange = inRange;
    }

    public String getDateObserved() {
        if (mdb == null) {
            return null;
        }
        return mdb.getDateObserved();
    }

    public int getLastDateRecordedInMths() {
        if (mdb == null) {
            throw new IllegalStateException(
                    "No measurement data loaded; call setMeasurement() before getLastDateRecordedInMths()");
        }
        int mths = 0;

        Date date = mdb.getDateObservedAsDate();
        Date now = new Date();
        Calendar calendar = Calendar.getInstance();
        calendar.setTime(date);
        while (calendar.getTime().before(now)) {
            calendar.add(Calendar.MONTH, 1);
            ++mths;
        }

        return mths;
    }

}
