package io.github.carlos_emr.carlos.prev.reports;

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

import java.util.List;

import com.fasterxml.jackson.annotation.JsonGetter;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;

import io.github.carlos_emr.carlos.webserv.rest.to.model.PreventionSearchTo1;

import io.github.carlos_emr.carlos.prevention.reports.ReportItem;

public class Report {

    private int totalPatients = 0;
    private int ineligiblePatients = 0;
    private int up2date = 0;
    private int eligibilityReviewPatients;
    private PreventionSearchTo1 searchConfig = null;
    private boolean active = true;

    /*
     h.put("up2date",""+Math.round(done));
          h.put("percent",percentStr);
          h.put("percentWithGrace",percentWithGraceStr);
          h.put("returnReport",returnReport);
          h.put("inEligible", ""+inList);
          h.put("eformSearch","Mam");
          h.put("followUpType","PAPF");
          h.put("BillCode", "Q001A");
     */
    private List<ReportItem> items;

    public List<ReportItem> getItems() {
        return items;
    }

    public void setItems(List<ReportItem> items) {
        this.items = items;
    }

    public int getTotalPatients() {
        return totalPatients;
    }

    public void setTotalPatients(int totalPatients) {
        this.totalPatients = totalPatients;
    }

    @JsonIgnore
    public int getIneligiblePatients() {
        return ineligiblePatients;
    }

    /** The cohort-wide eligibility total is withheld until all relevant records can be classified. */
    @JsonGetter("ineligiblePatients")
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private Integer reportedIneligiblePatients() {
        return eligibilityReviewPatients == 0 ? ineligiblePatients : null;
    }

    public void setIneligiblePatients(int ineligiblePatients) {
        this.ineligiblePatients = ineligiblePatients;
    }

    /** A cohort with any rows awaiting eligibility review has no adjudicated coverage rate. */
    public int getEligibilityReviewPatients() {
        return eligibilityReviewPatients;
    }

    public void incrementEligibilityReviewPatients() {
        eligibilityReviewPatients++;
    }

    public int getUp2date() {
        return up2date;
    }

    public void setUp2date(int up2date) {
        this.up2date = up2date;
    }

    public PreventionSearchTo1 getSearchConfig() {
        return searchConfig;
    }

    public void setSearchConfig(PreventionSearchTo1 searchConfig) {
        this.searchConfig = searchConfig;
    }

    public void incrementTotalPatients() {
        this.totalPatients++;
    }

    public void incrementIneligiblePatients() {
        this.ineligiblePatients++;
    }

    public void incrementUp2Date() {
        this.up2date++;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }
}
