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

import java.util.Date;

import io.github.carlos_emr.carlos.phone.PhoneColumn;
import io.github.carlos_emr.carlos.phone.PhoneFieldKind;
import io.github.carlos_emr.carlos.phone.PhoneNumber;
import io.github.carlos_emr.carlos.phone.StoredPhoneNumberConverter;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Temporal;
import jakarta.persistence.TemporalType;
import jakarta.persistence.Transient;

@Entity
@Table(name = "pharmacyInfo")
public class PharmacyInfo extends AbstractModel<Integer> implements Comparable<PharmacyInfo> {

    public static final Character ACTIVE = '1';
    public static final Character DELETED = '0';
    /** Width of {@code phone1}, {@code phone2} and {@code fax}, varchar(32) since V1.0.59.71. */
    public static final int PHONE_MAX_LENGTH = 32;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "recordID")
    private Integer id;

    private String name;

    private String address;

    private String city;

    private String province;

    private String postalCode;

    @jakarta.persistence.Access(jakarta.persistence.AccessType.FIELD)
    @jakarta.persistence.Convert(converter = StoredPhoneNumberConverter.class)
    @jakarta.persistence.Column(name = "phone1", length = PHONE_MAX_LENGTH)
    private String phone1;

    @jakarta.persistence.Access(jakarta.persistence.AccessType.FIELD)
    @jakarta.persistence.Convert(converter = StoredPhoneNumberConverter.class)
    @jakarta.persistence.Column(name = "phone2", length = PHONE_MAX_LENGTH)
    private String phone2;

    @jakarta.persistence.Access(jakarta.persistence.AccessType.FIELD)
    @jakarta.persistence.Convert(converter = StoredPhoneNumberConverter.class)
    @jakarta.persistence.Column(name = "fax", length = PHONE_MAX_LENGTH)
    private String fax;

    private String email;

    private String serviceLocationIdentifier;

    private String notes;

    @Transient
    private Integer preferredOrder;

    @Transient
	private Date demoAddDate;

    @Temporal(TemporalType.TIMESTAMP)
    private Date addDate;

    private Character status;

    /**
     * Legacy pharmacyInfo.uid: NOT NULL with no database default, and nothing in the application reads it. Without
     * this mapping every insert omitted the column, so a permissive sql_mode silently stored 0 and a strict
     * sql_mode rejected the row (error 1364), which broke Add Pharmacy in the Rx pharmacy manager.
     *
     * <p>Insert-only on purpose ({@code updatable = false}). The edit paths (PharmacyInfoDaoImpl.updatePharmacy,
     * PharmacyInfoConverter, the contact form) merge a freshly built, detached instance whose uid is this default
     * 0. Left updatable, every edit would overwrite a stored uid with 0, which the unmapped column never did.
     */
    @Column(name = "uid", updatable = false)
    private int uid = 0;

    @Transient
    private Boolean persistent;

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

    public String getAddress() {
        return address;
    }

    public void setAddress(String address) {
        this.address = address;
    }

    public String getCity() {
        return city;
    }

    public void setCity(String city) {
        this.city = city;
    }

    public String getProvince() {
        return province;
    }

    public void setProvince(String province) {
        this.province = province;
    }

    public String getPostalCode() {
        return postalCode;
    }

    public void setPostalCode(String postalCode) {
        this.postalCode = postalCode;
    }

    /** @return the first phone in its readable form ({@code 604-555-1234 ext. 22}); text that cannot be read as stored */
    public String getPhone1() {
        return PhoneColumn.shown(phone1);
    }

    /**
     * Sets the first phone from what was typed: a value equal to what the getter shows keeps the
     * stored value; a number is stored in the stored form; text that cannot be read is kept.
     *
     * @param phone1 the typed value
     */
    public void setPhone1(String phone1) {
        this.phone1 = PhoneColumn.assign(this.phone1, phone1, PhoneFieldKind.PHONE);
    }

    /**
     * The first phone as a number object, for code that needs its parts, dial digits or stored form.
     * Not a bean property: Jackson, EL and {@code BeanUtils} do not see it.
     *
     * @return the number; {@link PhoneNumber#empty()} when none is stored
     */
    public PhoneNumber phone1AsNumber() {
        return PhoneColumn.number(phone1);
    }

    /** @return the second phone in its readable form ({@code 604-555-1234 ext. 22}); text that cannot be read as stored */
    public String getPhone2() {
        return PhoneColumn.shown(phone2);
    }

    /**
     * Sets the second phone from what was typed: a value equal to what the getter shows keeps the
     * stored value; a number is stored in the stored form; text that cannot be read is kept.
     *
     * @param phone2 the typed value
     */
    public void setPhone2(String phone2) {
        this.phone2 = PhoneColumn.assign(this.phone2, phone2, PhoneFieldKind.PHONE);
    }

    /**
     * The second phone as a number object, for code that needs its parts, dial digits or stored form.
     * Not a bean property: Jackson, EL and {@code BeanUtils} do not see it.
     *
     * @return the number; {@link PhoneNumber#empty()} when none is stored
     */
    public PhoneNumber phone2AsNumber() {
        return PhoneColumn.number(phone2);
    }

    /** @return the fax in its readable form ({@code 604-555-1234 ext. 22}); text that cannot be read as stored */
    public String getFax() {
        return PhoneColumn.shown(fax);
    }

    /**
     * Sets the fax from what was typed: a value equal to what the getter shows keeps the
     * stored value; a number is stored in the stored form; text that cannot be read is kept.
     *
     * @param fax the typed value
     */
    public void setFax(String fax) {
        this.fax = PhoneColumn.assign(this.fax, fax, PhoneFieldKind.FAX);
    }

    /**
     * The fax as a number object, for code that needs its parts, dial digits or stored form.
     * Not a bean property: Jackson, EL and {@code BeanUtils} do not see it.
     *
     * @return the number; {@link PhoneNumber#empty()} when none is stored
     */
    public PhoneNumber faxAsNumber() {
        return PhoneColumn.number(fax);
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getServiceLocationIdentifier() {
        return serviceLocationIdentifier;
    }

    public void setServiceLocationIdentifier(String serviceLocationIdentifier) {
        this.serviceLocationIdentifier = serviceLocationIdentifier;
    }

    public String getNotes() {
        return notes;
    }

    public void setNotes(String notes) {
        this.notes = notes;
    }

    public Date getAddDate() {
        return addDate;
    }

    public void setAddDate(Date addDate) {
        this.addDate = addDate;
    }

    public Character getStatus() {
        return status;
    }

    public void setStatus(Character status) {
        this.status = status;
    }

    public int getUid() {
        return uid;
    }

    public void setUid(int uid) {
        this.uid = uid;
    }

    /**
     * @return the preferredOrder
     */
    public Integer getPreferredOrder() {
        return preferredOrder;
    }

    /**
     * @param preferredOrder the preferredOrder to set
     */
    public void setPreferredOrder(Integer preferredOrder) {
        this.preferredOrder = preferredOrder;
    }

    public Date getDemoAddDate() {
		return demoAddDate;
	}

	public void setDemoAddDate(Date demoAddDate) {
		this.demoAddDate = demoAddDate;
	}

    @Override
    public int compareTo(PharmacyInfo o) {
        if (o == null) {
            return 1;
        }

        return this.getPreferredOrder().compareTo(o.getPreferredOrder());
    }


    /**
     * Sets the persistent flag.
     *
     * @param persistent the persistent flag to set
     */
    public void setPersistent(Boolean persistent) {
        this.persistent = persistent;
    }


}
