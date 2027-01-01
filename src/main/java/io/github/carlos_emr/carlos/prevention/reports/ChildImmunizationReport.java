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
import java.util.Calendar;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.Hashtable;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import io.github.carlos_emr.carlos.commn.model.Demographic;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import io.github.carlos_emr.carlos.demographic.data.DemographicData;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementsDataBean;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementsDataBeanHandler;
import io.github.carlos_emr.carlos.prevention.PreventionData;
import io.github.carlos_emr.carlos.prevention.dto.PreventionSourceUnavailableException;
import io.github.carlos_emr.carlos.prevention.pageUtil.PreventionReportDisplay;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;

/**
 * @author jay
 */
public class ChildImmunizationReport implements PreventionReport {

    // The last entry determines refusal. At the same timestamp a recorded dose takes
    // precedence over a refusal, regardless of which product was loaded first.
    private static final Comparator<Map<String, Object>> EVENT_ORDER = Comparator
            .comparing((Map<String, Object> event) -> (String) event.get("prevention_date"))
            .thenComparing(PreventionReportUtil::isRecordedDose)
            .thenComparing(event -> "1".equals(event.get("refused")));

    private static Logger log = MiscUtils.getLogger();

    /**
     * Creates a new instance of ChildImmunizationReport
     */
    public ChildImmunizationReport() {
    }


    public Hashtable<String, Object> runReport(LoggedInInfo loggedInInfo, ArrayList<ArrayList<String>> list, Date asofDate) {
        int unreadable = 0;
        int eligibilityReview = 0;
        double done = 0;
        ArrayList<PreventionReportDisplay> returnReport = new ArrayList<PreventionReportDisplay>();

        int dontInclude = 0;
        for (int i = 0; i < list.size(); i++) {//for each  element in arraylist
            ArrayList<String> fieldList = list.get(i);
            log.debug("list " + list.size());
            Integer demo = Integer.parseInt(fieldList.get(0));
            log.debug("fieldList " + fieldList.size());

            // search prevention_date prevention_type deleted refused
            // The shot count comes from all five reads, so any one failing makes the row unreadable.
            ArrayList<Map<String, Object>> prevs1;
            ArrayList<Map<String, Object>> prevsDtapIPVHIB;
            ArrayList<Map<String, Object>> prevs2;
            ArrayList<Map<String, Object>> prevs4;
            try {
                prevs1 = PreventionData.getExactPreventionData(loggedInInfo, "DTaP-IPV", demo);

                prevsDtapIPVHIB = PreventionData.getExactPreventionData(loggedInInfo, "DTaP-IPV-Hib", demo);

                prevs2 = PreventionData.getExactPreventionData(loggedInInfo, "Hib", demo);

                prevs4 = PreventionData.getExactPreventionData(loggedInInfo, "MMR", demo);

                // "MMR-Var" is the code the combined measles, mumps, rubella and varicella vaccine
                // is recorded under; the lookup also counts rows still stored under the retired
                // "MMRV" (PreventionTypeAliases, issue #6987).
                prevs4.addAll(PreventionData.getExactPreventionData(loggedInInfo, "MMR-Var", demo));
            } catch (PreventionSourceUnavailableException unavailable) {
                // One unreadable chart must neither abort the report nor vanish from it: the
                // patient is listed as "could not be read" and counted for the page's notice.
                returnReport.add(PreventionReportDisplay.unreadable(demo));
                PreventionData.logUnreadable("Child immunization prevention report", demo);
                unreadable++;
                continue;
            }


            var histories = List.of(prevs1, prevsDtapIPVHIB, prevs2, prevs4);
            boolean needsReview = histories.stream().anyMatch(history ->
                    PreventionReportUtil.hasIneligibleVaccination(history, asofDate));
            if (needsReview) eligibilityReview++;
            PreventionReportDisplay unknown = PreventionReportUtil.unknownOutcome(demo, asofDate,
                    histories.stream().flatMap(List::stream));
            // Reports use the clinical calendar day, including administrations on the as-of day.
            String throughDate = UtilDateUtilities.DateToString(asofDate, "yyyy-MM-dd");
            for (List<Map<String, Object>> history : histories) {
                history.removeIf(row -> ((String) row.get("prevention_date")).split(" ", 2)[0].compareTo(throughDate) > 0);
            }

            Map<String, Map<String, Object>> dtapByDay = new LinkedHashMap<>();
            Stream.concat(prevs1.stream(), prevsDtapIPVHIB.stream()).forEach(event ->
                    dtapByDay.merge(clinicalDay(event), event, ChildImmunizationReport::preferDtapEvent));
            List<Map<String, Object>> dtapDoses = dtapByDay.values().stream()
                    .filter(PreventionReportUtil::isRecordedDose).toList();
            int totalImmunizations = dtapDoses.size()
                    + (int) prevs4.stream().filter(PreventionReportUtil::isRecordedDose).count();
            if (unknown != null) {
                // Count same-day combination vaccines only once, as for known histories.
                unknown.numShots = Integer.toString(totalImmunizations);
                returnReport.add(unknown);
                continue;
            }
            if (needsReview) {
                String lastDose = PreventionReportUtil.latestDoseDate(Stream.concat(dtapDoses.stream(), prevs4.stream()));
                returnReport.add(PreventionReportDisplay.eligibilityReview(demo, lastDose, totalImmunizations));
                continue;
            }
            prevs1 = new ArrayList<>(dtapByDay.values());
            prevs1.sort(EVENT_ORDER);
            prevs4.sort(EVENT_ORDER);

            DemographicData dd = new DemographicData();
            Demographic demoData = dd.getDemographic(loggedInInfo, demo.toString());
            // This a kludge to get by conformance testing in ontario -- needs to be done in a smarter way
            int recommTotal = 5; //9;NOT SURE HOW HIB WORKS
            int ageInMonths = DemographicData.getAgeInMonthsAsOf(demoData, asofDate);
            PreventionReportDisplay prd = new PreventionReportDisplay();
            prd.demographicNo = demo;
            prd.bonusStatus = "N";
            prd.billStatus = "N";
            if (prevs1.isEmpty() && prevs4.isEmpty()) {// no DTaP or MMR history
                prd.rank = 1;
                prd.lastDate = "------";
                prd.state = "No Info";
                prd.numMonths = "------";
                prd.numShots = "0";
                prd.color = "Magenta";
            } else {

                boolean refused = false;
                DateFormat formatter = new SimpleDateFormat("yyyy-MM-dd");

                Date lastDate = null;
                String prevDateStr = "";

                if (prevs1.size() > 0) {
                    Map<String, Object> hDtap = prevs1.get(prevs1.size() - 1);
                    if (hDtap.get("refused") != null && ((String) hDtap.get("refused")).equals("1")) {
                        refused = true;
                    }
                    prevDateStr = (String) hDtap.get("prevention_date");
                    try {
                        lastDate = formatter.parse(prevDateStr);
                    } catch (Exception e) {
                        MiscUtils.getLogger().error("Error", e);
                    }
                }

                if (prevs4.size() > 0) {
                    // Use the first documented MMR dose when one exists.
                    Map<String, Object> hMMR = prevs4.stream().filter(PreventionReportUtil::isRecordedDose)
                            .findFirst().orElse(prevs4.get(0));
                    if ("1".equals(prevs4.get(prevs4.size() - 1).get("refused"))) {
                        refused = true;
                    }

                    String mmrDateStr = (String) hMMR.get("prevention_date");
                    Date prevDate = null;
                    try {
                        prevDate = formatter.parse(mmrDateStr);
                        if (lastDate == null || prevDate.after(lastDate)) {
                            lastDate = prevDate;
                            prevDateStr = mmrDateStr;
                        }
                    } catch (Exception e) {
                        MiscUtils.getLogger().error("Error", e);
                    }
                }

                String numMonths = "------";
                if (lastDate != null) {
                    int num = UtilDateUtilities.getNumMonths(lastDate, asofDate);
                    numMonths = "" + num + " months";
                }

                Date dob = dd.getDemographicDOB(loggedInInfo, demo.toString());
                Calendar cal = Calendar.getInstance();
                cal.setTime(dob);
                cal.add(Calendar.MONTH, 30);
                String deadline = formatter.format(cal.getTime());
                long dosesBeforeDeadline = Stream.concat(dtapDoses.stream(), prevs4.stream())
                        .filter(PreventionReportUtil::isRecordedDose)
                        .filter(event -> clinicalDay(event).compareTo(deadline) < 0).count();
                if (!refused && dosesBeforeDeadline >= recommTotal && ageInMonths >= 18) {
                    prd.bonusStatus = "Y";
                    prd.billStatus = "Y";
                    done++;
                }
                //outcomes
                if (!refused && totalImmunizations < recommTotal && ageInMonths >= 18 && ageInMonths <= 23) { // less < 9
                    prd.rank = 2;
                    prd.lastDate = prevDateStr;
                    prd.state = "due";
                    prd.numMonths = numMonths;
                    prd.numShots = "" + totalImmunizations;
                    prd.color = "yellow"; //FF00FF

                } else if (!refused && totalImmunizations < recommTotal && ageInMonths > 23) { // overdue
                    prd.rank = 2;
                    prd.lastDate = prevDateStr;
                    prd.state = "Overdue";
                    prd.numMonths = numMonths;
                    prd.numShots = "" + totalImmunizations;
                    prd.color = "red"; //FF00FF

                } else if (refused) {  // recorded and refused
                    prd.rank = 3;
                    prd.state = "Refused";
                    PreventionReportUtil.showLastRecordedDose(prd,
                            Stream.concat(dtapDoses.stream(), prevs4.stream()), asofDate);
                    prd.numShots = "" + totalImmunizations;
                    prd.color = "orange"; //FF9933
                } else if (totalImmunizations >= recommTotal) {  // recorded done
                    prd.rank = 4;
                    prd.lastDate = prevDateStr;
                    prd.state = "Up to date";
                    prd.numMonths = numMonths;
                    prd.numShots = "" + totalImmunizations;
                    prd.color = "green";
                    //done++;
                } else {
                    prd.state = "------";
                    prd.lastDate = prevDateStr;
                    prd.numMonths = numMonths;
                    prd.numShots = "" + totalImmunizations;
                    prd.color = "white";
                    dontInclude++;
                }


            }

            letterProcessing(prd, "CIMF", asofDate);
            returnReport.add(prd);

        }
        String percentStr = "0";
        int eligible = list.size() - dontInclude;
        log.debug("eligible " + eligible + " done " + done);
        if (eligible != 0) {
            double percentage = (done / eligible) * 100;
            log.debug("in percentage  " + percentage + " " + (done / eligible));
            percentStr = "" + Math.round(percentage);
        }


        Collections.sort(returnReport);

        Hashtable<String, Object> h = new Hashtable<String, Object>();

        h.put("up2date", "" + Math.round(done));
        h.put(ELIGIBILITY_REVIEW_COUNT, Integer.toString(eligibilityReview));
        if (eligibilityReview == 0) {
            h.put("percent", percentStr);
            h.put("inEligible", "0");
        }
        h.put("returnReport", returnReport);
        h.put(UNREADABLE_COUNT, "" + unreadable);

        h.put("eformSearch", "CHI");
        h.put("followUpType", "CIMF");
        h.put("BillCode", "Q004A");
        log.debug("set returnReport " + returnReport);
        return h;
    }

    private static String clinicalDay(Map<String, Object> event) {
        return ((String) event.get("prevention_date")).split(" ", 2)[0];
    }

    private static Map<String, Object> preferDtapEvent(Map<String, Object> first, Map<String, Object> second) {
        boolean firstDose = PreventionReportUtil.isRecordedDose(first);
        boolean secondDose = PreventionReportUtil.isRecordedDose(second);
        if (firstDose != secondDose) return firstDose ? first : second;
        int byTime = ((String) first.get("prevention_date")).compareTo((String) second.get("prevention_date"));
        if (byTime != 0) return byTime > 0 ? first : second;
        return "1".equals(second.get("refused")) ? second : first;
    }

    //TODO: THIS MAY NEED TO BE REFACTORED AT SOME POINT IF MAM and PAP are exactly the same

    //Get last contact method?
    //NO contact
    //Send letter
    //Was it atleast 3months ago?
    //WAS is L1
    //SEnd L2
    //Was is L2
    //P1

    //Measurement Type will be 1 per Prevention report, with the dataField holding method ie L1, L2, P1 (letter 1, letter 2, phone call 1)
    String LETTER1 = "L1";
    String LETTER2 = "L2";
    String PHONE1 = "P1";

    /** Chooses the next immunization recall contact using existing follow-up values and dates, without lab provenance. */
    private String letterProcessing(PreventionReportDisplay prd, String measurementType, Date asofDate) {
        if (prd != null) {
            if (prd.state.equals("No Info") || prd.state.equals("due") || prd.state.equals("Overdue")) {
                // Get LAST contact method
                EctMeasurementsDataBeanHandler measurementDataHandler = new EctMeasurementsDataBeanHandler(prd.demographicNo, measurementType, false);
                log.debug("getting followup data for " + prd.demographicNo);

                Collection followupData = measurementDataHandler.getMeasurementsDataVector();
                //NO Contact
                if (followupData.size() == 0) {
                    prd.nextSuggestedProcedure = this.LETTER1;
                    return this.LETTER1;
                } else { //There has been contact

                    Calendar threemonth = Calendar.getInstance();
                    threemonth.setTime(asofDate);
                    threemonth.add(Calendar.MONTH, -1);
                    Date onemon = threemonth.getTime();
                    threemonth.add(Calendar.MONTH, -2);
                    Date threemon = threemonth.getTime();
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
                            log.debug("fluData " + measurementData.getDataField());
                            log.debug("lastFollowup " + measurementData.getDateObservedAsDate() + " last procedure " + measurementData.getDateObservedAsDate());
                            log.debug("toString: " + measurementData.toString());
                            prd.lastFollowup = observationDate;
                            prd.lastFollupProcedure = measurementData.getDataField();

                            if (prd.lastFollupProcedure.equals(this.PHONE1)) {
                                prd.nextSuggestedProcedure = "----";
                                return "----";
                            }

                        }


                        log.debug(prd.demographicNo + " obs" + observationDate + String.valueOf(observationDate.before(onemon)) + " threeMth " + threemon + " " + String.valueOf(observationDate.after(threemon)));
                        if (observationDate.before(onemon) && observationDate.after(threemon)) {
                            ++count;
                        }

                        ++index;

                    }

                    switch (count) {
                        case 0:
                            prd.nextSuggestedProcedure = this.LETTER1;
                            break;
                        case 1:
                            prd.nextSuggestedProcedure = this.LETTER2;
                            break;
                        case 2:
                            prd.nextSuggestedProcedure = this.PHONE1;
                            break;
                        default:
                            prd.nextSuggestedProcedure = "----";
                    }

                    return prd.nextSuggestedProcedure;

                  /*if ( measurementData.getDateObservedAsDate().before(onemon)){
                	  
                      if (prd.lastFollupProcedure.equals(this.LETTER1)){
                                    prd.nextSuggestedProcedure = this.LETTER2;
                                    return this.LETTER2;
                      //is last measurementData within 3 months
                      }else if( measurementData.getDateObservedAsDate().before(threemon)){
                                  prd.nextSuggestedProcedure = "----";
                                  return "----";
                      }else if(prd.lastFollupProcedure.equals(this.LETTER2)){
                                    prd.nextSuggestedProcedure = this.PHONE1;
                                    return this.PHONE1;
                      }else{
                                  prd.nextSuggestedProcedure = "----";
                                  return "----";
                      }

                  }else if(prd.lastFollupProcedure.equals(this.LETTER2)){
                      prd.nextSuggestedProcedure = this.PHONE1;
                      return this.PHONE1;
                  }else{
                      prd.nextSuggestedProcedure = "----";
                      return "----";
                  }*/
                }
            } else if (prd.state.equals("Refused")) {  //Not sure what to do about refused
                //prd.lastDate = "-----";

                EctMeasurementsDataBeanHandler measurementDataHandler = new EctMeasurementsDataBeanHandler(prd.demographicNo, measurementType, false);
                log.debug("2getting followup data for " + prd.demographicNo);
                Collection followupData = measurementDataHandler.getMeasurementsDataVector();

                if (followupData.size() > 0) {
                    EctMeasurementsDataBean measurementData = (EctMeasurementsDataBean) followupData.iterator().next();
                    prd.lastFollowup = measurementData.getDateObservedAsDate();
                    prd.lastFollupProcedure = measurementData.getDataField();
                }

                prd.nextSuggestedProcedure = "----";
                //prd.numMonths;
            } else if (prd.state.equals("Ineligible")) {
                // Do nothing
                prd.nextSuggestedProcedure = "----";
            } else if (prd.state.equals("Up to date")) {
                //Do nothing
                prd.nextSuggestedProcedure = "----";
            } else {
                log.debug("NOT SURE WHAT HAPPEND IN THE LETTER PROCESSING");
            }
        }
        return null;
    }


}
