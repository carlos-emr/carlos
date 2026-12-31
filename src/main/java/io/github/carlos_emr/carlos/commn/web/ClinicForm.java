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
 * Modifications by CARLOS Contributors, 2026: rewritten from ClinicManage2Action.java.
 */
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
 * Modifications by CARLOS Contributors, 2026: rewritten from ClinicFormDto.java.
 */

package io.github.carlos_emr.carlos.commn.web;

import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.service.ClinicInformationService.ClinicalSettings;

/**
 * What the page {@code admin/clinicAdmin} sends.
 *
 * @param id                      empty as long as there is no clinic
 * @param clinicSettingsSubmitted whether the form had the boxes of the settings: a box without a tick sends nothing
 * @since 2026-12-31
 */
public record ClinicForm(Integer id, String status, String clinicName, String clinicAddress, String clinicCity,
                         String clinicProvince, String clinicPostal, String clinicPhone, String clinicFax,
                         String clinicLocationCode, String clinicDelimPhone, String clinicDelimFax,
                         boolean clinicSettingsSubmitted, boolean enableDigitalSignatures, boolean enableGroupNotes,
                         boolean enableEncounterTime, Integer rxInteractionWarningLevel) {

    /** Everything but the numbers, which are checked before they are stored. */
    void copyTo(Clinic clinic) {
        clinic.setClinicName(clinicName);
        clinic.setClinicAddress(clinicAddress);
        clinic.setClinicCity(clinicCity);
        clinic.setClinicPostal(clinicPostal);
        clinic.setClinicLocationCode(clinicLocationCode);
        clinic.setClinicProvince(clinicProvince);
        if ("A".equals(status) || "I".equals(status)) {
            clinic.setStatus(status);
        }
    }

    /** @return {@code null} if the form had no settings */
    ClinicalSettings settings() {
        return !clinicSettingsSubmitted ? null : new ClinicalSettings(enableDigitalSignatures,
                rxInteractionWarningLevel == null ? 0 : rxInteractionWarningLevel, enableGroupNotes, enableEncounterTime);
    }
}
