package io.github.carlos_emr.carlos.prev.reports;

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

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import org.apache.commons.lang3.time.DateUtils;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.commn.dao.DemographicArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.forms.FormsDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicContact;
import io.github.carlos_emr.carlos.commn.model.Prevention;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.data.AgeMonthsParser;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.webserv.rest.to.model.PreventionSearchConfigTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.PreventionSearchTo1;

import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementsDataBean;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementsDataBeanHandler;
import io.github.carlos_emr.carlos.prevention.PreventionData;
import io.github.carlos_emr.carlos.prevention.reports.PreventionReportUtil;
import io.github.carlos_emr.carlos.prevention.reports.ReportItem;
import io.github.carlos_emr.carlos.prevention.pageUtil.PreventionReportDisplay;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;

public class ReportBuilder {
    private static Logger logger = MiscUtils.getLogger();

    private final DemographicManager demographicManager;
    private final OscarAppointmentDao appointmentDao;
    private final BillingONCHeader1Dao billingONCHeader1Dao;
    private final ProviderDao providerDao;
    private final FormsDao formsDao;
    private final SecurityInfoManager securityInfoManager;
    private final DemographicArchiveDao demographicArchiveDao;

    /**
     * Creates a prevention report builder backed by the given DAOs and managers.
     *
     * @param demographicManager DemographicManager for authorized demographic lookups
     * @param appointmentDao OscarAppointmentDao for next-appointment lookups
     * @param billingONCHeader1Dao BillingONCHeader1Dao for exclusion and tracking billing codes
     * @param providerDao ProviderDao for provider name lookups
     * @param formsDao FormsDao for executing parameterized denominator queries
     * @param securityInfoManager SecurityInfoManager for filtering readable demographic candidates
     * @param demographicArchiveDao DemographicArchiveDao for historical roster enrollment checks
     */
    public ReportBuilder(DemographicManager demographicManager,
                         OscarAppointmentDao appointmentDao,
                         BillingONCHeader1Dao billingONCHeader1Dao,
                         ProviderDao providerDao,
                         FormsDao formsDao,
                         SecurityInfoManager securityInfoManager,
                         DemographicArchiveDao demographicArchiveDao) {
        this.demographicManager = demographicManager;
        this.appointmentDao = appointmentDao;
        this.billingONCHeader1Dao = billingONCHeader1Dao;
        this.providerDao = providerDao;
        this.formsDao = formsDao;
        this.securityInfoManager = securityInfoManager;
        this.demographicArchiveDao = demographicArchiveDao;
    }


    public Report runReport(LoggedInInfo loggedInInfo, String providerNo, PreventionSearchTo1 preventionSearchTo1) {
        PreventionSearchTo1 searchConfig = preventionSearchTo1;
        AgeMonthsParser.requireAgeBound(searchConfig.getAge1());
        AgeMonthsParser.requireAgeBound(searchConfig.getAge2());
        if (searchConfig.getAgeAsOf() == null) {
            searchConfig.setAgeAsOf(searchConfig.getRosterAsOf() == null ? new Date() : searchConfig.getRosterAsOf());
        }

        searchConfig.setProviderNo(providerNo);
        searchConfig.setProviderName(providerDao.getProviderName(providerNo));
        List<Integer> demographicList = getDemographicDenominator(loggedInInfo, searchConfig, providerNo);

        Report report = new Report();
        report.setSearchConfig(searchConfig);
        List<ReportItem> items = new ArrayList<ReportItem>();
        //Circle through the denominator to see if they match the criteria
        for (Integer demographicNo : demographicList) {
            Demographic demographic = demographicManager.getDemographic(loggedInInfo, demographicNo);
            ReportItem item = processForNumerator(loggedInInfo, searchConfig, demographicNo, demographic, report);
            populateDemographicInfo(loggedInInfo, item, demographic, searchConfig.getAgeAsOf());
            items.add(item);
        }

        Collections.sort(items);
        report.setItems(items);
        return report;
    }

    private void populateDemographicInfo(LoggedInInfo loggedInInfo, ReportItem item, Demographic demographic, Date asofDate) {
        Calendar birthDay = demographic.getBirthDay();
        if (birthDay != null) {
            item.setDob(birthDay.getTime());
            item.setAge(demographic.getAgeAsOf(asofDate));
        }
        item.setSex(demographic.getSex());
        item.setLastname(demographic.getLastName());
        item.setFirstname(demographic.getFirstName());
        item.setHin(demographic.getHin());
        item.setPhone(demographic.getPhone());
        item.setAddress(demographic.getAddress());
        item.setEmail(demographic.getEmail());
        try {
            Provider provider = providerDao.getProvider(demographic.getRosterEnrolledTo());
            if (provider != null) {
                item.setRosteringDoc(provider.getFormattedName());
            }
        } catch (Exception e) {
            // A enrolled physician must not be set.
        }
        Appointment appt = appointmentDao.findNextAppointment(item.getDemographicNo());
        if (appt != null) {
            item.setNextAppt(appt.getAppointmentDate());
        }


        List<DemographicContact> substituteDecisionMakers = demographicManager.findSDMByDemographicNo(loggedInInfo, item.getDemographicNo());
        if (substituteDecisionMakers.size() > 0) {
            DemographicContact dc = substituteDecisionMakers.get(0);
            Demographic demoSDM = demographicManager.getDemographic(loggedInInfo, dc.getContactId());
            if (demoSDM != null) {
                item.setSubstituteDecisionMakerReq(true);
                item.setSdName(demoSDM.getLastName() + ", " + demoSDM.getFirstName());
                item.setSdPhone(demoSDM.getPhone());
                item.setSdEmail(demoSDM.getEmail());
                item.setSdAddress(demoSDM.getAddress() + " " + demoSDM.getCity() + " " + demoSDM.getProvince() + " " + demoSDM.getPostal());
            }
        }


        //Age? or calc it?

    }

    private List<Prevention> getPreventionData(LoggedInInfo loggedInInfo, PreventionSearchConfigTo1 preventionSearchConfig, Integer demographicNo) {
        List<Prevention> prevs = PreventionData.getExactPrevention(loggedInInfo, preventionSearchConfig.getName(), demographicNo);
        return prevs;
    }

    private List<Prevention> removeFutureItems(List<Prevention> list, Date asOfDate) {
        Date nextDay = DateUtils.addDays(DateUtils.truncate(asOfDate, Calendar.DAY_OF_MONTH), 1);
        return list.stream().filter(event -> event.getPreventionDate() != null
                && event.getPreventionDate().before(nextDay)).toList();
    }

    private static Date ageDeadline(Demographic demographic, PreventionSearchConfigTo1 rule) {
        Calendar deadline = demographic.getBirthDay();
        if (deadline == null || rule.getByAge() < 0) return null;
        int unit = switch (java.util.Objects.toString(rule.getByAgeTimeType(), "")) {
            case "D" -> Calendar.DAY_OF_MONTH;
            case "W" -> Calendar.WEEK_OF_YEAR;
            case "M" -> Calendar.MONTH;
            case "Y" -> Calendar.YEAR;
            default -> -1;
        };
        if (unit < 0) return null;
        deadline.add(unit, rule.getByAge());
        return deadline.getTime();
    }


    private void setNoInfo(ReportItem item) {
        item.setRank(1);
        item.setState("No Info");
        item.setColor("Magenta");
    }

    private void setUptoDate(ReportItem item) {
        item.setRank(4);
        item.setState("Up to date");
        item.setBonusStatus("Y");
        item.setColor("green");
    }

    private void setRefused(ReportItem item) {
        item.setRank(3);
        item.setState("Refused");
        item.setColor("orange");
    }

    private void setOverdue(ReportItem item) {
        item.setRank(2);
        item.setState("Overdue");
        item.setColor("red");
    }

    private void setIneligible(ReportItem item) {
        item.setRank(5);
        item.setState("Ineligible");
        item.setColor("blue");
    }


    private ReportItem processForNumerator(LoggedInInfo loggedInInfo, PreventionSearchTo1 searchConfig,
                                          Integer demographicNo, Demographic demographic, Report report) {
        ReportItem item = new ReportItem();
        item.setDemographicNo(demographicNo);
        report.incrementTotalPatients();
        ////////from PAP


        if (searchConfig.getExclusionCodes() != null && !searchConfig.getExclusionCodes().isEmpty()) {
            //Need to search billing for the exclusion Code
            //If found return as ineligible, if not continue on.

            Date startDate = searchConfig.getBillingCodeStart();
            Date endDate = searchConfig.getBillingCodeEnd();
            boolean exclusionCodeFound = false;
            for (String serviceCode : searchConfig.getExclusionCodes()) {
                if (billingONCHeader1Dao.billedBetweenTheseDays(serviceCode, demographicNo, startDate, endDate)) {
                    exclusionCodeFound = true;
                }
            }
            if (exclusionCodeFound) {
                report.incrementIneligiblePatients();
                setIneligible(item);
                return item;
            }
        }

        List<PreventionSearchConfigTo1> rules = searchConfig.getPreventions() == null
                ? List.of() : searchConfig.getPreventions();
        Date rosterAsOf = searchConfig.getRosterAsOf() == null ? searchConfig.getAgeAsOf() : searchConfig.getRosterAsOf();
        boolean noPreventionsFound = true;
        boolean requirementsMet = true;
        boolean hasRefusedPrevention = false;
        boolean eligibilityReview = false;

        Date lastPreventionDate = null;
        for (PreventionSearchConfigTo1 preventionSearchConfig : rules) {
            List<Prevention> prev = getPreventionData(loggedInInfo, preventionSearchConfig, demographicNo);
            Date asOf = preventionSearchConfig.getAsOfDate() == null
                    ? searchConfig.getAgeAsOf() : preventionSearchConfig.getAsOfDate();
            List<Prevention> noFutureItem = removeFutureItems(prev, asOf);

            if (!noFutureItem.isEmpty()) {
                noPreventionsFound = false;
                eligibilityReview |= noFutureItem.stream().anyMatch(Prevention::requiresEligibilityReview);
                // The reader returns oldest first, including both names of a retired vaccine code.
                hasRefusedPrevention |= noFutureItem.getLast().isRefused();
                for (Prevention event : noFutureItem) {
                    if (event.isComplete() && (lastPreventionDate == null || event.getPreventionDate().after(lastPreventionDate))) {
                        lastPreventionDate = event.getPreventionDate();
                    }
                }
            }
            if (preventionSearchConfig.getHowManyPreventions() > 0) {
                int dateCalc = preventionSearchConfig.getDateCalcType();
                if (dateCalc == PreventionSearchConfigTo1.ASOFDATE) {
                    //PAP prevention within 42 Months prior to March 31st
                    //name: PAP  asOfDate:Mar 31st cutoffTimefromAsOfDate: 42
                    int requirementMet = 0;
                    Calendar cutOffTime = Calendar.getInstance();
                    cutOffTime.setTime(asOf);
                    cutOffTime.add(Calendar.MONTH, -preventionSearchConfig.getCutoffTimefromAsOfDate());

                    for (Prevention lastPrevention : noFutureItem) {
                        if (lastPrevention.isComplete() && lastPrevention.getPreventionDate().after(cutOffTime.getTime())) {
                            requirementMet++;
                        }
                    }

                    if (requirementMet < preventionSearchConfig.getHowManyPreventions()) {
                        requirementsMet = false;
                    }
                } else if (dateCalc == PreventionSearchConfigTo1.BYAGE) {
                    Date deadline = ageDeadline(demographic, preventionSearchConfig);
                    if (deadline == null) {
                        eligibilityReview = true;
                    } else {
                        long doses = removeFutureItems(noFutureItem, deadline).stream().filter(Prevention::isComplete).count();
                        requirementsMet &= doses >= preventionSearchConfig.getHowManyPreventions();
                    }
                } else {
                    requirementsMet &= noFutureItem.stream().filter(Prevention::isComplete).count()
                            >= preventionSearchConfig.getHowManyPreventions();
                }
            }
        }

        if (lastPreventionDate != null) {
            item.setLastDate(lastPreventionDate);
            item.setNumMonths(UtilDateUtilities.getNumMonths(lastPreventionDate, rosterAsOf) + " months");

        }


        if (eligibilityReview) {
            report.incrementEligibilityReviewPatients();
            item.setState(PreventionReportDisplay.STATE_ELIGIBILITY_REVIEW);
            item.setColor("yellow");
            return item;
        }
        // A tracking code cannot decide billing or eligibility for a chart awaiting clinical review.
        if (searchConfig.getTrackingCodes() != null && searchConfig.getTrackingCodes().stream().anyMatch(code ->
                billingONCHeader1Dao.billedBetweenTheseDays(code, demographicNo,
                        searchConfig.getBillingTrackingCodeStart(), searchConfig.getBillingTrackingCodeEnd()))) {
            report.incrementUp2Date();
            setUptoDate(item);
            return item;
        }
        if (rules.isEmpty()) {
            setNoInfo(item);
            return item;
        }
        if (noPreventionsFound) {
            //If not preventions were found return No Info
            setNoInfo(item);
        } else if (requirementsMet) {
            setUptoDate(item);
            report.incrementUp2Date();
        } else if (hasRefusedPrevention) {
            setRefused(item);
        } else {
            setOverdue(item);
        }
        letterProcessing(item, searchConfig.getMeasurementTrackingType(), rosterAsOf);
        return item;


        /*
         * 5 States:
         *   1. No Info
         *   2. Overdue
         *   3. Refused
         *   4. Up to date
         *   5. Ineligible -exclusion codes
         */
        
       /*
        if(ineligible(prevs)){
        		item.setRank(5);
        		item.setLastDate("------");
        		item.setState("Ineligible");
        		item.setNumMonths("------");
        		item.setColor("grey");
          // inList++;  // Jan 2 2019 commented this out for now, will probably have to incorporate it into the report object
        }else if (noFutureItems.size() == 0){// no info
	        	
	        	item.setRank(1);
	    		item.setLastDate("------");
	    		item.setState("No Info");
	    		item.setNumMonths("------");
	    		item.setColor("Magenta");
        	
        }else{
           DateFormat formatter = new SimpleDateFormat("yyyy-MM-dd");
           Map<String,Object> h = noFutureItems.get(noFutureItems.size()-1);
        
           boolean refused = false;
           boolean dateIsRefused = false;
           if ( h.get("refused") != null && ((String) h.get("refused")).equals("1")){
              refused = true;
              dateIsRefused = true;
           }

           String prevDateStr = (String) h.get("prevention_date");


           if (refused && noFutureItems.size() > 1){
               log.debug("REFUSED AND PREV IS greater than one for demo "+demo);
               for (int pr = (noFutureItems.size() -2); pr > -1; pr--){
                   log.debug("pr #"+pr);
                   Map<String,Object> h2 = noFutureItems.get(pr);
                   log.debug("pr #"+pr+ "  "+((String) h2.get("refused")));
                   if ( h2.get("refused") != null && ((String) h2.get("refused")).equals("0")){
                       prevDateStr = (String) h2.get("prevention_date");
                       dateIsRefused = false;
                       log.debug("REFUSED prevDateStr "+prevDateStr);
                       pr = 0;
                   }
               }
           }
           Date prevDate = null;
           try{
              prevDate = formatter.parse(prevDateStr);
           }catch (Exception e){
           	//extra
           }



           Calendar cal = Calendar.getInstance();
           cal.add(Calendar.YEAR, -3);
           Date dueDate = cal.getTime();
           cal.add(Calendar.MONTH,-6);
           Date cutoffDate = cal.getTime();

           Calendar cal2 = GregorianCalendar.getInstance();
           cal2.add(Calendar.YEAR, -3);

           //cal2.roll(Calendar.YEAR, -1);
           cal2.add(Calendar.MONTH,-6);
           Date cutoffDate2 = cal2.getTime();

           log.debug("cut 1 "+cutoffDate.toString()+ " cut 2 "+cutoffDate2.toString());


           String numMonths = "------";
           if ( prevDate != null){
              int num = UtilDateUtilities.getNumMonths(prevDate,asofDate);
              numMonths = ""+num+" months";
           }

           // if prevDate is less than as of date and greater than 2 years prior
           Calendar bonusEl = Calendar.getInstance();
           bonusEl.setTime(asofDate);
           bonusEl.add(Calendar.MONTH,-42);
           //bonusEl.add(Calendar.YEAR,-2);
           Date bonusStartDate = bonusEl.getTime();

           log.debug("\n\n\n prevDate "+prevDate);
           log.debug("bonusEl date "+bonusStartDate+ " "+bonusEl.after(prevDate));
           log.debug("asofDate date"+asofDate+" "+asofDate.after(prevDate));

           //IF REFUSED SHOULD CHECK TO SEE IF


           if (!dateIsRefused && bonusStartDate.before(prevDate) && asofDate.after(prevDate)){
              prd.bonusStatus = "Y";
              prd.billStatus = "Y";
              done++;
           }
           //outcomes
           log.debug("due Date "+dueDate.toString()+" cutoffDate "+cutoffDate.toString()+" prevDate "+prevDate.toString());
           log.debug("due Date  ("+dueDate.toString()+" ) After Prev ("+prevDate.toString() +" ) "+dueDate.after(prevDate));
           log.debug("cutoff Date  ("+cutoffDate.toString()+" ) before Prev ("+prevDate.toString() +" ) "+cutoffDate.before(prevDate));
           if (!refused && dueDate.after(prevDate) && cutoffDate.before(prevDate)){ // overdue
              prd.rank = 2;
              prd.lastDate = prevDateStr;
              prd.state = "due";
              prd.numMonths = numMonths;
              prd.color = "yellow"; //FF00FF
              if (!prd.bonusStatus.equals("Y")){
                 prd.bonusStatus = "Y";
                 doneWithGrace++;
              }

           } else if (!refused && cutoffDate.after(prevDate)){ // overdue
              prd.rank = 2;
              prd.lastDate = prevDateStr;
              prd.state = "Overdue";
              prd.numMonths = numMonths;
              prd.color = "red"; //FF00FF

           } else if (refused){  // recorded and refused
              prd.rank = 3;
              prd.lastDate = prevDateStr;
              prd.state = "Refused";
              prd.numMonths = numMonths;
              prd.color = "orange"; //FF9933
           } else if (dueDate.before(prevDate)  ){  // recorded done
              prd.rank = 4;
              prd.lastDate = prevDateStr;
              prd.state = "Up to date";
              prd.numMonths = numMonths;
              prd.color = "green";
              //done++;
           }
        }
        letterProcessing( prd,"PAPF",asofDate);
        //returnReport.add(prd);  // 2019 We just return the item now 
		
		
		/////End pap
		
		
		return item;
		*/
    }

    private final String LETTER1 = "L1";
    private final String LETTER2 = "L2";
    private final String PHONE1 = "P1";

    /** Updates the suggested recall contact from prior contact measurements; source-lab links are not report inputs. */
    private String letterProcessing(ReportItem item, String measurementType, Date asofDate) {
        if (item != null) {
            if (item.getState().equals("No Info") || item.getState().equals("due") || item.getState().equals("Overdue")) {
                // Get LAST contact method
                EctMeasurementsDataBeanHandler measurementDataHandler = new EctMeasurementsDataBeanHandler(item.getDemographicNo(), measurementType, false);
                logger.debug("getting followup data for " + item.getDemographicNo());

                Collection<EctMeasurementsDataBean> followupData = measurementDataHandler.getMeasurementsDataCollection();
                //NO Contact
                logger.debug("number of follow up " + followupData.size());
                if (followupData.size() == 0) {
                    item.setNextSuggestedProcedure(this.LETTER1);
                    return this.LETTER1;
                } else { //There has been contact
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
                            logger.debug("fluData " + measurementData.getDataField());
                            logger.debug("lastFollowup " + measurementData.getDateObservedAsDate() + " last procedure " + measurementData.getDateObservedAsDate());
                            logger.debug("toString: " + measurementData.toString());
                            item.setLastFollowup(observationDate);
                            item.setLastFollupProcedure(measurementData.getDataField());

                            if (measurementData.getDateObservedAsDate().before(oneyear.getTime())) {
                                item.setNextSuggestedProcedure(this.LETTER1);
                                return this.LETTER1;
                            }


                            if (item.getLastFollupProcedure().equals(this.PHONE1)) {
                                item.setNextSuggestedProcedure("----");
                                return "----";
                            }
                        }

                        logger.debug(item.getDemographicNo() + " obs" + observationDate + String.valueOf(observationDate.before(onemonth.getTime())) + " OneYear " + oneyear.getTime() + " " + String.valueOf(observationDate.after(oneyear.getTime())));
                        if (observationDate.before(onemonth.getTime()) && observationDate.after(oneyear.getTime())) {
                            ++count;
                        } else if (count > 1 && observationDate.after(oneyear.getTime())) {
                            ++count;
                        }

                        ++index;

                    }

                    switch (count) {
                        case 0:
                            item.setNextSuggestedProcedure(this.LETTER1);
                            break;
                        case 1:
                            item.setNextSuggestedProcedure(this.LETTER2);
                            break;
                        case 2:
                            item.setNextSuggestedProcedure(this.PHONE1);
                            break;
                        default:
                            item.setNextSuggestedProcedure("----");
                    }

                    return item.getNextSuggestedProcedure();

                }


            } else if (item.getState().equals("Refused")) {  //Not sure what to do about refused
                //prd.lastDate = "-----";
                EctMeasurementsDataBeanHandler measurementDataHandler = new EctMeasurementsDataBeanHandler(item.getDemographicNo(), measurementType, false);
                logger.debug("getting followup data for " + item.getDemographicNo());
                Collection followupData = measurementDataHandler.getMeasurementsDataCollection();
                if (followupData.size() > 0) {
                    EctMeasurementsDataBean measurementData = (EctMeasurementsDataBean) followupData.iterator().next();
                    item.setLastFollowup(measurementData.getDateObservedAsDate());
                    item.setLastFollupProcedure(measurementData.getDataField());
                }
                item.setNextSuggestedProcedure("----");
                //prd.numMonths;
            } else if (item.getState().equals("Ineligible")) {
                // Do nothing
                item.setNextSuggestedProcedure("----");
            } else if (item.getState().equals("Up to date")) {
                //Do nothing
                EctMeasurementsDataBeanHandler measurementDataHandler = new EctMeasurementsDataBeanHandler(item.getDemographicNo(), measurementType, false);
                logger.debug("getting followup data for " + item.getDemographicNo());
                Collection followupData = measurementDataHandler.getMeasurementsDataCollection();

                if (followupData.size() > 0) {
                    EctMeasurementsDataBean measurementData = (EctMeasurementsDataBean) followupData.iterator().next();
                    item.setLastFollowup(measurementData.getDateObservedAsDate());
                    item.setLastFollupProcedure(measurementData.getDataField());
                }
                item.setNextSuggestedProcedure("----");
            } else {
                logger.debug("NOT SURE WHAT HAPPEND IN THE LETTER PROCESSING");
            }
        }
        return null;
    }

    // Age at last birthday uses a sortable YYYYMMDD key. A partial date with a recorded zero
    // month or day and a short year with optional leading whitespace or a plus sign keep their MariaDB
    // interpretation. Malformed components and impossible dates cannot satisfy a completed-age or month-interval test.
    // The CDS maintenance guard's SQL parser cannot read a BETWEEN that ends with a CASE.
    private static final String DEMOGRAPHICS_WITH_BIRTH_DATE = """
            (SELECT demographic_no, sex, birth_year, CASE WHEN birth_month BETWEEN 0 AND 12
                AND birth_day >= 0 AND birth_day <= CASE
                    WHEN birth_month = 2 THEN CASE WHEN birth_year <> 0 AND MOD(birth_year, 4) = 0
                        AND (MOD(birth_year, 100) <> 0 OR MOD(birth_year, 400) = 0) THEN 29 ELSE 28 END
                    WHEN birth_month IN (4, 6, 9, 11) THEN 30 ELSE 31 END
                THEN birth_year * 10000 + birth_month * 100 + birth_day END AS birth_date_key
             FROM (SELECT demographic_no, sex, birth_month, birth_day,
                    CASE WHEN year_digits REGEXP '^[0-9]{1,4}$' THEN CAST(year_digits AS INTEGER) + CASE
                        WHEN CHAR_LENGTH(year_digits) <> 2 OR (year_digits = '00' AND birth_month = 0 AND birth_day = 0) THEN 0
                        WHEN year_digits < '70' THEN 2000 ELSE 1900 END END AS birth_year
                   FROM (SELECT demographic_no, sex,
                         REGEXP_REPLACE(year_of_birth, CONCAT('^[', CHAR(9), '-', CHAR(13), ' ]*[+]?[', CHAR(9), '-', CHAR(13), ' ]*'), '') AS year_digits,
                         CAST(NULLIF(REGEXP_SUBSTR(month_of_birth, '^[0-9]{1,2}$'), '') AS INTEGER) AS birth_month,
                         CAST(NULLIF(REGEXP_SUBSTR(date_of_birth, '^[0-9]{1,2}'), '') AS INTEGER) AS birth_day
                         FROM demographic) raw_birth) normalized_birth) d
            """;

    // Calendar-year modes historically used MariaDB's numeric coercion of the year alone.
    // Select that numeric prefix explicitly so malformed old values cannot abort the H2 query.
    private static final String CALENDAR_BIRTH_YEAR = """
            (CASE WHEN d.year_of_birth IS NOT NULL THEN COALESCE(CAST(NULLIF(REGEXP_SUBSTR(d.year_of_birth,
                CONCAT('^[', CHAR(9), '-', CHAR(13), ' ]*[+-]?([0-9]+([.][0-9]*)?|[.][0-9]+)([eE][+-]?[0-9]+)?')),
                '') AS DOUBLE), 0) END)
            """;

    private static Integer criterionNumber(String value) {
        try {
            return Integer.valueOf(value);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static String dateKey(String dateExpression) {
        return "(YEAR(" + dateExpression + ") * 10000 + MONTH(" + dateExpression + ") * 100 + DAY(" + dateExpression + "))";
    }

    private static String ageRangeBound(String bound, boolean lower, String asOf, String completedYears, Map<String, Object> params) {
        String parameter = lower ? "minimumAge" : "maximumAge";
        Integer years = criterionNumber(bound);
        if (years == null) {
            params.put(parameter, -AgeMonthsParser.parseMonths(bound));
            String boundary = dateKey("TIMESTAMPADD(MONTH, :" + parameter + ", " + asOf + ")");
            // The lower month boundary includes the birthday. The upper month boundary excludes it.
            return "d.birth_date_key " + (lower ? "<= " : "> ") + boundary;
        }
        params.put(parameter, years);
        return completedYears + (lower ? " >= :" : " <= :") + parameter;
    }

    private List<Integer> getDemographicDenominator(LoggedInInfo loggedInInfo, PreventionSearchTo1 frm, String provider) {
        Map<String, Object> params = new HashMap<>();
        String asOf = "CURRENT_DATE";
        Integer yearStyle = criterionNumber(frm.getAgeCalc());
        if (Integer.valueOf(1).equals(yearStyle)) {
            asOf = "CAST(:asofDate AS DATE)";
        }
        Integer selectedStyle = criterionNumber(frm.getAgeStyle());
        int ageStyle = selectedStyle == null ? 0 : selectedStyle;
        boolean completedAge = ageStyle == 2 || (ageStyle == 4 && yearStyle != null);
        String source = completedAge ? DEMOGRAPHICS_WITH_BIRTH_DATE : "demographic d";
        List<String> criteria = new ArrayList<>();
        String calendarYears = "(YEAR(" + asOf + ") - " + CALENDAR_BIRTH_YEAR + ")";
        String monthAndDay = "(MONTH(" + asOf + ") * 100 + DAY(" + asOf + "))";
        String completedYears = "(CASE WHEN d.birth_date_key IS NOT NULL THEN YEAR(" + asOf + ") - d.birth_year"
                + " - CASE WHEN " + monthAndDay + " < MOD(d.birth_date_key, 10000) THEN 1 ELSE 0 END END)";
        switch (ageStyle) {
            // The historical younger-than and exact-year filters compare birth years only.
            case 1, 2, 3 -> {
                String comparison = switch (ageStyle) {
                    case 1 -> calendarYears + " < :age";
                    case 2 -> completedYears + " > :age";
                    default -> calendarYears + " = :age";
                };
                criteria.add(comparison);
                params.put("age", frm.getAge1());
            }
            case 4 -> {
                if (completedAge) {
                    criteria.add(ageRangeBound(frm.getAge1(), true, asOf, completedYears, params));
                    criteria.add(ageRangeBound(frm.getAge2(), false, asOf, completedYears, params));
                } else {
                    criteria.add(calendarYears + " > :minimumAge AND " + calendarYears + " < :maximumAge");
                    params.put("minimumAge", frm.getAge1());
                    params.put("maximumAge", frm.getAge2());
                }
            }
            default -> { /* no age criterion */ }
        }
        if (!criteria.isEmpty() && Integer.valueOf(1).equals(yearStyle)) {
            params.put("asofDate", new java.sql.Date(frm.getAgeAsOf().getTime()));
        }
        Integer sex = criterionNumber(frm.getSex());
        if (Integer.valueOf(1).equals(sex) || Integer.valueOf(2).equals(sex)) {
            criteria.add("d.sex = :sex");
            params.put("sex", sex == 1 ? "F" : "M");
        }
        String sql = "SELECT d.demographic_no FROM " + source;
        if (!criteria.isEmpty()) {
            sql += " WHERE " + String.join(" AND ", criteria);
        }

        List<Object[]> candidates = formsDao.runParameterizedNativeQuery(sql, params);
        List<Integer> candidateIds = new ArrayList<>();
        for (Object[] candidate : candidates) {
            if (candidate != null && candidate[0] != null) {
                candidateIds.add((Integer) candidate[0]);
            }
        }
        List<Integer> readable = PreventionReportAccess.readableCandidates(loggedInInfo,
                securityInfoManager, candidateIds);
        if (frm.getRosterStat() == null) {
            return readable;
        }
        Date rosteredDate = frm.getRosterAsOf() == null ? new Date() : frm.getRosterAsOf();
        // Roster history is clinical chart data. A read failure for a permitted chart must reach the caller.
        return readable.stream().filter(patient -> PreventionReportUtil.wasEnrolledToThisProvider(
                demographicManager, demographicArchiveDao, loggedInInfo, patient, rosteredDate, provider)).toList();
    }

}
