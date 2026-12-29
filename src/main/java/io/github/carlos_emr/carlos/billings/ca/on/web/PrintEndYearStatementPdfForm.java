/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.on.web;

/**
 * The fields of a request to {@link PrintEndYearStatementPdfController}.
 *
 * @since 2026-12-29
 */
public class PrintEndYearStatementPdfForm {

    private String firstNameParam;
    private String lastNameParam;
    private String fromDateParam;
    private String toDateParam;
    private String demographicNoParam;
    private String statementDemographicNo;
    private String statementFromDate;
    private String statementToDate;

    public String getFirstNameParam() { return firstNameParam; }

    public void setFirstNameParam(String firstNameParam) { this.firstNameParam = firstNameParam; }

    public String getLastNameParam() { return lastNameParam; }

    public void setLastNameParam(String lastNameParam) { this.lastNameParam = lastNameParam; }

    public String getFromDateParam() { return fromDateParam; }

    public void setFromDateParam(String fromDateParam) { this.fromDateParam = fromDateParam; }

    public String getToDateParam() { return toDateParam; }

    public void setToDateParam(String toDateParam) { this.toDateParam = toDateParam; }

    public String getDemographicNoParam() { return demographicNoParam; }

    public void setDemographicNoParam(String demographicNoParam) { this.demographicNoParam = demographicNoParam; }

    /** @return the patient of the statement the page shows, or null when it shows none */
    public String getStatementDemographicNo() { return statementDemographicNo; }

    public void setStatementDemographicNo(String statementDemographicNo) { this.statementDemographicNo = statementDemographicNo; }

    /** @return the start date of the statement the page shows ({@code yyyy-MM-dd}, or empty for none) */
    public String getStatementFromDate() { return statementFromDate; }

    public void setStatementFromDate(String statementFromDate) { this.statementFromDate = statementFromDate; }

    /** @return the end date of the statement the page shows ({@code yyyy-MM-dd}, or empty for none) */
    public String getStatementToDate() { return statementToDate; }

    public void setStatementToDate(String statementToDate) { this.statementToDate = statementToDate; }
}
