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

import java.util.Date;

/**
 * Masked-aware summary of a patient's clinical program referral/enrollment for eChart
 * and Master Demographic display.
 *
 * @since 2026-12-13
 */
public class PatientProgramSummary {

    private final Integer referralId;
    private final Integer programId;
    private final String displayName;
    private final String status;
    private final String priority;
    private final Date referredAt;
    private final boolean masked;

    public PatientProgramSummary(
            Integer referralId,
            Integer programId,
            String displayName,
            String status,
            String priority,
            Date referredAt,
            boolean masked) {
        this.referralId = referralId;
        this.programId = programId;
        this.displayName = displayName;
        this.status = status;
        this.priority = priority;
        this.referredAt = referredAt;
        this.masked = masked;
    }

    public Integer getReferralId() {
        return referralId;
    }

    public Integer getProgramId() {
        return programId;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getStatus() {
        return status;
    }

    public String getPriority() {
        return priority;
    }

    public Date getReferredAt() {
        return referredAt;
    }

    public boolean isMasked() {
        return masked;
    }
}
