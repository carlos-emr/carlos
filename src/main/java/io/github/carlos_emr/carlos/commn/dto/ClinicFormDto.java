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
package io.github.carlos_emr.carlos.commn.dto;

import io.github.carlos_emr.carlos.commn.model.Clinic;
import java.io.Serial;
import java.io.Serializable;

/**
 * Flat form-binding DTO for {@code ClinicManageController}, exposing only editable clinic
 * configuration fields and excluding the primary key and transient FHIR contact metadata.
 *
 * @since 2026-12-06
 */
public class ClinicFormDto implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private String clinicName;
    private String clinicAddress;
    private String clinicCity;
    private String clinicPostal;
    private String clinicPhone;
    private String clinicFax;
    private String clinicLocationCode;
    private String status;
    private String clinicProvince;
    private String clinicDelimPhone;
    private String clinicDelimFax;
    private boolean enableDigitalSignatures;
    private int rxInteractionWarningLevel;
    private boolean enableGroupNotes;
    private boolean enableEncounterTime;

    /**
     * Populates a DTO from an existing {@link Clinic} entity.
     *
     * @param entity Clinic the source entity, or {@code null}
     * @return ClinicFormDto populated DTO (never {@code null})
     */
    public static ClinicFormDto from(Clinic entity) {
        ClinicFormDto dto = new ClinicFormDto();
        if (entity != null) {
            dto.setClinicName(entity.getClinicName());
            dto.setClinicAddress(entity.getClinicAddress());
            dto.setClinicCity(entity.getClinicCity());
            dto.setClinicPostal(entity.getClinicPostal());
            dto.setClinicPhone(entity.getClinicPhone());
            dto.setClinicFax(entity.getClinicFax());
            dto.setClinicLocationCode(entity.getClinicLocationCode());
            dto.setStatus(entity.getStatus());
            dto.setClinicProvince(entity.getClinicProvince());
            dto.setClinicDelimPhone(entity.getClinicDelimPhone());
            dto.setClinicDelimFax(entity.getClinicDelimFax());
        }
        return dto;
    }

    public String getClinicName() {
        return clinicName;
    }

    public void setClinicName(String clinicName) {
        this.clinicName = clinicName;
    }

    public String getClinicAddress() {
        return clinicAddress;
    }

    public void setClinicAddress(String clinicAddress) {
        this.clinicAddress = clinicAddress;
    }

    public String getClinicCity() {
        return clinicCity;
    }

    public void setClinicCity(String clinicCity) {
        this.clinicCity = clinicCity;
    }

    public String getClinicPostal() {
        return clinicPostal;
    }

    public void setClinicPostal(String clinicPostal) {
        this.clinicPostal = clinicPostal;
    }

    public String getClinicPhone() {
        return clinicPhone;
    }

    public void setClinicPhone(String clinicPhone) {
        this.clinicPhone = clinicPhone;
    }

    public String getClinicFax() {
        return clinicFax;
    }

    public void setClinicFax(String clinicFax) {
        this.clinicFax = clinicFax;
    }

    public String getClinicLocationCode() {
        return clinicLocationCode;
    }

    public void setClinicLocationCode(String clinicLocationCode) {
        this.clinicLocationCode = clinicLocationCode;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getClinicProvince() {
        return clinicProvince;
    }

    public void setClinicProvince(String clinicProvince) {
        this.clinicProvince = clinicProvince;
    }

    public String getClinicDelimPhone() {
        return clinicDelimPhone;
    }

    public void setClinicDelimPhone(String clinicDelimPhone) {
        this.clinicDelimPhone = clinicDelimPhone;
    }

    public String getClinicDelimFax() {
        return clinicDelimFax;
    }

    public void setClinicDelimFax(String clinicDelimFax) {
        this.clinicDelimFax = clinicDelimFax;
    }

    public boolean isEnableDigitalSignatures() {
        return enableDigitalSignatures;
    }

    public void setEnableDigitalSignatures(boolean enableDigitalSignatures) {
        this.enableDigitalSignatures = enableDigitalSignatures;
    }

    public int getRxInteractionWarningLevel() {
        return rxInteractionWarningLevel;
    }

    public void setRxInteractionWarningLevel(int rxInteractionWarningLevel) {
        this.rxInteractionWarningLevel = rxInteractionWarningLevel;
    }

    public boolean isEnableGroupNotes() {
        return enableGroupNotes;
    }

    public void setEnableGroupNotes(boolean enableGroupNotes) {
        this.enableGroupNotes = enableGroupNotes;
    }

    public boolean isEnableEncounterTime() {
        return enableEncounterTime;
    }

    public void setEnableEncounterTime(boolean enableEncounterTime) {
        this.enableEncounterTime = enableEncounterTime;
    }
}
