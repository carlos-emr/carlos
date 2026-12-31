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

import io.github.carlos_emr.carlos.commn.model.ClinicalProgram;
import io.github.carlos_emr.carlos.programs.dto.ClinicalProgramFormDto;

/**
 * The form of one clinical program.
 *
 * @param id nothing for a new program
 * @since 2026-12-31
 */
public record ProgramAdminForm(Integer id, String name, String description, Integer siteId, Integer capacity,
        boolean waitlistEnabled, boolean confidential, boolean active, String defaultLeadProviderNo, Long version) {

    static ProgramAdminForm ofNewProgram() {
        return new ProgramAdminForm(null, null, null, null, null, true, false, true, null, null);
    }

    static ProgramAdminForm of(ClinicalProgram program) {
        return new ProgramAdminForm(program.getId(), program.getName(), program.getDescription(), program.getSiteId(),
                program.getCapacity(), program.isWaitlistEnabled(), program.isConfidential(), program.isActive(),
                program.getDefaultLeadProviderNo(), ClinicalProgramFormDto.versionOf(program));
    }

    ClinicalProgramFormDto toDto() {
        ClinicalProgramFormDto dto = new ClinicalProgramFormDto();
        dto.setId(id);
        dto.setName(name);
        dto.setDescription(description);
        dto.setSiteId(siteId);
        dto.setCapacity(capacity);
        dto.setWaitlistEnabled(waitlistEnabled);
        dto.setConfidential(confidential);
        dto.setActive(active);
        dto.setDefaultLeadProviderNo(defaultLeadProviderNo);
        dto.setVersion(version);
        return dto;
    }
}
