/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */


package io.github.carlos_emr.carlos.commn.model;

import io.github.carlos_emr.carlos.commn.model.converter.LegacyCharZeroOneBooleanConverter;
import io.github.carlos_emr.carlos.phone.PhoneColumn;
import io.github.carlos_emr.carlos.phone.PhoneFields;
import io.github.carlos_emr.carlos.phone.PhoneNumber;
import java.io.Serializable;
import java.util.Date;
import java.util.Objects;

import com.fasterxml.jackson.annotation.JsonFormat;

import org.hibernate.annotations.Generated;
import org.hibernate.generator.EventType;

import jakarta.persistence.Access;
import jakarta.persistence.AccessType;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Temporal;
import jakarta.persistence.TemporalType;
import jakarta.persistence.Transient;

@Entity
@org.hibernate.annotations.DynamicUpdate // Keep legacy fallback values out of unrelated writes.
@Table(name = "demographicExt")
public class DemographicExt extends AbstractModel<Integer> implements Serializable {

    @Transient
    private int hashCode = Integer.MIN_VALUE; // primary key
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id; // fields
    @Column(name = "demographic_no")
    private Integer demographicNo;
    @Column(name = "provider_no")
    private String providerNo;
    @Column(name = "key_val")
    @Access(AccessType.FIELD)
    private String key;
    @Access(AccessType.FIELD)
    private String value;
    @Column(name = "date_time")
    @Temporal(TemporalType.TIMESTAMP)
    @JsonFormat(shape = JsonFormat.Shape.NUMBER)
    private java.util.Date dateCreated;
    @Column(name = "hidden", length = 1)
    @Convert(converter = LegacyCharZeroOneBooleanConverter.class)
    private Boolean hidden = Boolean.FALSE;

    // Read the actual token after each write, including repeated edits before the next archive.
    @Generated(event = {EventType.INSERT, EventType.UPDATE})
    @Column(name = "hidden", length = 1, insertable = false, updatable = false)
    private String recordedHidden = "0";

    String hiddenForArchive() {
        var converter = new LegacyCharZeroOneBooleanConverter();
        return Boolean.TRUE.equals(converter.convertToEntityAttribute(recordedHidden)) == isHidden()
                ? recordedHidden : converter.convertToDatabaseColumn(hidden);
    }

    public enum DemographicProperty {
        PHU, EmploymentStatus, HasPrimaryCarePhysician,
        informedConsent, privacyConsent, usSigned, fNationCom, statusNum, area, ethnicity, fNationFamilyPosition, fNationFamilyNumber,
        cytolNum, wPhoneExt, hPhoneExt, demo_cell, phoneComment
    }

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "demographic_no", insertable = false, updatable = false)
    @com.fasterxml.jackson.annotation.JsonIgnore
    private Demographic demographic;

    @PrePersist
    @PreUpdate
    protected void prePersist() {
        this.dateCreated = new Date();
    }

    // constructors
    public DemographicExt() {
        assign(null, null);
    }

    /**
     * Constructor for primary key
     */
    public DemographicExt(Integer id) {
        this();
        this.setId(id);
    }

    /**
     * Constructor for primary key
     */
    public DemographicExt(String providerNo, Integer demographicNo, String key, String value) {
        this.providerNo = providerNo;
        this.demographicNo = demographicNo;
        assign(key, value);
    }

    /**
     * Constructor for primary key
     */
    public DemographicExt(Integer id, String providerNo, Integer demographicNo, String key, String value) {
        this.id = id;
        this.providerNo = providerNo;
        this.demographicNo = demographicNo;
        assign(key, value);
    }

    /**
     * Constructor for primary key
     */
    public DemographicExt(String strId, String providerNo, Integer demographicNo, String key, String value) {
        try {
            this.id = Integer.parseInt(strId);
        } catch (NumberFormatException e) {
            this.id = null;
        }
        this.providerNo = providerNo;
        this.demographicNo = demographicNo;
        assign(key, value);
    }

    /**
     * Return the unique identifier of this class
     * <p>
     * generator-class="native"
     * column="id"
     */
    public Integer getId() {
        return id;
    }

    /**
     * Set the unique identifier of this class
     *
     * @param id the new ID
     */
    public void setId(Integer id) {
        this.id = id;
        this.hashCode = Integer.MIN_VALUE;
    }

    /**
     * Return the value associated with the column: demographic_no
     */
    public Integer getDemographicNo() {
        return demographicNo;
    }

    /**
     * Set the value related to the column: demographic_no
     *
     * @param demographicNo the demographic_no value
     */
    public void setDemographicNo(Integer demographicNo) {
        this.demographicNo = demographicNo;
    }

    /**
     * Return the value associated with the column: provider_no
     */
    public String getProviderNo() {
        return providerNo;
    }

    /**
     * Set the value related to the column: provider_no
     *
     * @param providerNo the provider_no value
     */
    public void setProviderNo(String providerNo) {
        this.providerNo = providerNo;
    }

    /**
     * Return the value associated with the column: key_val
     */
    public String getKey() {
        return key;
    }

    /**
     * Set the value related to the column: key_val
     *
     * @param key the key_val value
     */
    public void setKey(String key) {
        assign(key, value);
    }

    /**
     * Return the value associated with the column: value
     */
    public String getValue() {
        return PhoneColumn.shownKeyValue("demographicExt", key, value);
    }

    /**
     * Set the value related to the column: value
     *
     * @param value the value value
     */
    public void setValue(String value) {
        assign(key, value);
    }

    /** The number under this key, or empty for extensions, settings and free text. */
    public PhoneNumber valueAsNumber() {
        return PhoneColumn.numberForKey("demographicExt", key, value);
    }

    /** The physical value for an original or history row; never a JavaBean/JSON property. */
    public String storedValue() {
        return value;
    }

    /** Preserve an unchanged physical value on a detached replacement, even for legacy data. */
    public void keepStoredValue(DemographicExt previous) {
        if (!Objects.equals(id, previous.id) || !Objects.equals(demographicNo, previous.demographicNo)
                || !Objects.equals(key, previous.key)) throw new IllegalArgumentException("Different chart property");
        value = previous.value;
    }

    private void assign(String key, String typed) {
        String current = Objects.equals(this.key, key) ? this.value : null;
        this.key = key;
        // An explicit clear of an existing contact extra must leave a string for legacy readers.
        if (typed == null && current != null && PhoneFields.isContactKey("demographicExt", key)) {
            this.value = "";
        } else {
            this.value = PhoneColumn.assignKeyValue("demographicExt", key, current, typed);
        }
    }

    /**
     * Return the value associated with the column: date_time
     */
    public java.util.Date getDateCreated() {
        return dateCreated;
    }

    /**
     * Set the value related to the column: date_time
     *
     * @param dateCreated the date_time value
     */
    public void setDateCreated(java.util.Date dateCreated) {
        this.dateCreated = dateCreated;
    }

    /**
     * Return the value associated with the column: hidden
     */
    public boolean isHidden() {
        return Boolean.TRUE.equals(hidden);
    }

    /**
     * Set the value related to the column: hidden
     *
     * @param hidden the hidden value
     */
    public void setHidden(boolean hidden) {
        this.hidden = hidden;
    }

    public boolean equals(Object obj) {
        if (null == obj) return false;
        if (!(obj instanceof DemographicExt)) return false;
        else {
            DemographicExt demographicExt = (DemographicExt) obj;
            if (null == this.getId() || null == demographicExt.getId()) return false;
            else return (this.getId().equals(demographicExt.getId()));
        }
    }

    public int hashCode() {
        if (Integer.MIN_VALUE == this.hashCode) {
            if (null == this.getId()) return super.hashCode();
            else {
                String hashStr = this.getClass().getName() + ":" + this.getId().hashCode();
                this.hashCode = hashStr.hashCode();
            }
        }
        return this.hashCode;
    }

    public Demographic getDemographic() {
        return demographic;
    }

    public void setDemographic(Demographic demographic) {
        this.demographic = demographic;
    }

    public String toString() {
        return super.toString();
    }
}
