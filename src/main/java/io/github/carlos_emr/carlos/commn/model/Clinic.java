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

import java.io.Serializable;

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
import jakarta.persistence.Transient;

import io.github.carlos_emr.carlos.integration.fhir.interfaces.ContactInterface;
import io.github.carlos_emr.carlos.integration.fhir.resources.constants.ContactRelationship;
import io.github.carlos_emr.carlos.integration.fhir.resources.constants.ContactType;

/**
 * @author Jay Gallagher
 */
@Entity
@Table(name = "clinic")
public class Clinic extends AbstractModel<Integer> implements Serializable, ContactInterface {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "clinic_no")
    private Integer id;
    @Column(name = "clinic_name")
    private String clinicName;
    @Column(name = "clinic_address")
    private String clinicAddress;
    @Column(name = "clinic_city")
    private String clinicCity;
    @Column(name = "clinic_postal")
    private String clinicPostal;
    @jakarta.persistence.Access(jakarta.persistence.AccessType.FIELD)
    @jakarta.persistence.Convert(converter = StoredPhoneNumberConverter.class)
    @jakarta.persistence.Column(name = "clinic_phone", length = 50)
    private String clinicPhone;
    @jakarta.persistence.Access(jakarta.persistence.AccessType.FIELD)
    @jakarta.persistence.Convert(converter = StoredPhoneNumberConverter.class)
    @jakarta.persistence.Column(name = "clinic_fax", length = 32)
    private String clinicFax;
    @Column(name = "clinic_location_code")
    private String clinicLocationCode;
    private String status;
    @Column(name = "clinic_province")
    private String clinicProvince;
    @Column(name = "clinic_delim_phone")
    @jakarta.persistence.Access(jakarta.persistence.AccessType.FIELD)
    private String clinicDelimPhone;
    @Column(name = "clinic_delim_fax")
    @jakarta.persistence.Access(jakarta.persistence.AccessType.FIELD)
    private String clinicDelimFax;

    @Transient
    private ContactRelationship contactRelationship;

    @Transient
    private ContactType contactType;

    public Integer getId() {
        return this.id;
    }

    public void setId(Integer id) {
        this.id = id;
    }

    /**
     * Creates a new instance of UserProperty
     */
    public Clinic() {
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

    /** @return the clinic phone in its readable form ({@code 604-555-1234 ext. 22}); text that cannot be read as stored */
    public String getClinicPhone() {
        return PhoneColumn.shown(clinicPhone);
    }

    /**
     * Sets the clinic phone from what was typed: a value equal to what the getter shows keeps the
     * stored value; a number is stored in the stored form; text that cannot be read is kept.
     *
     * @param clinicPhone the typed value
     */
    public void setClinicPhone(String clinicPhone) {
        this.clinicPhone = PhoneColumn.assign(this.clinicPhone, clinicPhone, PhoneFieldKind.PHONE);
    }

    /**
     * The clinic phone as a number object, for code that needs its parts, dial digits or stored form.
     * Not a bean property: Jackson, EL and {@code BeanUtils} do not see it.
     *
     * @return the number; {@link PhoneNumber#empty()} when none is stored
     */
    public PhoneNumber clinicPhoneAsNumber() {
        return PhoneColumn.number(clinicPhone);
    }

    /** @return the clinic fax in its readable form ({@code 604-555-1234 ext. 22}); text that cannot be read as stored */
    public String getClinicFax() {
        return PhoneColumn.shown(clinicFax);
    }

    /**
     * Sets the clinic fax from what was typed: a value equal to what the getter shows keeps the
     * stored value; a number is stored in the stored form; text that cannot be read is kept.
     *
     * @param clinicFax the typed value
     */
    public void setClinicFax(String clinicFax) {
        this.clinicFax = PhoneColumn.assign(this.clinicFax, clinicFax, PhoneFieldKind.FAX);
    }

    /**
     * The clinic fax as a number object, for code that needs its parts, dial digits or stored form.
     * Not a bean property: Jackson, EL and {@code BeanUtils} do not see it.
     *
     * @return the number; {@link PhoneNumber#empty()} when none is stored
     */
    public PhoneNumber clinicFaxAsNumber() {
        return PhoneColumn.number(clinicFax);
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
        return shownList(clinicDelimPhone);
    }

    public void setClinicDelimPhone(String clinicDelimPhone) {
        this.clinicDelimPhone = assignList(this.clinicDelimPhone, clinicDelimPhone, PhoneFieldKind.PHONE);
    }

    public String getClinicDelimFax() {
        return shownList(clinicDelimFax);
    }

    public void setClinicDelimFax(String clinicDelimFax) {
        this.clinicDelimFax = assignList(this.clinicDelimFax, clinicDelimFax, PhoneFieldKind.FAX);
    }

    /** Native slot text for comparison and the one physical-column original on a clinic form save. */
    public String storedClinicDelimPhone() { return clinicDelimPhone; }
    public String storedClinicDelimFax() { return clinicDelimFax; }

    private static String shownList(String stored) {
        if (stored == null) {
            return null;
        }
        String[] entries = stored.split("\\|", -1);
        for (int i = 0; i < entries.length; i++) {
            entries[i] = PhoneColumn.shown(entries[i]);
        }
        return String.join("|", entries);
    }

    private static String assignList(String current, String typed, PhoneFieldKind kind) {
        if (typed == null) {
            return null;
        }
        String[] previous = current == null ? new String[0] : current.split("\\|", -1);
        String[] entries = typed.split("\\|", -1);
        for (int i = 0; i < entries.length; i++) {
            entries[i] = PhoneColumn.assign(i < previous.length ? previous[i] : null, entries[i], kind);
        }
        return String.join("|", entries);
    }

    @Override
    public void setContactRelationship(ContactRelationship contactRelationship) {
        this.contactRelationship = contactRelationship;
    }

    @Override
    public ContactRelationship getContactRelationship() {
        return this.contactRelationship;
    }

    @Override
    public void setContactType(ContactType contactType) {
        this.contactType = contactType;
    }

    @Override
    public ContactType getContactType() {
        return this.contactType;
    }

    @Override
    public void setLocationCode(String locationCode) {
        setClinicLocationCode(locationCode);
    }

    @Override
    public String getLocationCode() {
        return getClinicLocationCode();
    }

    @Override
    public void setFirstName(String firstName) {
        // unused
    }

    @Override
    public String getFirstName() {
        return null;
    }

    @Override
    public void setLastName(String lastName) {
        // unused
    }

    @Override
    public String getLastName() {
        return null;
    }

    @Override
    public void setOrganizationName(String organizationName) {
        setClinicName(organizationName);
    }

    @Override
    public String getOrganizationName() {
        return getClinicName();
    }

    @Override
    public void setAddress(String address) {
        setClinicAddress(address);
    }

    @Override
    public String getAddress() {
        return getClinicAddress();
    }

    @Override
    public void setAddress2(String address2) {
        // unused
    }

    @Override
    public String getAddress2() {
        return null;
    }

    @Override
    public void setCity(String city) {
        this.setClinicCity(city);

    }

    @Override
    public String getCity() {
        return this.getClinicCity();
    }

    @Override
    public void setProvince(String province) {
        this.setClinicProvince(province);
    }

    @Override
    public String getProvince() {
        return this.getClinicProvince();
    }

    @Override
    public void setPostal(String postal) {
        this.setClinicPostal(postal);
    }

    @Override
    public String getPostal() {
        return this.getClinicPostal();
    }

    @Override
    public void setFax(String fax) {
        this.setClinicFax(fax);
    }

    @Override
    public String getFax() {
        return this.getClinicFax();
    }

    @Override
    public void setWorkPhone(String workphone) {
        this.setClinicPhone(workphone);
    }

    @Override
    public String getWorkPhone() {
        return this.getClinicPhone();
    }

    @Override
    public void setProviderCpso(String providerCPSO) {
        // unused
    }

    @Override
    public String getProviderCpso() {
        return null;
    }

    @Override
    public void setPhone(String phone) {
        this.setClinicPhone(phone);
    }

    @Override
    public String getPhone() {
        return this.getClinicPhone();
    }

    public String toString() {
        return super.toString();
    }

    /**
     * Returns a detached copy of {@code source} copying raw backing fields directly (without
     * re-normalizing phone/fax fields), or {@code null} when {@code source} is {@code null}.
     *
     * @param source Clinic entity to copy, may be {@code null}
     * @return Clinic detached copy, or {@code null}
     */
    public static Clinic copyOf(Clinic source) {
        if (source == null) {
            return null;
        }
        Clinic copy = new Clinic();
        copy.id = source.id;
        copy.clinicName = source.clinicName;
        copy.clinicAddress = source.clinicAddress;
        copy.clinicCity = source.clinicCity;
        copy.clinicPostal = source.clinicPostal;
        copy.clinicPhone = source.clinicPhone;
        copy.clinicFax = source.clinicFax;
        copy.clinicLocationCode = source.clinicLocationCode;
        copy.status = source.status;
        copy.clinicProvince = source.clinicProvince;
        copy.clinicDelimPhone = source.clinicDelimPhone;
        copy.clinicDelimFax = source.clinicDelimFax;
        copy.contactRelationship = source.contactRelationship;
        copy.contactType = source.contactType;
        return copy;
    }
}
