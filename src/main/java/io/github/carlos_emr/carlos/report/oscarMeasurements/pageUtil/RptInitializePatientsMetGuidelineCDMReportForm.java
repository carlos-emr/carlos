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
 * The fields of a request to {@link RptInitializePatientsMetGuidelineCDMReportController}.
 *
 * @since 2026-12-29
 */
public class RptInitializePatientsMetGuidelineCDMReportForm {

    private String[] patientSeenCheckbox;
    private String startDateA;
    private String endDateA;
    private String[] guidelineCheckbox;
    private String[] startDateB;
    private String[] endDateB;
    private String[] idB;
    private String[] guildlineB;
    private String aboveBelow;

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

    public String[] getGuidelineCheckbox() {
        return guidelineCheckbox;
    }

    public void setGuidelineCheckbox(String[] guidelineCheckbox) {
        this.guidelineCheckbox = guidelineCheckbox;
    }

    public String[] getStartDateB() {
        return startDateB;
    }

    public void setStartDateB(String[] startDateB) {
        this.startDateB = startDateB;
    }

    public String[] getEndDateB() {
        return endDateB;
    }

    public void setEndDateB(String[] endDateB) {
        this.endDateB = endDateB;
    }

    public String[] getIdB() {
        return idB;
    }

    public void setIdB(String[] idB) {
        this.idB = idB;
    }

    public String[] getGuidelineB() {
        return guildlineB;
    }

    public void setGuidelineB(String[] guildlineB) {
        this.guildlineB = guildlineB;
    }

    public String getAboveBelow() {
        return aboveBelow;
    }

    public void setAboveBelow(String aboveBelow) {
        this.aboveBelow = aboveBelow;
    }
}
