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
package io.github.carlos_emr.carlos.programs.dto;

import io.github.carlos_emr.carlos.commn.model.ClinicalProgramReferral;

import java.io.Serializable;

/**
 * The fields that a 1-click clinical program referral may fill in, and no others.
 *
 * @since 2026-12-13
 */
public class ProgramReferralFormDto implements Serializable {

    private static final long serialVersionUID = 1L;

    private Integer demographicNo;
    private Integer programId;
    private String priority = ClinicalProgramReferral.PRIORITY_ROUTINE;
    private String assignedProviderNo;
    private String reason;
    private String notes;
    private boolean createTickler;
    private boolean confirmOverCapacity;

    public Integer getDemographicNo() {
        return demographicNo;
    }

    public void setDemographicNo(Integer demographicNo) {
        this.demographicNo = demographicNo;
    }

    public Integer getProgramId() {
        return programId;
    }

    public void setProgramId(Integer programId) {
        this.programId = programId;
    }

    public String getPriority() {
        return priority;
    }

    public void setPriority(String priority) {
        this.priority = priority;
    }

    public String getAssignedProviderNo() {
        return assignedProviderNo;
    }

    public void setAssignedProviderNo(String assignedProviderNo) {
        this.assignedProviderNo = assignedProviderNo;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public String getNotes() {
        return notes;
    }

    public void setNotes(String notes) {
        this.notes = notes;
    }

    public boolean isCreateTickler() {
        return createTickler;
    }

    public void setCreateTickler(boolean createTickler) {
        this.createTickler = createTickler;
    }

    public boolean isConfirmOverCapacity() {
        return confirmOverCapacity;
    }

    public void setConfirmOverCapacity(boolean confirmOverCapacity) {
        this.confirmOverCapacity = confirmOverCapacity;
    }
}
