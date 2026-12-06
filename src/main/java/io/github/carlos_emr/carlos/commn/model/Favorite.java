/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */


package io.github.carlos_emr.carlos.commn.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "favorites")
public class Favorite extends AbstractModel<Integer> {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "favoriteid")
    private Integer id;

    @Column(name = "provider_no")
    private String providerNo;

    @Column(name = "favoritename", length = 50, nullable = false)
    private String name;

    @Column(name = "BN", length = 255)
    private String bn;

    @Column(name = "GCN_SEQNO")
    private String gcnSeqno = "0";

    @Column(length = 120)
    private String customName;

    @Column(name = "takemin")
    private Float takeMin = 0f;

    @Column(name = "takemax")
    private Float takeMax = 0f;

    @Column(name = "freqcode", length = 120)
    private String frequencyCode;

    @Column(length = 1024)
    private String duration;

    @Column(name = "durunit")
    private String durationUnit;

    @Column(length = 1024)
    private String quantity;

    @Column(name = "`repeat`")
    private Integer repeat = 0;

    private boolean nosubs;

    private boolean prn;

    @Column(columnDefinition = "MEDIUMTEXT")
    private String special = "";

    @Column(name = "GN")
    private String gn;

    @Column(name = "ATC")
    private String atc;

    @Column(name = "regional_identifier")
    private String regionalIdentifier;

    @Column(length = 50)
    private String unit;

    @Column(length = 50)
    private String method;

    @Column(length = 120)
    private String route;

    @Column(name = "drug_form", length = 120)
    private String drugForm;

    @Column(columnDefinition = "MEDIUMTEXT")
    private String dosage;

    @Column(name = "medication_components", columnDefinition = "MEDIUMTEXT")
    private String medicationComponents;

    @jakarta.persistence.Transient
    private boolean exactMedicationDetails;
    @jakarta.persistence.Transient
    private boolean recordedComponentsKnown;

    public void markRecordedComponentsKnown() { recordedComponentsKnown = true; }
    public boolean hasKnownComponents() { return recordedComponentsKnown || exactMedicationDetails; }

    /**
     * Returns the JSON-encoded medication component list stored for this favorite, if any.
     *
     * @return String JSON-encoded medication components, or {@code null} when not recorded
     */
    public String getMedicationComponents() { return medicationComponents; }

    /**
     * Sets the JSON-encoded medication component list for this favorite.
     *
     * @param medicationComponents String JSON-encoded medication components, or {@code null} when absent or cleared
     */
    public void setMedicationComponents(String medicationComponents) { this.medicationComponents = medicationComponents; }

    /**
     * Indicates whether this favorite was populated from an explicit opt-in {@code medicationDetails} payload.
     *
     * @return boolean {@code true} when {@code medicationComponents} reflects an explicit opt-in state (including cleared {@code null})
     */
    public boolean isExactMedicationDetails() { return exactMedicationDetails; }

    /**
     * Marks whether this favorite was populated from an explicit opt-in {@code medicationDetails} payload.
     *
     * @param exactMedicationDetails boolean {@code true} when {@code medicationComponents} should be matched strictly during deduplication
     */
    public void setExactMedicationDetails(boolean exactMedicationDetails) { this.exactMedicationDetails = exactMedicationDetails; }


    @Column(name = "custom_instructions")
    private Boolean customInstructions = false;

    @Column(length = 50)
    private String unitName;

    private boolean dispenseInternal = false;

    public Integer getId() {
        return id;
    }

    public void setId(Integer id) {
        this.id = id;
    }

    public String getProviderNo() {
        return providerNo;
    }

    public void setProviderNo(String providerNo) {
        this.providerNo = providerNo;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getBn() {
        return bn;
    }

    public void setBn(String bn) {
        this.bn = bn;
    }

	public String getGcnSeqno() {
        return gcnSeqno;
    }

	public void setGcnSeqno(String gcnSeqno) {
        this.gcnSeqno = gcnSeqno;
    }

    public String getCustomName() {
        return customName;
    }

    public void setCustomName(String customName) {
        this.customName = customName;
    }

    public float getTakeMin() {
        return takeMin == null ? 0f : takeMin;
    }

    /** The stored bound for matching a copy, including SQL NULL. */
    public Float recordedTakeMin() { return takeMin; }

    /** The stored bound for matching a copy, including SQL NULL. */
    public Float recordedTakeMax() { return takeMax; }

    /** Creates a distinct copy of an owned favourite, preserving the exact nullable legacy fields. */
    public Favorite copyWithName(String newName) {
        Favorite copy = new Favorite();
        org.springframework.beans.BeanUtils.copyProperties(this, copy, "id", "name", "takeMin", "takeMax",
                "repeat", "recordedRepeat", "customInstructions");
        copy.name = newName;
        copy.takeMin = takeMin;
        copy.takeMax = takeMax;
        copy.repeat = repeat;
        copy.customInstructions = customInstructions;
        copy.exactMedicationDetails = true;
        return copy;
    }

    public void setTakeMin(float takeMin) {
        this.takeMin = takeMin;
    }

    public float getTakeMax() {
        return takeMax == null ? 0f : takeMax;
    }

    public void setTakeMax(float takeMax) {
        this.takeMax = takeMax;
    }

    public String getFrequencyCode() {
        return frequencyCode;
    }

    public void setFrequencyCode(String frequencyCode) {
        this.frequencyCode = frequencyCode;
    }

    public String getDuration() {
        return duration;
    }

    public void setDuration(String duration) {
        this.duration = duration;
    }

    public String getDurationUnit() {
        return durationUnit;
    }

    public void setDurationUnit(String durationUnit) {
        this.durationUnit = durationUnit;
    }

    public String getQuantity() {
        return quantity;
    }

    public void setQuantity(String quantity) {
        this.quantity = quantity;
    }

    public int getRepeat() {
        return repeat == null ? 0 : repeat;
    }

    /** Exact refill count, including an unrecorded legacy value. */
    public Integer getRecordedRepeat() {
        return repeat;
    }

    public void setRecordedRepeat(Integer repeat) {
        this.repeat = repeat;
    }

    public void setRepeat(int repeat) {
        this.repeat = repeat;
    }

    public boolean isNosubs() {
        return nosubs;
    }

    public void setNosubs(boolean nosubs) {
        this.nosubs = nosubs;
    }

    public boolean isPrn() {
        return prn;
    }

    public void setPrn(boolean prn) {
        this.prn = prn;
    }

    public String getSpecial() {
        return special;
    }

    public void setSpecial(String special) {
        this.special = java.util.Objects.toString(special, "");
    }

    public String getGn() {
        return gn;
    }

    public void setGn(String gn) {
        this.gn = gn;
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

    public String getUnit() {
        return unit;
    }

    public void setUnit(String unit) {
        this.unit = unit;
    }

    public String getMethod() {
        return method;
    }

    public void setMethod(String method) {
        this.method = method;
    }

    public String getRoute() {
        return route;
    }

    public void setRoute(String route) {
        this.route = route;
    }

    public String getDrugForm() {
        return drugForm;
    }

    public void setDrugForm(String drugForm) {
        this.drugForm = drugForm;
    }

    public String getDosage() {
        return dosage;
    }

    public void setDosage(String dosage) {
        this.dosage = dosage;
    }

    public boolean isCustomInstructions() {
        return Boolean.TRUE.equals(customInstructions);
    }

    public void setCustomInstructions(boolean customInstructions) {
        this.customInstructions = customInstructions;
    }

    public String getUnitName() {
        return unitName;
    }

    public void setUnitName(String unitName) {
        this.unitName = unitName;
    }

    public boolean isDispenseInternal() {
        return dispenseInternal;
    }

    public void setDispenseInternal(boolean dispenseInternal) {
        this.dispenseInternal = dispenseInternal;
    }


}
