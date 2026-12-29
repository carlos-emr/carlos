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


package io.github.carlos_emr.carlos.encounter.oscarMeasurements;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collection;
import java.util.Date;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.Hashtable;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementsDataBean;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementsDataBeanHandler;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * @author jay
 */
public class MeasurementInfo {
    private static Logger log = MiscUtils.getLogger();

    /** One reminder with the item it is about, so that a rule can still hide the item afterwards. */
    private record Reminder(String measurement, String message) {
    }

    private final List<Reminder> warnings = new ArrayList<>();
    Hashtable<String, String> warningHash = new Hashtable<String, String>();
    private final List<Reminder> recommendations = new ArrayList<>();
    Hashtable<String, String> recommendationHash = new Hashtable<String, String>();
    HashMap<String, Boolean> hiddens = new HashMap<String, Boolean>();
    /** The items that are preventions, by item name; see {@link #getPreventions}. */
    private final Map<String, LastPrevention> preventions = new HashMap<>();
    private Locale locale = Locale.getDefault();

    ArrayList measurementList = new ArrayList();
    Hashtable measurementHash = new Hashtable();
    ArrayList itemList = new ArrayList();
    String demographicNo = "";

    DemographicManager demographicManager = SpringUtils.getBean(DemographicManager.class);

    /**
     * Creates a new instance of MeasurementInfo
     */
    public MeasurementInfo(String demographic) {
        demographicNo = demographic;
    }

    /**
     * The items with a warning or a recommendation, which "Add overdue" offers for entry. An item
     * a rule hides for this patient is left out, as it is on the flowsheet.
     */
    public ArrayList getList() {
        ArrayList<String> list = new ArrayList<String>();

        Enumeration<String> e = warningHash.keys();
        while (e.hasMoreElements()) {
            list.add(e.nextElement());
        }

        e = recommendationHash.keys();
        while (e.hasMoreElements()) {
            list.add(e.nextElement());
        }

        list.removeIf(this::getHidden);
        return list;
    }

    public void log(String logMessage) {
        log.debug(logMessage);
    }

    public ArrayList getWarnings() {
        return messagesOfShownItems(warnings);
    }

    public ArrayList getRecommendations() {
        return messagesOfShownItems(recommendations);
    }

    /** Decided when the list is read: the rule that hides an item may run after its reminder's rule. */
    private ArrayList<String> messagesOfShownItems(List<Reminder> reminders) {
        ArrayList<String> messages = new ArrayList<>();
        for (Reminder reminder : reminders) {
            if (!getHidden(reminder.measurement())) {
                messages.add(reminder.message());
            }
        }
        return messages;
    }

    public boolean getHidden(String measurement) {
        if (hiddens.get(measurement) == null) return false;
        return hiddens.get(measurement);
    }

    public void setDemographic(String demographic) {
        demographicNo = demographic;
    }

    /**
     * Creates a new instance of MeasurementInfo
     */
    public MeasurementInfo() {
    }


    public void getMeasurements(List<String> list) {
        List<EctMeasurementsDataBean> readings = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            String measurement = list.get(i);
            EctMeasurementsDataBeanHandler ect = new EctMeasurementsDataBeanHandler(Integer.valueOf(demographicNo), measurement, false);
            Collection<EctMeasurementsDataBean> v = ect.getMeasurementsDataVector();
            readings.addAll(v);
            measurementList.add(new ArrayList(v));
            measurementHash.put(measurement, new ArrayList(v));
        }
        EctMeasurementsDataBeanHandler.populateSourceLabs(readings);
    }

    /**
     * Loads when each vaccine or screening test of the flowsheet was last given, from the patient's
     * preventions: the records its row shows and its link opens. The rules then judge a prevention
     * item by those records and not by measurements, which hold none for it.
     *
     * <p>When preventions cannot be read the reminder stays and says so: a failed read must not
     * look like a patient who is up to date.</p>
     *
     * @param loggedInInfo the user, for the right to read the chart and the language of the messages
     * @param flowsheet the flowsheet whose prevention items are wanted
     */
    public void getPreventions(LoggedInInfo loggedInInfo, MeasurementFlowSheet flowsheet) {
        if (loggedInInfo != null && loggedInInfo.getLocale() != null) {
            locale = loggedInInfo.getLocale();
        }
        for (String name : flowsheet.getMeasurementList()) {
            FlowSheetItem item = flowsheet.getFlowSheetItem(name);
            if (item != null && item.getMeasurementType() == null && item.getPreventionType() != null) {
                preventions.put(name, LastPrevention.read(loggedInInfo, item.getPreventionType(), demographicNo));
            }
        }
    }

    public ArrayList getMeasurementData(String measurement) {
        return (ArrayList) measurementHash.get(measurement);
    }

    public void addRecommendation(String measurement, String recommendationMessage) {
        recommendationHash.put(measurement, recommendationMessage);
        recommendations.add(new Reminder(measurement, recommendationMessage));
    }

    public void addWarning(String measurement, String warningMessage) {
        warningHash.put(measurement, warningMessage);
        warnings.add(new Reminder(measurement, warningMessage));
    }

    public void addHidden(String measurement, boolean hidden) {
        hiddens.put(measurement, hidden);
    }


    public boolean hasWarning(String measurement) {
        boolean warn = false;
        if (warningHash.get(measurement) != null) {
            warn = true;
        }
        return warn;
    }

    public boolean hasRecommendation(String measurement) {
        boolean warn = false;
        if (recommendationHash.get(measurement) != null) {
            warn = true;
        }
        return warn;
    }

    public String getRecommendation(String measurement) {
        return recommendationHash.get(measurement);
    }

    public String getWarning(String measurement) {
        return warningHash.get(measurement);
    }

//    public void setIndicationColour(String measurement,int threshold,String comparison){
//        ArrayList list = getMeasurementData(measurement);
//        if ( list != null){
//            for (int i =0; i < list.size(); i++){
//                EctMeasurementsDataBean mdata = (EctMeasurementsDataBean) list.get(i);
//                String val = mdata.getDataField();
//            }
//        }
//    }

    /**
     * The whole months since the item was last recorded, or -1 when no dated record is known. A
     * prevention item is answered from the patient's preventions once
     * {@link #getPreventions(LoggedInInfo, MeasurementFlowSheet)} has loaded them.
     */
    public int getLastDateRecordedInMonths(String measurement) {
        LastPrevention prevention = preventions.get(measurement);
        if (prevention != null) {
            return prevention.months();
        }
        int numMonths = -1;
        ArrayList list = getMeasurementData(measurement);
        Hashtable h = null;
        if (list != null && list.size() > 0) {
            //h = (Hashtable) list.get(0);
            EctMeasurementsDataBean mdata = (EctMeasurementsDataBean) list.get(0);
            Date date = mdata.getDateObservedAsDate();
            numMonths = getNumMonths(date, Calendar.getInstance().getTime());
        }

        //EctMeasurementsDataBeanHandler.getLast(demographicNo, measurement);
        //if (h != null ){
        //   Date date = (Date) h.get("dateObserved_date");
        //   numMonths = getNumMonths(date, Calendar.getInstance().getTime());
        //}
        log.debug("Returning the number of months " + numMonths);
        return numMonths;
    }

    public String getLastDateRecordedInMonthsMsg(String measurement) {
        LastPrevention prevention = preventions.get(measurement);
        if (prevention != null) {
            return prevention.message(locale);
        }
        String message = "";
        int numMonths = -1;
        ArrayList list = getMeasurementData(measurement);

        if (list != null && list.size() > 0) {

            EctMeasurementsDataBean mdata = (EctMeasurementsDataBean) list.get(0);
            Date date = mdata.getDateObservedAsDate();
            numMonths = getNumMonths(date, Calendar.getInstance().getTime());
        }

        log.debug("Returning the number of months " + message);

        if (numMonths == -1) {
            message = "has never been reviewed";
        } else {
            message = "hasn't been reviewed in " + numMonths + " months";
        }

        return message;
    }

    public int getLastValueAsInt(String measurement) {

        int value = -1; //TODO not sure how to handle a non int value.
        ArrayList list = getMeasurementData(measurement);
        Hashtable h = null;
        if (list != null && list.size() > 0) {
            EctMeasurementsDataBean mdata = (EctMeasurementsDataBean) list.get(0);
            try {
                value = Integer.parseInt(mdata.getDataField());
            } catch (Exception e) {
                MiscUtils.getLogger().error("Error", e);
            }
        }
        log.debug("Returning the number of months " + value);
        return value;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public int isDataEqualToYes(String measurement) {
        int v = 0;
        String str = "";
        ArrayList list = getMeasurementData(measurement);
        Hashtable h = null;
        if (list != null && list.size() > 0) {
            EctMeasurementsDataBean mdata = (EctMeasurementsDataBean) list.get(0);
            try {
                str = mdata.getDataField();
            } catch (Exception e) {
                MiscUtils.getLogger().error("Error", e);
            }
        }

        if (str.equalsIgnoreCase("yes")) {
            v = 1;
        }

        return v;
    }

    /*
     * Called by Drools - not sure how to pass in LoggedInInfo
     */
    public boolean getGender(String sex) {
        if (sex == null) return false;
        DemographicDao demographicDao = SpringUtils.getBean(DemographicDao.class);
        Demographic d = demographicDao.getDemographic(demographicNo);
        return (sex.trim().equals(d.getSex()));
    }

    /*
     *Called by Drools - not sure how to pass in LoggedInInfo
     */
    public int getAge() {
        DemographicDao demographicDao = SpringUtils.getBean(DemographicDao.class);
        Demographic d = demographicDao.getDemographic(demographicNo);
        return d.getAgeInYears();
    }


    private int getNumMonths(Date dStart, Date dEnd) {
        int i = 0;
        log.debug("Getting the number of months between " + dStart.toString() + " and " + dEnd.toString());
        Calendar calendar = Calendar.getInstance();
        calendar.setTime(dStart);
        while (calendar.getTime().before(dEnd) || calendar.getTime().equals(dEnd)) {
            calendar.add(Calendar.MONTH, 1);
            i++;
        }
        i--;
        if (i < 0) {
            i = 0;
        }
        return i;
    }
}
