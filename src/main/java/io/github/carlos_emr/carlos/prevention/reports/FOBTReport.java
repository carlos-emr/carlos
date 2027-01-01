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


package io.github.carlos_emr.carlos.prevention.reports;

import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.stream.Stream;
import java.util.Calendar;
import java.util.Collection;
import java.util.Date;
import java.util.Hashtable;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementsDataBean;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementsDataBeanHandler;
import io.github.carlos_emr.carlos.prevention.PreventionData;
import io.github.carlos_emr.carlos.prevention.dto.PreventionSourceUnavailableException;
import io.github.carlos_emr.carlos.prevention.pageUtil.PreventionReportDisplay;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * @author jay
 */
public class FOBTReport implements PreventionReport {
    private static Logger log = MiscUtils.getLogger();


    /**
     * Creates a new instance of FOBTReport
     */
    public FOBTReport() {
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public Hashtable<String, Object> runReport(LoggedInInfo loggedInInfo, ArrayList<ArrayList<String>> list, Date asofDate) {

        int inList = 0;
        int unreadable = 0;
        double done = 0, doneWithGrace = 0;
        ArrayList<PreventionReportDisplay> returnReport = new ArrayList<PreventionReportDisplay>();

        for (int i = 0; i < list.size(); i++) {//for each  element in arraylist
            ArrayList<String> fieldList = list.get(i);
            Integer demo = Integer.valueOf(fieldList.get(0));

            //search   prevention_date prevention_type  deleted   refused
            // Both reads decide this patient's row, so either failing makes the row unreadable.
            ArrayList<Map<String, Object>> prevs;
            ArrayList<Map<String, Object>> colonoscopies;
            try {
                prevs = PreventionData.getExactPreventionData(loggedInInfo, "FOBT", demo);
                colonoscopies = PreventionData.getExactPreventionData(loggedInInfo, "COLONOSCOPY", demo);
            } catch (PreventionSourceUnavailableException unavailable) {
                // One unreadable chart must neither abort the report nor vanish from it: the
                // patient is listed as "could not be read" and counted for the page's notice.
                returnReport.add(PreventionReportDisplay.unreadable(demo));
                PreventionData.logUnreadable("FOBT prevention report", demo);
                unreadable++;
                continue;
            }

            PreventionReportDisplay unknown = PreventionReportUtil.unknownOutcome(demo, asofDate,
                    Stream.concat(prevs.stream(), colonoscopies.stream()));
            if (unknown != null) {
                returnReport.add(unknown);
                continue;
            }
            ArrayList<Map<String, Object>> noFutureItems = removeFutureItems(prevs, asofDate);

            ColonoscopyWindow window = colonoscopyWindow(colonoscopies, asofDate);
            PreventionReportDisplay uncertain = PreventionReportUtil.uncertainScreening(demo, prevs, noFutureItems, asofDate);
            PreventionReportDisplay prd = new PreventionReportDisplay();
            prd.demographicNo = demo;
            prd.bonusStatus = "N";
            prd.billStatus = "N";
            Date prevDate = null;
            if (ineligible(noFutureItems) || PreventionReportUtil.hasUncertainExclusion(prevs, asofDate)
                    || window == ColonoscopyWindow.INSIDE) {
                prd.rank = 5;
                prd.lastDate = "------";
                prd.state = "Ineligible";
                prd.numMonths = "------";
                prd.color = "grey";
                inList++;
            } else if (window == ColonoscopyWindow.UNCERTAIN || uncertain != null) {
                // Keep any partial FOBT history and never display a colonoscopy date as a completed FOBT.
                if (window == ColonoscopyWindow.UNCERTAIN
                        && (uncertain == null || !PreventionReportDisplay.STATE_ELIGIBILITY_REVIEW.equals(uncertain.state))) {
                    uncertain = PreventionReportDisplay.eligibilityReview(demo,
                            PreventionReportUtil.latestDoseDate(noFutureItems.stream()),
                            (int) noFutureItems.stream().filter(PreventionReportUtil::isRecordedDose).count());
                }
                returnReport.add(uncertain);
                continue;
            } else if (noFutureItems.size() == 0) {// no info
                prd.rank = 1;
                prd.lastDate = "------";
                prd.state = "No Info";
                prd.numMonths = "------";
                prd.color = "Magenta";
            } else {
                Map<String, Object> h = noFutureItems.get(noFutureItems.size() - 1);
                DateFormat formatter = new SimpleDateFormat("yyyy-MM-dd");
                String prevDateStr = (String) h.get("prevention_date");

                try {
                    prevDate = formatter.parse(prevDateStr);
                } catch (Exception e) {
                    log.error("Error parsing prevention date: " + prevDateStr, e);
                }
                boolean refused = false;
                if (h.get("refused") != null && ((String) h.get("refused")).equals("1")) {
                    refused = true;
                }

                Calendar cal = Calendar.getInstance();
                cal.setTime(asofDate);
                cal.add(Calendar.YEAR, -2);
                Date dueDate = cal.getTime();
                cal.add(Calendar.MONTH, -6);
                Date cutoffDate = cal.getTime();

                // if prevDate is less than as of date and greater than 2 years prior
                Calendar bonusEl = Calendar.getInstance();
                bonusEl.setTime(asofDate);
                bonusEl.add(Calendar.MONTH, -30);
                Date bonusStartDate = bonusEl.getTime();

                String result = PreventionData.getExtValue((String) h.get("id"), "result");

                if (prevDate != null && !refused && bonusStartDate.before(prevDate) && !asofDate.before(prevDate) && !result.equalsIgnoreCase("pending")) {
                    prd.bonusStatus = "Y";
                    prd.billStatus = "Y";
                    done++;
                }

                String numMonths = "------";
                if (prevDate != null) {
                    int num = UtilDateUtilities.getNumMonths(prevDate, asofDate);
                    numMonths = "" + num + " months";
                }


                // A last test exactly on the cutoff day is still "due": with before() here and
                // after() below, that day matched neither branch, left the state null and the
                // letter step failed on it. prevDate is set here: removeFutureItems kept only rows
                // whose date parses with this same pattern.
                if (!refused && dueDate.after(prevDate) && !cutoffDate.after(prevDate)) { // due
                    prd.rank = 2;
                    prd.lastDate = prevDateStr;
                    prd.state = "due";
                    prd.numMonths = numMonths;
                    prd.color = "yellow"; //FF00FF
                    doneWithGrace++;

                } else if (prevDate != null && !refused && cutoffDate.after(prevDate)) { // overdue
                    prd.rank = 2;
                    prd.lastDate = prevDateStr;
                    prd.state = "Overdue";
                    prd.numMonths = numMonths;
                    prd.color = "red"; //FF00FF

                } else if (refused) {  // recorded and refused
                    prd.rank = 3;
                    prd.lastDate = "-----";
                    prd.state = "Refused";
                    prd.numMonths = numMonths;
                    prd.color = "orange"; //FF9933
                } else if (prevDate != null && dueDate.before(prevDate) && result.equalsIgnoreCase("pending")) {
                    prd.rank = 4;
                    prd.lastDate = prevDateStr;
                    prd.state = "Pending";
                    prd.numMonths = numMonths;
                    prd.color = "pink";

                } else if (prevDate != null && (dueDate.before(prevDate) || dueDate.equals(prevDate))) {  // recorded done (prevDate >= dueDate)
                    prd.rank = 4;
                    prd.lastDate = prevDateStr;
                    prd.state = "Up to date";
                    prd.numMonths = numMonths;
                    prd.color = "green";
                }
            }
            letterProcessing(prd, "FOBF", asofDate, prevDate);
            returnReport.add(prd);

        }
        Hashtable<String, Object> h = PreventionReportUtil.screeningResults(
                returnReport, unreadable, inList, done, doneWithGrace);
        h.put("eformSearch", "FOBT");
        h.put("followUpType", "FOBF");
        h.put("BillCode", "Q005A");
        return h;
    }

    boolean ineligible(Map<String, Object> h) {
        boolean ret = false;
        if (h.get("refused") != null && ((String) h.get("refused")).equals("2")) {
            ret = true;
        }
        return ret;
    }

    boolean ineligible(ArrayList<Map<String, Object>> list) {
        for (int i = 0; i < list.size(); i++) {
            Map<String, Object> h = list.get(i);
            if (ineligible(h)) {
                return true;
            }
        }
        return false;
    }

    private enum ColonoscopyWindow { OUTSIDE, UNCERTAIN, INSIDE }

    /** Only a confirmed procedure wholly inside (cutoff, as-of] establishes the ten-year exclusion. */
    private static ColonoscopyWindow colonoscopyWindow(List<Map<String, Object>> list, Date asofDate) {
        Calendar cal = Calendar.getInstance();
        cal.setTime(asofDate);
        cal.add(Calendar.YEAR, -10);
        String cutoff = UtilDateUtilities.DateToString(cal.getTime(), "yyyy-MM-dd");
        String through = UtilDateUtilities.DateToString(asofDate, "yyyy-MM-dd");
        ColonoscopyWindow result = ColonoscopyWindow.OUTSIDE;
        for (Map<String, Object> event : list) {
            if (!PreventionReportUtil.isRecordedDose(event)) continue;
            String start = PreventionReportUtil.intervalStart(event);
            String end = PreventionReportUtil.intervalEnd(event);
            if (start == null || end == null) {
                result = ColonoscopyWindow.UNCERTAIN;
            } else if (start.compareTo(cutoff) > 0 && end.compareTo(through) <= 0) {
                return ColonoscopyWindow.INSIDE;
            } else if (end.compareTo(cutoff) > 0 && start.compareTo(through) <= 0) {
                result = ColonoscopyWindow.UNCERTAIN;
            }
        }
        return result;
    }

    //TODO: THIS MAY NEED TO BE REFACTORED AT SOME POINT IF MAM and PAP are exactly the same
    //If they don't have a FOBT Test with guidelines
    //Get contact methods
    //NO contact
    //Send letter
    //Was last contact within a year ago
    //NO
    //Send Letter 1
    //Was contact within the last year and at least one month ago
    //Yes count it

    //No contacts qualify
    //send letter 1
    //One contact qualifies
    //send letter 2
    //Two contacts qualify
    //Phone call
    //Reached limit no contact suggested

    //Measurement Type will be 1 per Prevention report, with the dataField holding method ie L1, L2, P1 (letter 1, letter 2, phone call 1)
    private static final String LETTER1 = "L1";
    private static final String LETTER2 = "L2";
    private static final String PHONE1 = "P1";
    private static final String CALLFU = "Follow Up";

    /** Applies the existing screening recall schedule using follow-up values and dates; lab source links are unused. */
    private String letterProcessing(PreventionReportDisplay prd, String measurementType, Date asofDate, Date prevDate) {
        if (prd != null) {
            boolean inclUpToDate = false;
            if (prd.state.equals("Up to date")) {
                Calendar cal = Calendar.getInstance();
                cal.setTime(asofDate);
                cal.add(Calendar.YEAR, -2);
                Date dueDate = cal.getTime();
                cal.add(Calendar.MONTH, -6);
                Date cutoffDate = cal.getTime();

                if (prevDate != null && ((dueDate.after(prevDate) && cutoffDate.before(prevDate)) || cutoffDate.after(prevDate))) {
                    inclUpToDate = true;
                }
            }

            if (prd.state.equals("No Info") || prd.state.equals("due") || prd.state.equals("Overdue") || inclUpToDate) {
                EctMeasurementsDataBeanHandler measurementDataHandler = new EctMeasurementsDataBeanHandler(prd.demographicNo, measurementType, false);
                Collection<EctMeasurementsDataBean> followupData = measurementDataHandler.getMeasurementsDataVector();

                if (followupData.size() == 0) {
                    prd.nextSuggestedProcedure = LETTER1;
                    return LETTER1;
                } else {
                    Calendar oneyear = Calendar.getInstance();
                    oneyear.setTime(asofDate);
                    oneyear.add(Calendar.YEAR, -1);

                    Calendar onemonth = Calendar.getInstance();
                    onemonth.setTime(asofDate);
                    onemonth.add(Calendar.MONTH, -1);

                    Date observationDate = null;
                    int count = 0;
                    int index = 0;
                    EctMeasurementsDataBean measurementData = null;

                    @SuppressWarnings("unchecked")
                    Iterator<EctMeasurementsDataBean> iterator = followupData.iterator();

                    while (iterator.hasNext()) {
                        measurementData = iterator.next();
                        observationDate = measurementData.getDateObservedAsDate();

                        if (index == 0) {
                            prd.lastFollowup = observationDate;
                            prd.lastFollupProcedure = measurementData.getDataField();

                            if (measurementData.getDateObservedAsDate().before(oneyear.getTime())) {
                                prd.nextSuggestedProcedure = LETTER1;
                                return LETTER1;
                            }

                            if (prd.lastFollupProcedure.equals(PHONE1)) {
                                prd.nextSuggestedProcedure = "----";
                                return "----";
                            }
                        }

                        if (observationDate.before(onemonth.getTime()) && observationDate.after(oneyear.getTime())) {
                            ++count;
                        } else if (count > 1 && observationDate.after(oneyear.getTime())) {
                            ++count;
                        }
                        ++index;
                    }

                    switch (count) {
                        case 0:
                            prd.nextSuggestedProcedure = LETTER1;
                            break;
                        case 1:
                            prd.nextSuggestedProcedure = LETTER2;
                            break;
                        case 2:
                            prd.nextSuggestedProcedure = PHONE1;
                            break;
                        default:
                            prd.nextSuggestedProcedure = "----";
                    }
                    return prd.nextSuggestedProcedure;
                }
            } else if (prd.state.equals("Refused")) {
                prd.nextSuggestedProcedure = "----";
            } else if (prd.state.equals("Ineligible")) {
                prd.nextSuggestedProcedure = "----";
            } else if (prd.state.equals("Pending")) {
                prd.nextSuggestedProcedure = CALLFU;
            } else if (prd.state.equals("Up to date")) {
                prd.nextSuggestedProcedure = "----";
            } else {
                log.error("prd.state appears to be null or a missed case : " + prd.state);
            }
        }
        return null;
    }

    private ArrayList<Map<String, Object>> removeFutureItems(ArrayList<Map<String, Object>> list, Date asOfDate) {
        ArrayList<Map<String, Object>> noFutureItems = new ArrayList<Map<String, Object>>();
        DateFormat formatter = new SimpleDateFormat("yyyy-MM-dd");
        for (int i = 0; i < list.size(); i++) {
            Map<String, Object> map = list.get(i);
            if (!PreventionReportUtil.hasClinicalDay(map)) continue;
            String prevDateStr = (String) map.get("prevention_date");
            Date prevDate = null;
            try {
                prevDate = formatter.parse(prevDateStr);
            } catch (Exception e) {
                log.error("Error parsing prevention date: " + prevDateStr, e);
            }

            if (prevDate != null && !prevDate.after(asOfDate)) {
                noFutureItems.add(map);
            }
        }
        return noFutureItems;
    }

}
