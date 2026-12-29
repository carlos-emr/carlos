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

package io.github.carlos_emr.carlos.report.oscarMeasurements.pageUtil;

/**
 * The fields of a request to {@link RptInitializePatientsInAbnormalRangeCDMReportController}.
 *
 * @since 2026-12-29
 */
public class RptInitializePatientsInAbnormalRangeCDMReportForm {

    private String[] patientSeenCheckbox;
    private String startDateA;
    private String endDateA;

    /***************************************************************
     *Getter and Setter for Percentage of Patient in Abnormal range
     **************************************************************/
    private String[] abnormalCheckbox;

    private String[] startDateC;
    private String[] endDateC;
    private String[] upperBound;
    private String[] lowerBound;

    public String[] getPatientSeenCheckbox() {
        return patientSeenCheckbox;
    }

    public void setPatientSeenCheckbox(String[] patientSeenCheckbox) {
        this.patientSeenCheckbox = patientSeenCheckbox;
    }

    public String getStartDateA() {
        return startDateA;
    }

    public void setStartDateA(String startDateA) {
        this.startDateA = startDateA;
    }

    public String getEndDateA() {
        return endDateA;
    }

    public void setEndDateA(String endDateA) {
        this.endDateA = endDateA;
    }

    public String[] getAbnormalCheckbox() {
        return abnormalCheckbox;
    }

    public void setAbnormalCheckbox(String[] abnormalCheckbox) {
        this.abnormalCheckbox = abnormalCheckbox;
    }

    public String[] getStartDateC() {
        return startDateC;
    }

    public void setStartDateC(String[] startDateC) {
        this.startDateC = startDateC;
    }

    public String[] getEndDateC() {
        return endDateC;
    }

    public void setEndDateC(String[] endDateC) {
        this.endDateC = endDateC;
    }

    public String[] getUpperBound() {
        return upperBound;
    }

    public void setUpperBound(String[] upperBound) {
        this.upperBound = upperBound;
    }

    public String[] getLowerBound() {
        return lowerBound;
    }

    public void setLowerBound(String[] lowerBound) {
        this.lowerBound = lowerBound;
    }
}
