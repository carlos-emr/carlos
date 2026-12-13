/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.commn.model;

import io.github.carlos_emr.Misc;

import java.io.Serializable;
import java.util.Date;

import io.github.carlos_emr.carlos.phone.PhoneColumn;
import io.github.carlos_emr.carlos.phone.PhoneFieldKind;
import io.github.carlos_emr.carlos.phone.PhoneNumber;
import io.github.carlos_emr.carlos.phone.StoredPhoneNumberConverter;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Temporal;
import jakarta.persistence.TemporalType;

@Entity
public class Facility extends AbstractModel<Integer> implements Serializable {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;
    private String name;
    private String description;
    private String contactName;
    private String contactEmail;
    @jakarta.persistence.Access(jakarta.persistence.AccessType.FIELD)
    @jakarta.persistence.Convert(converter = StoredPhoneNumberConverter.class)
    @jakarta.persistence.Column(name = "contactPhone", length = 255)
    private String contactPhone;
    private boolean hic;
    private boolean disabled;
    private Integer orgId;
    private Integer sectorId;
    private boolean enableHealthNumberRegistry = true;
    private boolean enableDigitalSignatures = false;
    private boolean enableAnonymous = false;

    // OCAN columns remain in DB schema but feature is removed — mapped to satisfy NOT NULL constraints
    @SuppressWarnings("unused")
    private boolean enableOcanForms = false;
    @SuppressWarnings("unused")
    private int ocanServiceOrgNumber = 0;
    private boolean enableGroupNotes = false;
    private boolean enableEncounterTime = false;
    private boolean enableEncounterTransportationTime = false;
    private int rxInteractionWarningLevel = 0;
    private String vacancyWithdrawnTicklerProvider = null;
    private Integer vacancyWithdrawnTicklerDemographic = null;
    private Integer registrationIntake;
    private int displayAllVacancies = 1;
    private String assignNewVacancyTicklerProvider = null;
    private Integer assignNewVacancyTicklerDemographic = null;
    private String assignRejectedVacancyApplicant = null;

    public int getDisplayAllVacancies() {
        return displayAllVacancies;
    }


    public void setDisplayAllVacancies(int displayAllVacancies) {
        this.displayAllVacancies = displayAllVacancies;
    }

    public Integer getRegistrationIntake() {
        return registrationIntake;
    }

    public void setRegistrationIntake(Integer registrationIntake) {
        this.registrationIntake = registrationIntake;
    }

    public boolean isEnablePhoneEncounter() {
        return enablePhoneEncounter;
    }

    public void setEnablePhoneEncounter(boolean enablePhoneEncounter) {
        this.enablePhoneEncounter = enablePhoneEncounter;
    }

    private boolean enablePhoneEncounter = false;

    @Temporal(TemporalType.TIMESTAMP)
    private Date lastUpdated = new Date();


    public boolean isEnableHealthNumberRegistry() {
        return enableHealthNumberRegistry;
    }

    public void setEnableHealthNumberRegistry(boolean enableHealthNumberRegistry) {
        this.enableHealthNumberRegistry = enableHealthNumberRegistry;
    }

    public Facility() {
    }

    public Facility(String name, String description) {
        this.name = name;
        this.description = description;
    }

    private Facility(Facility source) {
        this.id = source.id;
        this.name = source.name;
        this.description = source.description;
        this.contactName = source.contactName;
        this.contactEmail = source.contactEmail;
        this.contactPhone = source.contactPhone;
        this.hic = source.hic;
        this.disabled = source.disabled;
        this.orgId = source.orgId;
        this.sectorId = source.sectorId;
        this.enableHealthNumberRegistry = source.enableHealthNumberRegistry;
        this.enableDigitalSignatures = source.enableDigitalSignatures;
        this.enableAnonymous = source.enableAnonymous;
        this.enableOcanForms = source.enableOcanForms;
        this.ocanServiceOrgNumber = source.ocanServiceOrgNumber;
        this.enableGroupNotes = source.enableGroupNotes;
        this.enableEncounterTime = source.enableEncounterTime;
        this.enableEncounterTransportationTime = source.enableEncounterTransportationTime;
        this.rxInteractionWarningLevel = source.rxInteractionWarningLevel;
        this.vacancyWithdrawnTicklerProvider = source.vacancyWithdrawnTicklerProvider;
        this.vacancyWithdrawnTicklerDemographic = source.vacancyWithdrawnTicklerDemographic;
        this.registrationIntake = source.registrationIntake;
        this.displayAllVacancies = source.displayAllVacancies;
        this.assignNewVacancyTicklerProvider = source.assignNewVacancyTicklerProvider;
        this.assignNewVacancyTicklerDemographic = source.assignNewVacancyTicklerDemographic;
        this.assignRejectedVacancyApplicant = source.assignRejectedVacancyApplicant;
        this.enablePhoneEncounter = source.enablePhoneEncounter;
        this.lastUpdated = copyDate(source.lastUpdated);
    }

    public static Facility copyOf(Facility source) {
        return source == null ? null : new Facility(source);
    }

    private static Date copyDate(Date date) {
        return date == null ? null : new Date(date.getTime());
    }

    @Override
    public Integer getId() {
        return id;
    }

    public void setId(Integer id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public String getNameJs() {
        return Misc.getStringJs(name);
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

    public boolean isDisabled() {
        return disabled;
    }

    public void setDisabled(boolean disabled) {
        this.disabled = disabled;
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

    /** @return the contact phone in its readable form ({@code 604-555-1234 ext. 22}); text that cannot be read as stored */
    public String getContactPhone() {
        return PhoneColumn.shown(contactPhone);
    }

    /**
     * Sets the contact phone from what was typed: a value equal to what the getter shows keeps the
     * stored value; a number is stored in the stored form; text that cannot be read is kept.
     *
     * @param contactPhone the typed value
     */
    public void setContactPhone(String contactPhone) {
        this.contactPhone = PhoneColumn.assign(this.contactPhone, contactPhone, PhoneFieldKind.PHONE);
    }

    /**
     * The contact phone as a number object, for code that needs its parts, dial digits or stored form.
     * Not a bean property: Jackson, EL and {@code BeanUtils} do not see it.
     *
     * @return the number; {@link PhoneNumber#empty()} when none is stored
     */
    public PhoneNumber contactPhoneAsNumber() {
        return PhoneColumn.number(contactPhone);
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

    public boolean isEnableDigitalSignatures() {
        return enableDigitalSignatures;
    }

    public void setEnableDigitalSignatures(boolean enableDigitalSignatures) {
        this.enableDigitalSignatures = enableDigitalSignatures;
    }

    public Date getLastUpdated() {
        return lastUpdated;
    }

    @PreUpdate
    protected void jpaUpdateLastUpdateTime() {
        lastUpdated = new Date();
    }

    public boolean isEnableAnonymous() {
        return enableAnonymous;
    }

    public void setEnableAnonymous(boolean enableAnonymous) {
        this.enableAnonymous = enableAnonymous;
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
