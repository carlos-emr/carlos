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


package io.github.carlos_emr.carlos.billing.CA.ON.model;

import java.util.Comparator;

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

import io.github.carlos_emr.carlos.commn.model.AbstractModel;

@Entity
@Table(name = "billing_on_3rdPartyAddress")
public class Billing3rdPartyAddress extends AbstractModel<Integer> {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    private String attention;

    @Column(name = "company_name")
    private String companyName;

    private String address;

    private String city;

    private String province;

    @Column(name = "postcode")
    private String postalCode;

    @jakarta.persistence.Access(jakarta.persistence.AccessType.FIELD)
    @jakarta.persistence.Convert(converter = StoredPhoneNumberConverter.class)
    @jakarta.persistence.Column(name = "telephone", length = 32)
    private String telephone;

    @jakarta.persistence.Access(jakarta.persistence.AccessType.FIELD)
    @jakarta.persistence.Convert(converter = StoredPhoneNumberConverter.class)
    @jakarta.persistence.Column(name = "fax", length = 32)
    private String fax;

    @Override
    public Integer getId() {
        return id;
    }

    public String getAttention() {
        return attention;
    }

    public void setAttention(String attention) {
        this.attention = attention;
    }

    public String getCompanyName() {
        return companyName;
    }

    public void setCompanyName(String companyName) {
        this.companyName = companyName;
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

    /** @return the telephone in its readable form ({@code 604-555-1234 ext. 22}); text that cannot be read as stored */
    public String getTelephone() {
        return PhoneColumn.shown(telephone);
    }

    /**
     * Sets the telephone from what was typed: a value equal to what the getter shows keeps the
     * stored value; a number is stored in the stored form; text that cannot be read is kept.
     *
     * @param telephone the typed value
     */
    public void setTelephone(String telephone) {
        this.telephone = PhoneColumn.assign(this.telephone, telephone, PhoneFieldKind.PHONE);
    }

    /**
     * The telephone as a number object, for code that needs its parts, dial digits or stored form.
     * Not a bean property: Jackson, EL and {@code BeanUtils} do not see it.
     *
     * @return the number; {@link PhoneNumber#empty()} when none is stored
     */
    public PhoneNumber telephoneAsNumber() {
        return PhoneColumn.number(telephone);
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


    public static final Comparator<Billing3rdPartyAddress> COMPANY_NAME_COMPARATOR = new Comparator<Billing3rdPartyAddress>() {
        public int compare(Billing3rdPartyAddress p1, Billing3rdPartyAddress p2) {
            return (p1.getCompanyName().compareTo(p2.getCompanyName()));
        }
    };

}
