/**
 * Copyright (c) 2013-2015. Department of Computer Science, University of Victoria. All Rights Reserved.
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
 * This software was written for the
 * Department of Computer Science
 * LeadLab
 * University of Victoria
 * Victoria, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.webserv.rest.to.model;

import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlRootElement;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlTransient;
import jakarta.xml.bind.annotation.XmlType;
import java.io.Serializable;
import java.util.Date;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;

@XmlAccessorType(XmlAccessType.FIELD)
// Preserve the legacy XSD sequence when JAXB binds presence-aware properties through their setters.
@XmlType(propOrder = {
        "drugId", "rowVersion", "brandName", "genericName", "customName", "atc", "regionalIdentifier",
        "demographicNo", "providerNo", "takeMin", "takeMax", "rxDate", "endDate", "writtenDate", "frequency",
        "duration", "durationText", "durationUnit", "route", "form", "method", "prn", "repeats", "quantity", "instructions",
        "additionalInstructions", "archived", "archivedReason", "archivedDate", "strength", "strengthUnit",
        "externalProvider", "longTerm", "noSubstitutions", "dispenseIntervalNumber", "refillDuration",
        "refillQuantity", "medicationDetails"
})
@XmlRootElement(name = "drug")
public class DrugTo1 implements Serializable {

    private static final long serialVersionUID = 1L;

    private Integer drugId;
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    private Long rowVersion;
    public Long getRowVersion() { return rowVersion; }
    public void setRowVersion(Long rowVersion) { this.rowVersion = rowVersion; }


    private String brandName;

    private String genericName;

    private String customName;

    private String atc;

    // DIN number in Canada.
    private String regionalIdentifier;

    private Integer demographicNo;

    private String providerNo;

    @XmlTransient
    private float takeMin;

    @XmlTransient
    private float takeMax;

    private Date rxDate;

    private Date endDate;

    private Date writtenDate;

    private String frequency;

    private Integer duration;

    /** Exact parsed course when the legacy integer duration cannot represent it. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private String durationText;

    private String durationUnit;

    private String route;

    private String form;

    private String method;

    private Boolean prn;

    @XmlTransient
    private Integer repeats;
    @XmlTransient
    private Boolean repeatsSubmitted = false;

    @XmlTransient
    private Integer quantity;
    // Older Java-serialized DTOs have no presence flags and retain their complete-replacement semantics.
    @XmlTransient
    private Boolean quantitySubmitted = false;
    @XmlTransient
    private Boolean minimumSubmitted = false;
    @XmlTransient
    private Boolean maximumSubmitted = false;

    private String instructions;

    private String additionalInstructions;

    private Boolean archived;

    private String archivedReason;

    @JsonFormat(shape = JsonFormat.Shape.NUMBER)
    private Date archivedDate;

    private Float strength;

    private String strengthUnit;

    private String externalProvider;

    private Boolean longTerm;

    private Boolean noSubstitutions;

    private String dispenseIntervalNumber = null;
    private Integer refillDuration = null;
    private Integer refillQuantity = null;
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    private MedicationDetails medicationDetails;

    public MedicationDetails getMedicationDetails() { return medicationDetails; }
    public void setMedicationDetails(MedicationDetails medicationDetails) { this.medicationDetails = medicationDetails; }


    public String getAdditionalInstructions() {
        return additionalInstructions;
    }

    public void setAdditionalInstructions(String additionalInstructions) {
        this.additionalInstructions = additionalInstructions;
    }

    public Boolean getNoSubstitutions() {
        return noSubstitutions;
    }

    public void setNoSubstitutions(Boolean noSubstitutions) {
        this.noSubstitutions = noSubstitutions;
    }

    public Boolean getLongTerm() {
        return longTerm;
    }

    public void setLongTerm(Boolean longTerm) {
        this.longTerm = longTerm;
    }

    public String getExternalProvider() {
        return externalProvider;
    }

    public void setExternalProvider(String externalProvider) {
        this.externalProvider = externalProvider;
    }

    public Integer getDrugId() {
        return drugId;
    }

    public void setDrugId(Integer drugId) {
        this.drugId = drugId;
    }

    public String getBrandName() {
        return brandName;
    }

    public void setBrandName(String brandName) {
        this.brandName = brandName;
    }

    public String getGenericName() {
        return genericName;
    }

    public void setGenericName(String genericName) {
        this.genericName = genericName;
    }

    public String getAtc() {
        return atc;
    }

    public void setAtc(String atc) {
        this.atc = atc;
    }

    public String getRegionalIdentifier() {
        return regionalIdentifier;
    }

    public void setRegionalIdentifier(String regionalIdentifier) {
        this.regionalIdentifier = regionalIdentifier;
    }

    public Integer getDemographicNo() {
        return demographicNo;
    }

    public void setDemographicNo(Integer demographicNo) {
        this.demographicNo = demographicNo;
    }

    public String getProviderNo() {
        return providerNo;
    }

    public void setProviderNo(String providerNo) {
        this.providerNo = providerNo;
    }

    private boolean exposesNativeDoseBounds() {
        return medicationDetails != null && medicationDetails.getCdsCurrentness() == null;
    }

    @XmlElement
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public Float getTakeMin() {
        return exposesNativeDoseBounds() && !hasSubmittedTakeMin() ? null : takeMin;
    }

    /** @return true when the minimum dose member was supplied or the DTO predates presence tracking */
    public boolean hasSubmittedTakeMin() {
        return !Boolean.FALSE.equals(minimumSubmitted);
    }

    public void setTakeMin(Float takeMin) {
        this.takeMin = takeMin == null ? 0f : takeMin;
        minimumSubmitted = takeMin != null;
    }

    @XmlElement
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public Float getTakeMax() {
        return exposesNativeDoseBounds() && !hasSubmittedTakeMax() ? null : takeMax;
    }

    /** @return true when the maximum dose member was supplied or the DTO predates presence tracking */
    public boolean hasSubmittedTakeMax() {
        return !Boolean.FALSE.equals(maximumSubmitted);
    }

    public void setTakeMax(Float takeMax) {
        this.takeMax = takeMax == null ? 0f : takeMax;
        maximumSubmitted = takeMax != null;
    }

    public Date getRxDate() {
        return rxDate;
    }

    public void setRxDate(Date rxDate) {
        this.rxDate = rxDate;
    }

    public Date getEndDate() {
        return endDate;
    }

    public void setEndDate(Date endDate) {
        this.endDate = endDate;
    }

    public String getFrequency() {
        return frequency;
    }

    public void setFrequency(String frequency) {
        this.frequency = frequency;
    }

    public Integer getDuration() {
        return duration;
    }

    public void setDuration(Integer duration) {
        this.duration = duration;
    }

    public String getRoute() {
        return route;
    }

    public void setRoute(String route) {
        this.route = route;
    }

    public String getForm() {
        return form;
    }

    public void setForm(String form) {
        this.form = form;
    }

    public String getMethod() {
        return method;
    }

    public void setMethod(String method) {
        this.method = method;
    }

    public Boolean isPrn() {
        return prn;
    }

    public void setPrn(Boolean prn) {
        this.prn = prn;
    }

    public String getDurationText() {
        return durationText;
    }

    public void setDurationText(String durationText) {
        this.durationText = durationText;
    }

    public String getDurationUnit() {
        return durationUnit;
    }

    public void setDurationUnit(String durationUnit) {
        this.durationUnit = durationUnit;
    }

    @XmlElement
    public Integer getRepeats() {
        return repeats;
    }

    public void setRepeats(Integer repeats) {
        this.repeats = repeats;
        repeatsSubmitted = true;
    }

    /** Whether the refill count was present on this REST request. */
    public boolean hasSubmittedRepeats() {
        return !Boolean.FALSE.equals(repeatsSubmitted);
    }

    public String getInstructions() {
        return instructions;
    }

    public void setInstructions(String instructions) {
        this.instructions = instructions;
    }

    public Boolean isArchived() {
        return archived;
    }

    public void setArchived(Boolean archived) {
        this.archived = archived;
    }

    public String getArchivedReason() {
        return archivedReason;
    }

    public void setArchivedReason(String archivedReason) {
        this.archivedReason = archivedReason;
    }

    public Date getArchivedDate() {
        return archivedDate;
    }

    public void setArchivedDate(Date archivedDate) {
        this.archivedDate = archivedDate;
    }

    public Float getStrength() {
        return strength;
    }

    public void setStrength(Float strength) {
        this.strength = strength;
    }

    public String getStrengthUnit() {
        return strengthUnit;
    }

    public void setStrengthUnit(String strengthUnit) {
        this.strengthUnit = strengthUnit;
    }

    @XmlElement
    public Integer getQuantity() {
        return quantity;
    }

    public void setQuantity(Integer quantity) {
        this.quantity = quantity;
        quantitySubmitted = true;
    }

    /** @return true when the dispense quantity member was supplied or the DTO predates presence tracking */
    public boolean hasSubmittedQuantity() {
        return !Boolean.FALSE.equals(quantitySubmitted);
    }

    public Date getWrittenDate() {
        return writtenDate;
    }

    public void setWrittenDate(Date writtenDate) {
        this.writtenDate = writtenDate;
    }

    public String getCustomName() {
        return customName;
    }

    public void setCustomName(String customName) {
        this.customName = customName;
    }

    public String getDispenseIntervalNumber() {
        return dispenseIntervalNumber;
    }

    public void setDispenseIntervalNumber(String dispenseIntervalNumber) {
        this.dispenseIntervalNumber = dispenseIntervalNumber;
    }

    public Integer getRefillDuration() {
        return refillDuration;
    }

    public void setRefillDuration(Integer refillDuration) {
        this.refillDuration = refillDuration;
    }

    public Integer getRefillQuantity() {
        return refillQuantity;
    }

    public void setRefillQuantity(Integer refillQuantity) {
        this.refillQuantity = refillQuantity;
    }
}
