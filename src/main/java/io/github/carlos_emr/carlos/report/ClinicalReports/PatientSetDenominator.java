/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */


package io.github.carlos_emr.carlos.report.ClinicalReports;

import java.util.ArrayList;
import java.util.Hashtable;
import java.util.List;

import io.github.carlos_emr.carlos.report.data.DemographicSets;

/**
 * @author rjonasz
 */
public class PatientSetDenominator implements Denominator {
    private String[] replaceKeys;
    private String id = null;
    private String name = null;
    private Hashtable replaceableValues = null;
    private DemographicSets demographicSets;

    /**
     * Creates a new instance of PatientSetDenominator
     */
    public PatientSetDenominator() {
        replaceKeys = new String[1];
        replaceKeys[0] = "patientSet";
    }

    /**
     * Creates a new instance backed by the provided patient-set lookup service.
     *
     * @param demographicSets DemographicSets service used to resolve set names and members
     */
    public PatientSetDenominator(DemographicSets demographicSets) {
        this();
        this.demographicSets = demographicSets;
    }

    public void setDemographicSets(DemographicSets demographicSets) {
        this.demographicSets = demographicSets;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public PatientSetDenominator copy() {
        PatientSetDenominator clone = new PatientSetDenominator(this.demographicSets);
        clone.id = this.id;
        clone.name = this.name;
        clone.replaceKeys = this.replaceKeys == null ? null : this.replaceKeys.clone();
        return clone;
    }

    public List getDenominatorList() {
        if (this.demographicSets == null) {
            throw new IllegalStateException("DemographicSets is required");
        }
        List<String> list = new ArrayList<String>();
        List<String> strNames = null;
        if (this.hasReplaceableValues()) {
            if (replaceableValues == null) {
                return List.of();
            }
            strNames = new ArrayList<String>(replaceableValues.values());
            list = this.demographicSets.getDemographicSet(strNames);
        } else {
            list = this.demographicSets.getDemographicSets();
        }

        return list;
    }

    public void setReplaceableValues(Hashtable vals) {
        replaceableValues = vals;
    }

    public Hashtable getReplaceableValues() {
        return replaceableValues;
    }

    public boolean hasReplaceableValues() {
        return true;
    }

    public String[] getReplaceableKeys() {
        return replaceKeys;
    }


    public String getDenominatorName() {
        return this.name;
    }

    public void setDenominatorName(String name) {
        this.name = name;
    }
}
