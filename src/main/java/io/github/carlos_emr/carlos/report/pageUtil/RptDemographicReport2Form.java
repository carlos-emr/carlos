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

package io.github.carlos_emr.carlos.report.pageUtil;

import io.github.carlos_emr.carlos.util.ConversionUtils;
import org.apache.commons.lang3.ArrayUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** What the demographic report asks for: the columns, the conditions, the order and the number of patients. */
public final class RptDemographicReport2Form {

    private String[] select;
    private String age;
    private String startYear;
    private String endYear;
    private String firstName;
    private String lastName;
    private String[] rosterStatus;
    private String sex;
    private String[] providerNo;
    private String[] patientStatus;
    private String queryName;
    private String savedQuery;
    private String orderBy;
    private String resultNum;
    private String ageStyle;
    private String asofDate;
    private String demoIds;
    private String setName;

    public String[] getSelect() {
        return select;
    }

    public void addDemoIfNotPresent() {
        if (select != null && !ArrayUtils.contains(select, "demographic_no")) {
            select = ArrayUtils.addFirst(select, "demographic_no");
        }
    }

    public void setSelect(String[] str) {
        select = str;
    }

    public String getAge() {
        return age;
    }

    public void setAge(String age) {
        this.age = age;
    }

    public String getStartYear() {
        return startYear;
    }

    public void setStartYear(String startYear) {
        this.startYear = startYear;
    }

    public String getEndYear() {
        return endYear;
    }

    public void setEndYear(String endYear) {
        this.endYear = endYear;
    }

    public String getFirstName() {
        return firstName;
    }

    public void setFirstName(String firstName) {
        this.firstName = firstName;
    }

    public String getLastName() {
        return lastName;
    }

    public void setLastName(String lastName) {
        this.lastName = lastName;
    }

    public String[] getRosterStatus() {
        return rosterStatus;
    }

    public void setRosterStatus(String[] rosterStatus) {
        this.rosterStatus = rosterStatus;
    }

    public String getSex() {
        return sex;
    }

    public void setSex(String sex) {
        this.sex = sex;
    }

    public String[] getProviderNo() {
        return providerNo;
    }

    public void setProviderNo(String[] providerNo) {
        this.providerNo = providerNo;
    }

    public String[] getPatientStatus() {
        return patientStatus;
    }

    public void setPatientStatus(String[] patientStatus) {
        this.patientStatus = patientStatus;
    }

    public String getQueryName() {
        return queryName;
    }

    public void setQueryName(String str) {
        this.queryName = str;
    }

    public String getSavedQuery() {
        return this.savedQuery;
    }

    public void setSavedQuery(String str) {
        this.savedQuery = str;
    }

    public String getOrderBy() {
        return Objects.requireNonNullElse(orderBy, "");
    }

    public void setOrderBy(String str) {
        this.orderBy = str;
    }

    public String getResultNum() {
        return Objects.requireNonNullElse(resultNum, "");
    }

    public void setResultNum(String str) {
        this.resultNum = str;
    }

    public String getAgeStyle() {
        return Objects.requireNonNullElse(ageStyle, "");
    }

    public void setAgeStyle(String str) {
        this.ageStyle = str;
    }

    public String getDemoIds() {
        return demoIds;
    }

    public void setDemoIds(String demoIds) {
        this.demoIds = demoIds;
    }

    public List<Integer> getDemographicIds() {
        List<Integer> result = new ArrayList<Integer>();
        if (getDemoIds() == null || getDemoIds().isEmpty()) {
            return result;
        }
        for (String s : getDemoIds().split("\\s|\\.|\\,|;")) {
            Integer i = ConversionUtils.fromIntString(s);
            if (i != null) {
                result.add(i);
            }
        }
        return result;
    }

    public String getAsofDate() {
        return asofDate;
    }

    public void setAsofDate(String asofDate) {
        this.asofDate = asofDate;
    }

    public String getSetName() {
        return setName;
    }

    public void setSetName(String setName) {
        this.setName = setName;
    }
}
