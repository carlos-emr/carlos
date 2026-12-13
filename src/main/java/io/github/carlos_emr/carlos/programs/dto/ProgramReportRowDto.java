/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.programs.dto;

/**
 * Aggregate report row for Program Activity &amp; Waitlist reporting with small-cell suppression
 * display strings for confidential programs.
 *
 * @since 2026-12-13
 */
public class ProgramReportRowDto {

    private final Integer programId;
    private final String programName;
    private final boolean confidential;
    private final String totalReferralsDisplay;
    private final String waitlistedDisplay;
    private final String onHoldDisplay;
    private final String enrolledDisplay;
    private final String completedDisplay;
    private final String declinedDisplay;
    private final String withdrawnDisplay;
    private final String avgWaitDaysDisplay;
    private final String medianWaitDaysDisplay;

    public ProgramReportRowDto(
            Integer programId,
            String programName,
            boolean confidential,
            String totalReferralsDisplay,
            String waitlistedDisplay,
            String onHoldDisplay,
            String enrolledDisplay,
            String completedDisplay,
            String declinedDisplay,
            String withdrawnDisplay,
            String avgWaitDaysDisplay,
            String medianWaitDaysDisplay) {
        this.programId = programId;
        this.programName = programName;
        this.confidential = confidential;
        this.totalReferralsDisplay = totalReferralsDisplay;
        this.waitlistedDisplay = waitlistedDisplay;
        this.onHoldDisplay = onHoldDisplay;
        this.enrolledDisplay = enrolledDisplay;
        this.completedDisplay = completedDisplay;
        this.declinedDisplay = declinedDisplay;
        this.withdrawnDisplay = withdrawnDisplay;
        this.avgWaitDaysDisplay = avgWaitDaysDisplay;
        this.medianWaitDaysDisplay = medianWaitDaysDisplay;
    }

    public Integer getProgramId() {
        return programId;
    }

    public String getProgramName() {
        return programName;
    }

    public boolean isConfidential() {
        return confidential;
    }

    public String getTotalReferralsDisplay() {
        return totalReferralsDisplay;
    }

    public String getWaitlistedDisplay() {
        return waitlistedDisplay;
    }

    public String getOnHoldDisplay() {
        return onHoldDisplay;
    }

    public String getEnrolledDisplay() {
        return enrolledDisplay;
    }

    public String getCompletedDisplay() {
        return completedDisplay;
    }

    public String getDeclinedDisplay() {
        return declinedDisplay;
    }

    public String getWithdrawnDisplay() {
        return withdrawnDisplay;
    }

    public String getAvgWaitDaysDisplay() {
        return avgWaitDaysDisplay;
    }

    public String getMedianWaitDaysDisplay() {
        return medianWaitDaysDisplay;
    }
}
