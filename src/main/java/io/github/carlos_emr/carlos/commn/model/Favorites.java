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
 */
package io.github.carlos_emr.carlos.commn.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * A second mapping of the {@code favorites} table, kept for the callers that read and copy a provider's favourites
 * with the table's own column names ({@code CopyFavoritesController}, {@code FavoritesDao}). {@link Favorite} is the
 * mapping the Rx favourite editor writes through; the two describe the same row.
 *
 * <p>Every {@code NOT NULL} column that has no database default has to be mapped here, because an insert through
 * this entity cannot name a column it does not know. {@code dispenseInternal} is one: without the mapping the
 * column was omitted from the insert, so a permissive {@code sql_mode} silently stored 0 (losing the source
 * favourite's flag when a favourite was copied) and a strict {@code sql_mode} rejected the row with error 1364
 * (issue #3151).
 */
@Entity
@Table(name = "favorites")
public class Favorites extends AbstractModel<Integer> {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "favoriteid")
    private Integer id;

    @Column(name = "provider_no")
    private String providerNo;

    @Column(name = "favoritename", length = 50, nullable = false)
    private String favoriteName;

    @Column(name = "BN", length = 255)
    private String bn;

    @Column(name = "GCN_SEQNO")
    private double gcnSeqNo;

    @Column(length = 120)
    private String customName;

    @Column(name = "takemin")
    private Double takeMin = 0d;

    @Column(name = "takemax")
    private Double takeMax = 0d;

    @Column(name = "freqcode", length = 120)
    private String freqCode;

    @Column(length = 1024)
    private String duration;

    @Column(name = "durunit")
    private String durationUnit;

    @Column(length = 1024)
    private String quantity;

    @Column(name = "`repeat`")
    private Integer repeat = 0;

    @Column(name = "nosubs")
    private boolean noSubs;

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

    public String getFavoriteName() {
        return favoriteName;
    }

    public void setFavoriteName(String favoriteName) {
        this.favoriteName = favoriteName;
    }

    public String getBn() {
        return bn;
    }

    public void setBn(String bn) {
        this.bn = bn;
    }

    public double getGcnSeqNo() {
        return gcnSeqNo;
    }

    public void setGcnSeqNo(double gcnSeqNo) {
        this.gcnSeqNo = gcnSeqNo;
    }

    public String getCustomName() {
        return customName;
    }

    public void setCustomName(String customName) {
        this.customName = customName;
    }

    public double getTakeMin() {
        return takeMin == null ? 0d : takeMin;
    }

    public void setTakeMin(double takeMin) {
        this.takeMin = takeMin;
    }

    public double getTakeMax() {
        return takeMax == null ? 0d : takeMax;
    }

    public void setTakeMax(double takeMax) {
        this.takeMax = takeMax;
    }

    public String getFreqCode() {
        return freqCode;
    }

    public void setFreqCode(String freqCode) {
        this.freqCode = freqCode;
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

    public void setRepeat(int repeat) {
        this.repeat = repeat;
    }

    public boolean isNoSubs() {
        return noSubs;
    }

    public void setNoSubs(boolean noSubs) {
        this.noSubs = noSubs;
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

    public String getMedicationComponents() {
        return medicationComponents;
    }

    public void setMedicationComponents(String medicationComponents) {
        this.medicationComponents = medicationComponents;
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
