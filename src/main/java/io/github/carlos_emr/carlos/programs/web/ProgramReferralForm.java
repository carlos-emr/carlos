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
package io.github.carlos_emr.carlos.programs.web;

import io.github.carlos_emr.carlos.commn.model.ClinicalProgramReferral;
import io.github.carlos_emr.carlos.programs.dto.ProgramReferralFormDto;

/**
 * The referral of a patient to a clinical program. Without a priority it is a routine referral.
 *
 * @since 2026-12-31
 */
public record ProgramReferralForm(Integer demographicNo, Integer programId, String priority, String assignedProviderNo,
        String reason, String notes, boolean createTickler, boolean confirmOverCapacity) {

    public ProgramReferralForm {
        priority = priority == null ? ClinicalProgramReferral.PRIORITY_ROUTINE : priority;
    }

    static ProgramReferralForm blank(Integer demographicNo) {
        return new ProgramReferralForm(demographicNo, null, null, null, null, null, false, false);
    }

    ProgramReferralFormDto toDto() {
        ProgramReferralFormDto dto = new ProgramReferralFormDto();
        dto.setDemographicNo(demographicNo);
        dto.setProgramId(programId);
        dto.setPriority(priority);
        dto.setAssignedProviderNo(assignedProviderNo);
        dto.setReason(reason);
        dto.setNotes(notes);
        dto.setCreateTickler(createTickler);
        dto.setConfirmOverCapacity(confirmOverCapacity);
        return dto;
    }

    /** Names no value: it carries the reason of a referral. */
    @Override
    public String toString() {
        return "ProgramReferralForm";
    }
}
