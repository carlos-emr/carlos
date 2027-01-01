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
package io.github.carlos_emr.carlos.webserv.rest.conversion.summary;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.ResourceBundle;

import io.github.carlos_emr.carlos.managers.PreventionManager;
import io.github.carlos_emr.carlos.commn.model.Prevention;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.webserv.rest.to.model.SummaryItemTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.SummaryTo1;
import org.springframework.stereotype.Component;

import io.github.carlos_emr.carlos.prevention.PreventionDS;
import io.github.carlos_emr.carlos.prevention.PreventionData;
import io.github.carlos_emr.carlos.prevention.PreventionDisplayConfig;
import io.github.carlos_emr.carlos.prevention.PreventionDateService;
import io.github.carlos_emr.carlos.prevention.dto.PreventionDatePrecisionException;
import io.github.carlos_emr.carlos.prevention.dto.PreventionSourceUnavailableException;
import io.github.carlos_emr.carlos.webserv.rest.util.RestHttpException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;


@Component
public class PreventionsSummary implements Summary {

    private final PreventionManager preventionManager;
    private final PreventionDateService dateService;

    public PreventionsSummary(PreventionManager preventionManager, PreventionDateService dateService) {
        this.preventionManager = preventionManager;
        this.dateService = dateService;
    }

    public SummaryTo1 getSummary(LoggedInInfo loggedInInfo, Integer demographicNo, String summaryCode) {

        SummaryTo1 summary = new SummaryTo1("Preventions", 0, SummaryTo1.PREVENTIONS);

        List<SummaryItemTo1> list = summary.getSummaryItem();

        try {
            preventionsList(loggedInInfo, list, demographicNo);
        } catch (PreventionSourceUnavailableException unavailable) {
            // A prevention read failed (logged where it failed). The summary keeps its shape and
            // says so in one highlighted item. The items gathered before the failure are dropped:
            // listed on their own they would read as the patient's whole prevention history. An
            // empty summary or an HTTP 500 would hide the reason from the chart's summary panel.
            PreventionData.logUnreadable("REST preventions summary", demographicNo);
            list.clear();
            list.add(unreadableItem(loggedInInfo, demographicNo));
        }

        return summary;
    }

    /**
     * The single item of a summary whose preventions could not be read: the same kind of item,
     * link and warning style the summary gives a prevention that decision support flags, with
     * localized text that says the list is missing and what to do.
     */
    private static SummaryItemTo1 unreadableItem(LoggedInInfo loggedInInfo, Integer demographicNo) {
        Locale locale = loggedInInfo == null || loggedInInfo.getLocale() == null
                ? Locale.getDefault() : loggedInInfo.getLocale();
        ResourceBundle messages = ResourceBundle.getBundle("oscarResources", locale);
        SummaryItemTo1 item = new SummaryItemTo1(0, messages.getString("prevention.unreadable.label"),
                "../prevention/ViewPreventionIndex?demographic_no=" + demographicNo, "prevention");
        item.setIndicatorClass("highlight");
        item.setWarning(messages.getString("prevention.unreadable.message"));
        return item;
    }


    @SuppressWarnings("unchecked")
    private void preventionsList(LoggedInInfo loggedInInfo, List<SummaryItemTo1> list, Integer demographicNo) {

        String url = "../prevention/ViewPreventionIndex?demographic_no=" + demographicNo;

        //saved preventions for demographicNo
        List<Prevention> preventions = preventionManager.getPreventionsByDemographicNo(loggedInInfo, demographicNo);
        // This summary's public Date field has no precision protocol. Refuse the operation
        // with an upgrade path; returning only exact rows would silently omit clinical history.
        try {
            for (Prevention prevention : preventions) if (prevention.isCdsImported()) dateService.getDate(prevention).requireExact();
        } catch (PreventionDatePrecisionException unsafe) {
            throw new RestHttpException(ResponseEntity.status(HttpStatus.CONFLICT)
                    .contentType(MediaType.TEXT_PLAIN)
                    .body(unsafe.getMessage() + "; use /preventions/active/precision"));
        }

        SummaryItemTo1 summaryItem;

        io.github.carlos_emr.carlos.prevention.Prevention p = PreventionData.getPrevention(loggedInInfo, demographicNo);

        PreventionDS pf = SpringUtils.getBean(PreventionDS.class);

        try {
            pf.getMessages(p);
        } catch (Exception dsException) {
            throw new PreventionSourceUnavailableException(dsException);
        }

        //create list of preventions
        PreventionDisplayConfig pdc = PreventionDisplayConfig.getInstance();
        ArrayList<HashMap<String, String>> prevList = pdc.getPreventions();

        //get warnings from list of preventions for demographicNo
        @SuppressWarnings("rawtypes")
        Map warningTable = p.getWarningMsgs();

        List<String> items = new ArrayList<String>();

        for (int i = 0; i < prevList.size(); i++) {

            HashMap<String, String> h = prevList.get(i);
            String prevName = h.get("name");
            ArrayList<Map<String, Object>> alist = PreventionData.getPreventionData(loggedInInfo, prevName, demographicNo);
            Date demographicDateOfBirth = PreventionData.getDemographicDateOfBirth(loggedInInfo, demographicNo);

            boolean show = pdc.display(loggedInInfo, h, demographicNo.toString(), alist.size());
            if (show) {
                //add warnings right away so they display first
                if (warningTable.containsKey(prevName)) {
                    summaryItem = new SummaryItemTo1(0, prevName, url, "prevention");
                    summaryItem.setIndicatorClass("highlight");
                    summaryItem.setWarning(warningTable.get(prevName).toString());
                    list.add(summaryItem);
                } else {

                    if (!isPreventionExist(preventions, prevName)) {//don't add to items if data entered already
                        items.add(prevName);
                    }
                }

            }
        }


        //add the rest of the items
        for (int idx = 0; idx < items.size(); ++idx) {
            summaryItem = new SummaryItemTo1(0, items.get(idx), url, "prevention");
            list.add(summaryItem);
        }

        var locale = java.util.Objects.requireNonNullElse(loggedInInfo.getLocale(), Locale.getDefault());
        var messages = ResourceBundle.getBundle("oscarResources", locale);
        for (Prevention prevention : preventions) {
            summaryItem = new SummaryItemTo1(prevention.getId(), prevention.getPreventionType(), url, "prevention");
            summaryItem.setDate(prevention.getPreventionDate());
            if (pdc.isCatalogueUncertain(prevention.getPreventionType())) {
                summaryItem.setIndicatorClass("highlight");
                summaryItem.setWarning(messages.getString("prevention.cvc.catalogueUncertain"));
            }
            if (prevention.getRefusedRawValue() < 0) {
                summaryItem.setIndicatorClass("highlight");
                String unknown = messages.getString("prevention.statusUnknown");
                String warning = summaryItem.getWarning();
                summaryItem.setWarning(warning == null ? unknown : warning + " " + unknown);
            }
            // An abnormal or pending result remains clinically relevant even if the outcome is unknown.
            if (prevention.isRefused()) {
                summaryItem.setIndicatorClass("refused");
            } else if (prevention.isIneligible()) {
                summaryItem.setIndicatorClass("ineligible");
            } else {
                String result = PreventionData.getExtValue(String.valueOf(prevention.getId()), "result");
                if ("abnormal".equals(result)) {
                    summaryItem.setIndicatorClass("abnormal-prev");
                } else if ("pending".equals(result)) {
                    summaryItem.setIndicatorClass("pending");
                }
            }

            list.add(summaryItem);
        }

        //sort items
        //Collections.sort(list, new ChronologicAsc());

    }

    private boolean isPreventionExist(List<Prevention> preventions, String prevName) {

        for (Prevention prevention : preventions) {
            if (java.util.Objects.equals(prevention.getPreventionType(), prevName)) {
                return true;
            }
        }

        return false;
    }
	
	/* @SuppressWarnings("rawtypes")
	 public class ChronologicAsc implements Comparator {
		 public int compare( Object o1, Object o2 ) {
			 Item i1 = (Item)o1;
			 Item i2 = (Item)o2;
			 Date d1 = i1.getDate();
			 Date d2 = i2.getDate();

			 if( d1 == null && d2 != null )
				 return -1;
			 else if( d1 != null && d2 == null )
				 return 1;
			 else if( d1 == null && d2 == null )
				 return 0;
			 else
				 return -(i1.getDate().compareTo(i2.getDate()));
		 }
	 }*/

}
