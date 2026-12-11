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
package io.github.carlos_emr.carlos.commn.dto;

import io.github.carlos_emr.carlos.commn.model.Facility;

import java.io.Serial;
import java.io.Serializable;

/**
 * Flat form-binding DTO for the two {@code FacilityManager2Action} endpoints,
 * exposing only allowlisted editable facility fields and excluding lifecycle or
 * internal columns such as {@code disabled}, {@code lastUpdated}, and legacy OCAN flags.
 *
 * @since 2026-12-06
 */
public class FacilityFormDto implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private Integer id;
    private String name;
    private String description;
    private String contactName;
    private String contactEmail;
    private String contactPhone;
    private boolean hic;
    private Integer orgId;
    private Integer sectorId;
    private boolean enableHealthNumberRegistry = true;
    private boolean enableDigitalSignatures;
    private boolean enableAnonymous;
    private boolean enablePhoneEncounter;
    private boolean enableGroupNotes;
    private boolean enableEncounterTime;
    private boolean enableEncounterTransportationTime;
    private int rxInteractionWarningLevel;
    private String vacancyWithdrawnTicklerProvider;
    private Integer vacancyWithdrawnTicklerDemographic;
    private Integer registrationIntake;
    private int displayAllVacancies = 1;
    private String assignNewVacancyTicklerProvider;
    private Integer assignNewVacancyTicklerDemographic;
    private String assignRejectedVacancyApplicant;

    /**
     * Populates a DTO from an existing {@link Facility} entity for form display.
     *
     * @param entity Facility the source entity, or {@code null}
     * @return FacilityFormDto populated DTO (never {@code null})
     */
    public static FacilityFormDto from(Facility entity) {
        FacilityFormDto dto = new FacilityFormDto();
        if (entity != null) {
            dto.setId(entity.getId());
            dto.setName(entity.getName());
            dto.setDescription(entity.getDescription());
            dto.setContactName(entity.getContactName());
            dto.setContactEmail(entity.getContactEmail());
            dto.setContactPhone(entity.getContactPhone());
            dto.setHic(entity.isHic());
            dto.setOrgId(entity.getOrgId());
            dto.setSectorId(entity.getSectorId());
            dto.setEnableHealthNumberRegistry(entity.isEnableHealthNumberRegistry());
            dto.setEnableDigitalSignatures(entity.isEnableDigitalSignatures());
            dto.setEnableAnonymous(entity.isEnableAnonymous());
            dto.setEnablePhoneEncounter(entity.isEnablePhoneEncounter());
            dto.setEnableGroupNotes(entity.isEnableGroupNotes());
            dto.setEnableEncounterTime(entity.isEnableEncounterTime());
            dto.setEnableEncounterTransportationTime(entity.isEnableEncounterTransportationTime());
            dto.setRxInteractionWarningLevel(entity.getRxInteractionWarningLevel());
            dto.setVacancyWithdrawnTicklerProvider(entity.getVacancyWithdrawnTicklerProvider());
            dto.setVacancyWithdrawnTicklerDemographic(entity.getVacancyWithdrawnTicklerDemographic());
            dto.setRegistrationIntake(entity.getRegistrationIntake());
            dto.setDisplayAllVacancies(entity.getDisplayAllVacancies());
            dto.setAssignNewVacancyTicklerProvider(entity.getAssignNewVacancyTicklerProvider());
            dto.setAssignNewVacancyTicklerDemographic(entity.getAssignNewVacancyTicklerDemographic());
            dto.setAssignRejectedVacancyApplicant(entity.getAssignRejectedVacancyApplicant());
        }
        return dto;
    }

    public Integer getId() {
        return id;
    }

    public void setId(Integer id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getContactName() {
        return contactName;
    }

    public void setContactName(String contactName) {
        this.contactName = contactName;
    }

    public String getContactEmail() {
        return contactEmail;
    }

    public void setContactEmail(String contactEmail) {
        this.contactEmail = contactEmail;
    }

    public String getContactPhone() {
        return contactPhone;
    }

    public void setContactPhone(String contactPhone) {
        this.contactPhone = contactPhone;
    }

    public boolean isHic() {
        return hic;
    }

    public void setHic(boolean hic) {
        this.hic = hic;
    }

    public Integer getOrgId() {
        return orgId;
    }

    public void setOrgId(Integer orgId) {
        this.orgId = orgId;
    }

    public Integer getSectorId() {
        return sectorId;
    }

    public void setSectorId(Integer sectorId) {
        this.sectorId = sectorId;
    }

    public boolean isEnableHealthNumberRegistry() {
        return enableHealthNumberRegistry;
    }

    public void setEnableHealthNumberRegistry(boolean enableHealthNumberRegistry) {
        this.enableHealthNumberRegistry = enableHealthNumberRegistry;
    }

    public boolean isEnableDigitalSignatures() {
        return enableDigitalSignatures;
    }

    public void setEnableDigitalSignatures(boolean enableDigitalSignatures) {
        this.enableDigitalSignatures = enableDigitalSignatures;
    }

    public boolean isEnableAnonymous() {
        return enableAnonymous;
    }

    public void setEnableAnonymous(boolean enableAnonymous) {
        this.enableAnonymous = enableAnonymous;
    }

    public boolean isEnablePhoneEncounter() {
        return enablePhoneEncounter;
    }

    public void setEnablePhoneEncounter(boolean enablePhoneEncounter) {
        this.enablePhoneEncounter = enablePhoneEncounter;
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

    public boolean isEnableEncounterTransportationTime() {
        return enableEncounterTransportationTime;
    }

    public void setEnableEncounterTransportationTime(boolean enableEncounterTransportationTime) {
        this.enableEncounterTransportationTime = enableEncounterTransportationTime;
    }

    public int getRxInteractionWarningLevel() {
        return rxInteractionWarningLevel;
    }

    public void setRxInteractionWarningLevel(int rxInteractionWarningLevel) {
        this.rxInteractionWarningLevel = rxInteractionWarningLevel;
    }

    public String getVacancyWithdrawnTicklerProvider() {
        return vacancyWithdrawnTicklerProvider;
    }

    public void setVacancyWithdrawnTicklerProvider(String vacancyWithdrawnTicklerProvider) {
        this.vacancyWithdrawnTicklerProvider = vacancyWithdrawnTicklerProvider;
    }

    public Integer getVacancyWithdrawnTicklerDemographic() {
        return vacancyWithdrawnTicklerDemographic;
    }

    public void setVacancyWithdrawnTicklerDemographic(Integer vacancyWithdrawnTicklerDemographic) {
        this.vacancyWithdrawnTicklerDemographic = vacancyWithdrawnTicklerDemographic;
    }

    public Integer getRegistrationIntake() {
        return registrationIntake;
    }

    public void setRegistrationIntake(Integer registrationIntake) {
        this.registrationIntake = registrationIntake;
    }

    public int getDisplayAllVacancies() {
        return displayAllVacancies;
    }

    public void setDisplayAllVacancies(int displayAllVacancies) {
        this.displayAllVacancies = displayAllVacancies;
    }

    public String getAssignNewVacancyTicklerProvider() {
        return assignNewVacancyTicklerProvider;
    }

    public void setAssignNewVacancyTicklerProvider(String assignNewVacancyTicklerProvider) {
        this.assignNewVacancyTicklerProvider = assignNewVacancyTicklerProvider;
    }

    public Integer getAssignNewVacancyTicklerDemographic() {
        return assignNewVacancyTicklerDemographic;
    }

    public void setAssignNewVacancyTicklerDemographic(Integer assignNewVacancyTicklerDemographic) {
        this.assignNewVacancyTicklerDemographic = assignNewVacancyTicklerDemographic;
    }

    public String getAssignRejectedVacancyApplicant() {
        return assignRejectedVacancyApplicant;
    }

    public void setAssignRejectedVacancyApplicant(String assignRejectedVacancyApplicant) {
        this.assignRejectedVacancyApplicant = assignRejectedVacancyApplicant;
    }
}
