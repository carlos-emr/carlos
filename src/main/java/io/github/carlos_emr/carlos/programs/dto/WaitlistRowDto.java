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

import io.github.carlos_emr.carlos.commn.model.ClinicalProgramReferral;

/**
 * View-model row for the Programs &amp; Waitlist queue page.
 *
 * @since 2026-12-13
 */
public class WaitlistRowDto {

    private final ClinicalProgramReferral referral;
    private final String programName;
    private final boolean programActive;
    private final boolean atCapacity;
    private final long enrolledCount;
    private final Integer capacity;
    private final Integer displayDemographicNo;
    private final String patientName;
    private final long waitDays;
    private final String assignedProviderName;
    private final boolean reassignmentNeeded;

    public WaitlistRowDto(
            ClinicalProgramReferral referral,
            String programName,
            boolean programActive,
            boolean atCapacity,
            long enrolledCount,
            Integer capacity,
            Integer displayDemographicNo,
            String patientName,
            long waitDays,
            String assignedProviderName,
            boolean reassignmentNeeded) {
        this.referral = referral;
        this.programName = programName;
        this.programActive = programActive;
        this.atCapacity = atCapacity;
        this.enrolledCount = enrolledCount;
        this.capacity = capacity;
        this.displayDemographicNo = displayDemographicNo;
        this.patientName = patientName;
        this.waitDays = waitDays;
        this.assignedProviderName = assignedProviderName;
        this.reassignmentNeeded = reassignmentNeeded;
    }

    public ClinicalProgramReferral getReferral() {
        return referral;
    }

    public String getProgramName() {
        return programName;
    }

    public boolean isProgramActive() {
        return programActive;
    }

    public boolean isAtCapacity() {
        return atCapacity;
    }

    public long getEnrolledCount() {
        return enrolledCount;
    }

    public Integer getCapacity() {
        return capacity;
    }

    /** The current chart for display and navigation. The referral retains its original chart. */
    public Integer getDisplayDemographicNo() {
        return displayDemographicNo;
    }

    public String getPatientName() {
        return patientName;
    }

    public long getWaitDays() {
        return waitDays;
    }

    public String getAssignedProviderName() {
        return assignedProviderName;
    }

    public boolean isReassignmentNeeded() {
        return reassignmentNeeded;
    }
}
