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
 * Modifications by CARLOS Contributors, 2026.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.commn.model;

import org.apache.commons.lang3.StringUtils;
import io.github.carlos_emr.carlos.integration.fhir.interfaces.ContactInterface;
import io.github.carlos_emr.carlos.integration.fhir.resources.constants.ContactRelationship;
import io.github.carlos_emr.carlos.integration.fhir.resources.constants.ContactType;

import io.github.carlos_emr.carlos.phone.PhoneColumn;
import io.github.carlos_emr.carlos.phone.PhoneFieldKind;
import io.github.carlos_emr.carlos.phone.PhoneNumber;
import io.github.carlos_emr.carlos.phone.StoredPhoneNumberConverter;
import jakarta.persistence.*;
import java.io.Serializable;
import java.util.Date;

import com.fasterxml.jackson.annotation.JsonFormat;

@Entity
@Table(name = "professionalSpecialists")
public class ProfessionalSpecialist extends AbstractModel<Integer> implements Serializable, ContactInterface {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "specId")
    private Integer id;

    @Column(name = "fName")
    private String firstName;

    @Column(name = "lName")
    private String lastName;

    @Column(name = "proLetters")
    private String professionalLetters;

    @Column(name = "address")
    private String streetAddress;

    @jakarta.persistence.Access(jakarta.persistence.AccessType.FIELD)
    @jakarta.persistence.Convert(converter = StoredPhoneNumberConverter.class)
    @jakarta.persistence.Column(name = "phone", length = 32)
    private String phoneNumber;

    @jakarta.persistence.Access(jakarta.persistence.AccessType.FIELD)
    @jakarta.persistence.Convert(converter = StoredPhoneNumberConverter.class)
    @jakarta.persistence.Column(name = "fax", length = 32)
    private String faxNumber;

    @Column(name = "website")
    private String webSite;

    @Column(name = "email")
    private String emailAddress;

    @Column(name = "specType")
    private String specialtyType;

    private String annotation;

    private String referralNo;

    private Integer institutionId = 0;
    private Integer departmentId = 0;

    @jakarta.persistence.Access(jakarta.persistence.AccessType.FIELD)
    @jakarta.persistence.Convert(converter = StoredPhoneNumberConverter.class)
    @jakarta.persistence.Column(name = "privatePhoneNumber", length = 32)
    private String privatePhoneNumber;
    @jakarta.persistence.Access(jakarta.persistence.AccessType.FIELD)
    @jakarta.persistence.Convert(converter = StoredPhoneNumberConverter.class)
    @jakarta.persistence.Column(name = "cellPhoneNumber", length = 32)
    private String cellPhoneNumber;
    @jakarta.persistence.Access(jakarta.persistence.AccessType.FIELD)
    @jakarta.persistence.Convert(converter = StoredPhoneNumberConverter.class)
    @jakarta.persistence.Column(name = "pagerNumber", length = 32)
    private String pagerNumber;
    private String salutation;

    private boolean hideFromView = false;
    private String province;

    private boolean deleted = false;

    @Temporal(TemporalType.TIMESTAMP)
    @JsonFormat(shape = JsonFormat.Shape.NUMBER)
    private Date lastUpdated = new Date();

    private Integer eformId;

    @PreUpdate
    protected void jpaUpdateLastUpdateTime() {
        lastUpdated = new Date();
    }

    @Transient
    private ContactRelationship contactRelationship;

    @Transient
    private ContactType contactType = ContactType.professional;

    @Transient
    private String[] addressArray;

    // Retain the pre-snapshot entity serialization identity after adding compatibility constructors.
    private static final long serialVersionUID = -8082870337148089173L;

    /** Required by JPA and existing Java callers. */
    public ProfessionalSpecialist() { }

    /** Builds an identified detached compatibility view; does not persist or attach it. */
    public ProfessionalSpecialist(Integer id) { this.id = id; }

    @Override
    public Integer getId() {
        return (id);
    }


    public String getFirstName() {
        return firstName;
    }

    public void setFirstName(String firstName) {
        this.firstName = StringUtils.trimToNull(firstName);
    }

    public String getLastName() {
        return lastName;
    }

    public void setLastName(String lastName) {
        this.lastName = StringUtils.trimToNull(lastName);
    }

    public String getProfessionalLetters() {
        return professionalLetters;
    }

    public void setProfessionalLetters(String professionalLetters) {
        this.professionalLetters = StringUtils.trimToNull(professionalLetters);
    }

    public String getStreetAddress() {
        return StringUtils.trimToEmpty(streetAddress);
    }

    public void setStreetAddressFromForm(String streetAddress) {
        setStreetAddress(streetAddress);
    }

    /**
     * Rebuilds the component cache even for a single street or a cleared address.
     * Commas belong to the stored address; component values contain no delimiters.
     *
     * @param streetAddress String containing comma-separated address components, or null
     */
    public void setStreetAddress(String streetAddress) {
        this.streetAddress = StringUtils.trimToNull(streetAddress);

        String[] components = this.streetAddress == null ? new String[0] : this.streetAddress.split(",");
        this.addressArray = java.util.Arrays.copyOf(components, Math.max(5, components.length));
        java.util.Arrays.fill(this.addressArray, components.length, this.addressArray.length, "");
    }

    /** @return the phone in its readable form ({@code 604-555-1234 ext. 22}); text that cannot be read as stored */
    public String getPhoneNumber() {
        return PhoneColumn.shown(phoneNumber);
    }

    /**
     * Sets the phone using its stored form for numbers and keeping unreadable text as typed.
     * Posting back the shown value keeps the original, and clearing the phone stores null.
     *
     * @param phoneNumber the typed value
     */
    public void setPhoneNumber(String phoneNumber) {
        this.phoneNumber = assignNullOnClear(this.phoneNumber, phoneNumber, PhoneFieldKind.PHONE);
    }

    /**
     * The phone as a number object, for code that needs its parts, dial digits or stored form.
     * Not a bean property: Jackson, EL and {@code BeanUtils} do not see it.
     *
     * @return the number; {@link PhoneNumber#empty()} when none is stored
     */
    public PhoneNumber phoneNumberAsNumber() {
        return PhoneColumn.number(phoneNumber);
    }

    /** @return the fax in its readable form ({@code 604-555-1234 ext. 22}); text that cannot be read as stored */
    public String getFaxNumber() {
        return PhoneColumn.shown(faxNumber);
    }

    /**
     * Sets the fax using its stored form for numbers and keeping unreadable text as typed.
     * Posting back the shown value keeps the original, and clearing the fax stores null.
     *
     * @param faxNumber the typed value
     */
    public void setFaxNumber(String faxNumber) {
        this.faxNumber = assignNullOnClear(this.faxNumber, faxNumber, PhoneFieldKind.FAX);
    }

    /**
     * The fax as a number object, for code that needs its parts, dial digits or stored form.
     * Not a bean property: Jackson, EL and {@code BeanUtils} do not see it.
     *
     * @return the number; {@link PhoneNumber#empty()} when none is stored
     */
    public PhoneNumber faxNumberAsNumber() {
        return PhoneColumn.number(faxNumber);
    }

    /**
     * {@link PhoneColumn#assign} with these setters' legacy policy of storing a changed empty
     * value as null. An existing empty value survives an unchanged postback.
     */
    private static String assignNullOnClear(String current, String typed, PhoneFieldKind kind) {
        String next = PhoneColumn.assign(current, typed, kind);
        return "".equals(next) && !"".equals(current) ? null : next;
    }

    public String getWebSite() {
        return webSite;
    }

    public void setWebSite(String webSite) {
        this.webSite = StringUtils.trimToNull(webSite);
    }

    public String getEmailAddress() {
        return emailAddress;
    }

    public void setEmailAddress(String emailAddress) {
        this.emailAddress = StringUtils.trimToNull(emailAddress);
    }

    public String getSpecialtyType() {
        return specialtyType;
    }

    public void setSpecialtyType(String specialtyType) {
        this.specialtyType = StringUtils.trimToNull(specialtyType);
    }

    public Date getLastUpdated() {
        return lastUpdated;
    }

    public void setLastUpdated(Date lastUpdated) {
        this.lastUpdated = lastUpdated;
    }


    public boolean isDeleted() {
        return deleted;
    }

    public void setDeleted(boolean deleted) {
        this.deleted = deleted;
    }

    /**
     * @return the annotation
     */
    public String getAnnotation() {
        return annotation;
    }

    /**
     * @param annotation the annotation to set
     */
    public void setAnnotation(String annotation) {
        this.annotation = StringUtils.trimToNull(annotation);
    }

    /** Preserve both existing whitespace and the exact annotation appended by a machine import. */
    public void applyIntakeAnnotation(String annotation) {
        this.annotation = annotation;
    }

    public void setReferralNo(String referralNo) {
        this.referralNo = referralNo;
    }

    public String getReferralNo() {
        return referralNo;
    }


    public Integer getInstitutionId() {
        return institutionId;
    }

    public void setInstitutionId(Integer institutionId) {
        this.institutionId = institutionId;
    }

    public Integer getDepartmentId() {
        return departmentId;
    }

    public void setDepartmentId(Integer departmentId) {
        this.departmentId = departmentId;
    }

    public String getFormattedName() {
        return getFormattedName(false);
    }

    public String getFormattedName(Boolean inSearch) {
        return this.lastName + ", " + this.firstName
                + (inSearch ? ((StringUtils.isNotBlank(this.professionalLetters) ? " " + this.professionalLetters : "") +
                (StringUtils.isNotBlank(this.annotation) ? " (" + this.annotation + ")" : "")) : "");
    }

    /**
     * Gets a comma-separated first and last names,
     * suffixed by the professional title letters
     *
     * @return Returns the formatted title
     */
    public String getFormattedTitle() {
        StringBuilder buf = new StringBuilder();
        boolean isAppended = false;

        if (getSalutation() != null && !getSalutation().isEmpty()) {
            buf.append(getSalutation() + " ");
        }

        if (getLastName() != null && !getLastName().isEmpty()) {
            buf.append(getLastName());
            isAppended = true;
        }

        if (getFirstName() != null && !getFirstName().isEmpty()) {
            if (isAppended) {
                buf.append(", ");
            }
            buf.append(getFirstName());
            isAppended = true;
        }

        if (getProfessionalLetters() != null && !getProfessionalLetters().isEmpty()) {
            if (isAppended) {
                buf.append(" ");
            }
            buf.append(getProfessionalLetters());
        }
        return buf.toString();
    }

    /**
     * The consultant a consultation letter shows for a professional contact on the patient's
     * health care team: a new, unsaved specialist holding only the contact's own values. The
     * chart's consultation Print ({@code EctConsultationFormRequestUtil}) and the CDS export's
     * printed letter ({@code CdsExportConsultationLetterComposer}) both use it, so they show the
     * same consultant.
     *
     * <p>It never reads or borrows a directory specialist: a contact's id says nothing about the
     * {@code professionalSpecialists} row of the same number. A contact has no salutation or
     * professional letters of its own, so none are shown. The address is the street (with the
     * second line after a space), city, postal code, province and country that are present,
     * separated by ", "; the phone is the work phone, then " ext " and the extension when there is
     * one. A value the contact lacks is left empty, never the text "null", and no CPSO number is
     * required (contacts a CDS import creates have none).
     *
     * @param contact the professional contact
     * @return the consultant to print; never persisted
     * @since 2026-11-13
     */
    public static ProfessionalSpecialist healthCareTeamConsultant(ProfessionalContact contact) {
        var consultant = new ProfessionalSpecialist();
        consultant.setFirstName(contact.getFirstName());
        consultant.setLastName(contact.getLastName());
        var address = new java.util.StringJoiner(", ");
        String street = StringUtils.trimToEmpty(
                StringUtils.trimToEmpty(contact.getAddress()) + " " + StringUtils.trimToEmpty(contact.getAddress2()));
        for (String part : new String[] {
                street, contact.getCity(), contact.getPostal(), contact.getProvince(), contact.getCountry()}) {
            if (StringUtils.isNotBlank(part)) address.add(part.trim());
        }
        consultant.setStreetAddress(address.toString());
        consultant.setPhoneNumber(workPhone(contact));
        consultant.setFaxNumber(contact.getFax());
        consultant.setEmailAddress(contact.getEmail());
        consultant.setReferralNo(StringUtils.trimToNull(contact.getCpso()));
        consultant.setSpecialtyType(contact.getSpecialty());
        consultant.setPrivatePhoneNumber(contact.getResidencePhone());
        consultant.setCellPhoneNumber(contact.getCellPhone());
        return consultant;
    }

    /**
     * Takes a professional contact's details into this directory specialist: the contact editor
     * ({@code ProfessionalContactController}, through {@code DemographicContactCreator}) edits a directory
     * specialist this way when it is shown as a contact, and saves the result. The names, address,
     * e-mail, phone, fax, CPSO number, specialty and private and cell phones become the contact's;
     * the salutation, professional letters and everything else stay. The address keeps its five
     * positions (street with its second line, city, postal code, province, country, each followed
     * by ", "), which {@code DemographicContactCreator.buildContact} reads back. A missing work
     * phone leaves the phone empty rather than storing the text "null", and a missing CPSO number
     * leaves no referral number. A consultation letter uses {@link #healthCareTeamConsultant}.
     *
     * @param contact the contact form's values
     * @since 2026-11-13
     */
    public void applyProfessionalContact(ProfessionalContact contact) {
        String address = contact.getAddress();
        String addressTwo = contact.getAddress2();
        String postal = contact.getPostal();
        String city = contact.getCity();
        String province = contact.getProvince();
        String country = contact.getCountry();

        StringBuilder stringBuilder = new StringBuilder("");

        if (address != null) {
            stringBuilder.append(address.trim());
        }

        if (addressTwo != null) {
            stringBuilder.append(" ");
            stringBuilder.append(addressTwo.trim());

        }
        stringBuilder.append(", ");

        if (city != null) {
            stringBuilder.append(city.trim());

        }
        stringBuilder.append(", ");

        if (postal != null) {
            stringBuilder.append(postal.trim());
        }
        stringBuilder.append(", ");

        if (province != null) {
            stringBuilder.append(province.trim());
        }
        stringBuilder.append(", ");

        if (country != null) {
            stringBuilder.append(country.trim());
        }

        stringBuilder.append(", ");

        setStreetAddress(stringBuilder.toString());
        setFirstName(contact.getFirstName());
        setLastName(contact.getLastName());
        setEmailAddress(contact.getEmail());
        setPhoneNumber(workPhone(contact));
        setFaxNumber(contact.getFax());
        setReferralNo(contact.getCpso() == null ? null : contact.getCpso().trim());
        setSpecialtyType(contact.getSpecialty());
        setPrivatePhoneNumber(contact.getResidencePhone());
        setCellPhoneNumber(contact.getCellPhone());
    }

    /** The work phone with its extension, or null when the contact has no work phone. */
    private static String workPhone(Contact contact) {
        String phone = StringUtils.trimToNull(contact.getWorkPhone());
        if (phone == null) return null;
        String extension = StringUtils.trimToNull(contact.getWorkPhoneExtension());
        return extension == null ? phone : phone + " ext " + extension;
    }

    /** @return the private phone in its readable form ({@code 604-555-1234 ext. 22}); text that cannot be read as stored */
    public String getPrivatePhoneNumber() {
        return PhoneColumn.shown(privatePhoneNumber);
    }

    /**
     * Sets the private phone from what was typed: a value equal to what the getter shows keeps the
     * stored value; a number is stored in the stored form; text that cannot be read is kept.
     *
     * @param privatePhoneNumber the typed value
     */
    public void setPrivatePhoneNumber(String privatePhoneNumber) {
        this.privatePhoneNumber = PhoneColumn.assign(this.privatePhoneNumber, privatePhoneNumber, PhoneFieldKind.PHONE);
    }

    /**
     * The private phone as a number object, for code that needs its parts, dial digits or stored form.
     * Not a bean property: Jackson, EL and {@code BeanUtils} do not see it.
     *
     * @return the number; {@link PhoneNumber#empty()} when none is stored
     */
    public PhoneNumber privatePhoneNumberAsNumber() {
        return PhoneColumn.number(privatePhoneNumber);
    }

    /** @return the cell phone in its readable form ({@code 604-555-1234 ext. 22}); text that cannot be read as stored */
    public String getCellPhoneNumber() {
        return PhoneColumn.shown(cellPhoneNumber);
    }

    /**
     * Sets the cell phone from what was typed: a value equal to what the getter shows keeps the
     * stored value; a number is stored in the stored form; text that cannot be read is kept.
     *
     * @param cellPhoneNumber the typed value
     */
    public void setCellPhoneNumber(String cellPhoneNumber) {
        this.cellPhoneNumber = PhoneColumn.assign(this.cellPhoneNumber, cellPhoneNumber, PhoneFieldKind.PHONE);
    }

    /**
     * The cell phone as a number object, for code that needs its parts, dial digits or stored form.
     * Not a bean property: Jackson, EL and {@code BeanUtils} do not see it.
     *
     * @return the number; {@link PhoneNumber#empty()} when none is stored
     */
    public PhoneNumber cellPhoneNumberAsNumber() {
        return PhoneColumn.number(cellPhoneNumber);
    }

    /** @return the pager in its readable form ({@code 604-555-1234 ext. 22}); text that cannot be read as stored */
    public String getPagerNumber() {
        return PhoneColumn.shown(pagerNumber);
    }

    /**
     * Sets the pager from what was typed: a value equal to what the getter shows keeps the
     * stored value; a number is stored in the stored form; text that cannot be read is kept.
     *
     * @param pagerNumber the typed value
     */
    public void setPagerNumber(String pagerNumber) {
        this.pagerNumber = PhoneColumn.assign(this.pagerNumber, pagerNumber, PhoneFieldKind.PHONE);
    }

    /**
     * The pager as a number object, for code that needs its parts, dial digits or stored form.
     * Not a bean property: Jackson, EL and {@code BeanUtils} do not see it.
     *
     * @return the number; {@link PhoneNumber#empty()} when none is stored
     */
    public PhoneNumber pagerNumberAsNumber() {
        return PhoneColumn.number(pagerNumber);
    }

    public String getSalutation() {
        return salutation;
    }

    public void setSalutation(String salutation) {
        this.salutation = salutation;
    }

    @Override
    public int hashCode() {
        final int prime = 31;
        int result = super.hashCode();
        result = prime * result + ((id == null) ? 0 : id.hashCode());
        return result;
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) return true;
        if (!super.equals(obj)) return false;
        if (getClass() != obj.getClass()) return false;
        ProfessionalSpecialist other = (ProfessionalSpecialist) obj;
        if (id == null) {
            if (other.id != null) return false;
        } else if (!id.equals(other.id)) return false;
        return true;
    }

    public boolean getHideFromView() {
        return hideFromView;
    }

    public void setHideFromView(boolean hideFromView) {
        this.hideFromView = hideFromView;
    }

    public Integer getEformId() {
        return eformId;
    }

    public void setEformId(Integer eformId) {
        this.eformId = eformId;
    }

    /**
     * Creates a contact string for billing invoices for this providers
     *
     * @return A new string describing the providers's contact details
     */
    public String createContactString() {
        StringBuilder sb = new StringBuilder();
        sb.append(getLastName()).append(", ").append(getFirstName());
        if (getStreetAddress() != null) {
            sb.append("\n").append(getStreetAddress());
        }
        if (getPhoneNumber() != null) {
            sb.append("\nTel: ").append(getPhoneNumber());
        }
        if (getFaxNumber() != null) {
            sb.append("\nFax: ").append(getFaxNumber());
        }
        if (getEmailAddress() != null) {
            sb.append("\n").append(getEmailAddress());
        }
        if (getWebSite() != null) {
            sb.append("\n").append(getWebSite());
        }
        return sb.toString();
    }

    public enum DemographicRelationship {
        REFERRAL_DOCTOR("familyDoctorId"),
        FAMILY_DOCTOR("familyPhysicianId");

        DemographicRelationship(String demographicExtKeyVal) {
            this.demographicExtKeyVal = demographicExtKeyVal;
        }

        private String demographicExtKeyVal;

        public String getDemographicExtKeyVal() {
            return demographicExtKeyVal;
        }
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

    /**
     * For now the Organization name will be the first name.
     * An organization name should be added to the database table.
     */
    @Override
    public void setOrganizationName(String organizationName) {
        this.setFirstName(organizationName);
    }

    @Override
    public String getOrganizationName() {
        return (this.getFirstName() + " " + this.getLastName());
    }

    /**
     * Serializes components using the legacy comma-separated format and trailing delimiter.
     * Embedded commas are removed and null components become empty fields so subsequent
     * parsing and component edits cannot shift the postal, province or country positions.
     *
     * @param address String[] containing address components
     */
    public void setStreetAddress(String[] address) {
        String[] components = java.util.Arrays.stream(address)
                .map(value -> value == null ? "" : value.replace(",", ""))
                .toArray(String[]::new);
        this.setStreetAddress(String.join(",", components) + ",");
    }

    private void setAddressComponent(int index, String value) {
        // Hibernate can hydrate the stored field without calling its setter.
        if (this.addressArray == null || this.addressArray.length < 5) {
            setStreetAddress(this.streetAddress);
        }
        // The legacy storage format reserves commas as field delimiters.
        this.addressArray[index] = value.replace(",", "");
        setStreetAddress(this.addressArray);
    }

    @Override
    public void setAddress(String address) {
        if (address != null) {
            address = address.replaceAll(",", "").trim();
            setAddressComponent(0, address);
        }
    }

    @Override
    public String getAddress() {
        return getAddressArray()[0];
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
        if (city != null) {
            city = city.trim();
            setAddressComponent(1, city);
        }
    }

    @Override
    public String getCity() {
        String city = null;
        if (getAddressArray().length > 3) {
            city = getAddressArray()[1];
        }
        return city;
    }

    @Override
    public void setProvince(String province) {
        if (province != null) {
            province = province.trim();
            setAddressComponent(3, province);
        }
    }

    @Override
    public String getProvince() {
        String province = null;

        if (getAddressArray().length > 3) {
            province = getAddressArray()[3].trim();
        } else if (getAddressArray().length > 1) {
            province = getAddressArray()[1].trim();
        }

        return province;
    }

    @Override
    public void setPostal(String postal) {
        if (postal != null) {
            postal = postal.trim();
            setAddressComponent(2, postal);
        }
    }

    @Override
    public String getPostal() {
        String postal = null;

        if (getAddressArray().length > 3) {
            postal = getAddressArray()[2];
        }
        return postal;
    }

    @Override
    public void setFax(String fax) {
        this.setFaxNumber(fax);

    }

    @Override
    public String getFax() {
        return this.getFaxNumber();
    }

    @Override
    public void setWorkPhone(String workphone) {
        // unused
    }

    @Override
    public String getWorkPhone() {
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
        this.setPhoneNumber(phone);
    }

    @Override
    public String getPhone() {
        return this.getPhoneNumber();
    }

    public String[] getAddressArray() {
        if (this.addressArray == null) {
            return new String[]{","};
        }
        return addressArray;
    }

    public void setAddressArray(String[] addressArray) {
        this.addressArray = addressArray;
    }

}
