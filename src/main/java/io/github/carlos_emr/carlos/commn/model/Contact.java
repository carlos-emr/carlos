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
 * Modifications made by CARLOS Contributors in 2026: render unknown source names truthfully.
 */


package io.github.carlos_emr.carlos.commn.model;

import java.util.Date;

import io.github.carlos_emr.carlos.phone.PhoneColumn;
import io.github.carlos_emr.carlos.phone.PhoneFieldKind;
import io.github.carlos_emr.carlos.phone.PhoneNumber;
import io.github.carlos_emr.carlos.phone.StoredPhoneNumberConverter;
import io.github.carlos_emr.carlos.phone.StoredPhoneExtensionConverter;

import jakarta.persistence.DiscriminatorColumn;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Inheritance;
import jakarta.persistence.InheritanceType;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreRemove;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Temporal;
import jakarta.persistence.TemporalType;
import jakarta.persistence.Transient;

import io.github.carlos_emr.carlos.integration.fhir.interfaces.ContactInterface;
import io.github.carlos_emr.carlos.integration.fhir.resources.constants.ContactRelationship;
import io.github.carlos_emr.carlos.integration.fhir.resources.constants.ContactType;

@Entity
@Inheritance(strategy = InheritanceType.SINGLE_TABLE)
@DiscriminatorColumn(name = "type")
public class Contact extends AbstractModel<Integer> implements ContactInterface {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;
    @Temporal(TemporalType.TIMESTAMP)
    private Date updateDate;
    private String lastName;
    private String firstName;
    private String address;
    private String address2;
    private String city;
    private String province;
    private String country;
    private String postal;
    @jakarta.persistence.Access(jakarta.persistence.AccessType.FIELD)
    @jakarta.persistence.Convert(converter = StoredPhoneNumberConverter.class)
    @jakarta.persistence.Column(name = "residencePhone", length = 40)
    private String residencePhone;
    @jakarta.persistence.Access(jakarta.persistence.AccessType.FIELD)
    @jakarta.persistence.Convert(converter = StoredPhoneNumberConverter.class)
    @jakarta.persistence.Column(name = "cellPhone", length = 40)
    private String cellPhone;
    @jakarta.persistence.Access(jakarta.persistence.AccessType.FIELD)
    @jakarta.persistence.Convert(converter = StoredPhoneNumberConverter.class)
    @jakarta.persistence.Column(name = "workPhone", length = 32)
    private String workPhone;
    @jakarta.persistence.Access(jakarta.persistence.AccessType.FIELD)
    @jakarta.persistence.Convert(converter = StoredPhoneExtensionConverter.class)
    @jakarta.persistence.Column(name = "workPhoneExtension", length = 10)
    private String workPhoneExtension;
    private String email;
    @jakarta.persistence.Access(jakarta.persistence.AccessType.FIELD)
    @jakarta.persistence.Convert(converter = StoredPhoneNumberConverter.class)
    @jakarta.persistence.Column(name = "fax", length = 32)
    private String fax;
    private String note;
    boolean deleted = false;

    @Transient
    private ContactRelationship contactRelationship;

    @Transient
    private ContactType contactType = ContactType.personal;

    @Override
    public Integer getId() {
        return this.id;
    }

    public void setId(Integer id) {
        this.id = id;
    }

    public String getLastName() {
        return lastName;
    }

    public void setLastName(String lastName) {
        this.lastName = lastName;
    }

    public String getFirstName() {
        return firstName;
    }

    public void setFirstName(String firstName) {
        this.firstName = firstName;
    }

    public String getAddress() {
        return address;
    }

    public void setAddress(String address) {
        this.address = address;
    }

    public String getAddress2() {
        return address2;
    }

    public void setAddress2(String address2) {
        this.address2 = address2;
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

    public String getCountry() {
        return country;
    }

    public void setCountry(String country) {
        this.country = country;
    }

    public String getPostal() {
        return postal;
    }

    public void setPostal(String postal) {
        this.postal = postal;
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


    /** @return the residence phone in its readable form ({@code 604-555-1234 ext. 22}); text that cannot be read as stored */
    public String getResidencePhone() {
        return PhoneColumn.shown(residencePhone);
    }

    /**
     * Sets the residence phone from what was typed: a value equal to what the getter shows keeps the
     * stored value; a number is stored in the stored form; text that cannot be read is kept.
     *
     * @param residencePhone the typed value
     */
    public void setResidencePhone(String residencePhone) {
        this.residencePhone = PhoneColumn.assign(this.residencePhone, residencePhone, PhoneFieldKind.PHONE);
    }

    /**
     * The residence phone as a number object, for code that needs its parts, dial digits or stored form.
     * Not a bean property: Jackson, EL and {@code BeanUtils} do not see it.
     *
     * @return the number; {@link PhoneNumber#empty()} when none is stored
     */
    public PhoneNumber residencePhoneAsNumber() {
        return PhoneColumn.number(residencePhone);
    }

    /** @return the cell phone in its readable form ({@code 604-555-1234 ext. 22}); text that cannot be read as stored */
    public String getCellPhone() {
        return PhoneColumn.shown(cellPhone);
    }

    /**
     * Sets the cell phone from what was typed: a value equal to what the getter shows keeps the
     * stored value; a number is stored in the stored form; text that cannot be read is kept.
     *
     * @param cellPhone the typed value
     */
    public void setCellPhone(String cellPhone) {
        this.cellPhone = PhoneColumn.assign(this.cellPhone, cellPhone, PhoneFieldKind.PHONE);
    }

    /**
     * The cell phone as a number object, for code that needs its parts, dial digits or stored form.
     * Not a bean property: Jackson, EL and {@code BeanUtils} do not see it.
     *
     * @return the number; {@link PhoneNumber#empty()} when none is stored
     */
    public PhoneNumber cellPhoneAsNumber() {
        return PhoneColumn.number(cellPhone);
    }

    /** @return the work phone in its readable form ({@code 604-555-1234 ext. 22}); text that cannot be read as stored */
    public String getWorkPhone() {
        return PhoneColumn.shown(workPhone);
    }

    /**
     * Sets the work phone from what was typed: a value equal to what the getter shows keeps the
     * stored value; a number is stored in the stored form; text that cannot be read is kept.
     *
     * @param workPhone the typed value
     */
    public void setWorkPhone(String workPhone) {
        this.workPhone = PhoneColumn.assign(this.workPhone, workPhone, PhoneFieldKind.PHONE);
    }

    /**
     * The work phone as a number object, with {@link #getWorkPhoneExtension()} added when the number
     * carries no extension of its own. Not a bean property: Jackson, EL and {@code BeanUtils} do not
     * see it.
     *
     * @return the number; {@link PhoneNumber#empty()} when none is stored
     */
    public PhoneNumber workPhoneAsNumber() {
        return PhoneColumn.number(workPhone).withFieldExtension(workPhoneExtension);
    }

    /** A single display value for lists and pickers; the editor uses the separate properties. */
    public String workPhoneForDisplay() {
        PhoneNumber number = workPhoneAsNumber();
        return number.isNumber() ? number.toString() : getWorkPhone();
    }

    /** The physical workPhone column, without the separate extension, for an original saved with the row. */
    public String storedWorkPhone() {
        return workPhone;
    }

    /** @return the work phone extension: one to ten digits, or text that could not be read as stored */
    public String getWorkPhoneExtension() {
        return workPhoneExtension;
    }

    /**
     * Sets the work phone extension from what was typed: {@code x22} and {@code ext. 22} are stored
     * as {@code 22}; a value equal to what the getter shows keeps the stored value; text that cannot
     * be read is kept. The extension has no number of its own: see {@link #workPhoneAsNumber()}.
     *
     * @param workPhoneExtension the typed value
     */
    public void setWorkPhoneExtension(String workPhoneExtension) {
        this.workPhoneExtension = PhoneColumn.assignExtension(this.workPhoneExtension, workPhoneExtension);
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getNote() {
        return note;
    }

    public void setNote(String note) {
        this.note = note;
    }

    public Date getUpdateDate() {
        return updateDate;
    }

    public void setUpdateDate(Date updateDate) {
        this.updateDate = updateDate;
    }

    public boolean isDeleted() {
        return deleted;
    }

    public void setDeleted(boolean deleted) {
        this.deleted = deleted;
    }

    @PreRemove
    protected void jpa_preventDelete() {
        throw (new UnsupportedOperationException("Remove is not allowed for this type of item."));
    }

    @PrePersist
    @PreUpdate
    protected void jpa_updateTimestamp() {
        this.setUpdateDate(new Date());
    }

    @Override
    public String toString() {
        return "Contact - id:" + getId();
    }

    public String getFormattedName() {
        String first = getFirstName(), last = getLastName();
        if (first == null || first.isBlank()) return last == null || last.isBlank() ? "Unknown" : last;
        if (last == null || last.isBlank()) return first;
        return last + "," + first;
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
        // unused
    }

    @Override
    public String getLocationCode() {
        return null;
    }

    @Override
    public void setOrganizationName(String organizationName) {
        // unused
    }

    @Override
    public String getOrganizationName() {
        return null;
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
        this.setResidencePhone(phone);
    }

    @Override
    public String getPhone() {
        return this.getResidencePhone();
    }
}
