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


/*
 * RxManagePharmacyController.java
 *
 * Created on September 29, 2004, 3:20 PM
 */

package io.github.carlos_emr.carlos.prescript.pageUtil;

/**
 * The fields of a request to {@link RxManagePharmacyController}.
 *
 * @since 2026-12-29
 */
public class RxManagePharmacyForm {

    private String pharmacyAction = null;
    private String ID = null;
    private String name = null;
    private String address = null;
    private String city = null;
    private String province = null;
    private String postalCode = null;
    private String phone1 = null;
    private String phone2 = null;
    private String fax = null;
    private String email = null;
    private String serviceLocationIdentifier = null;
    private String notes = null;

    /**
     * Getter for property pharmacyAction.
     *
     * @return Value of property pharmacyAction.
     */
    public String getPharmacyAction() {
        return pharmacyAction;
    }

    /**
     * Setter for property pharmacyAction.
     *
     * @param pharmacyAction New value of property pharmacyAction.
     */
    public void setPharmacyAction(String pharmacyAction) {
        this.pharmacyAction = pharmacyAction;
    }

    /**
     * Getter for property ID.
     *
     * @return Value of property ID.
     */
    public String getID() {
        return ID;
    }

    /**
     * Setter for property ID.
     *
     * @param ID New value of property ID.
     */
    public void setID(String ID) {
        this.ID = ID;
    }

    /**
     * Getter for property name.
     *
     * @return Value of property name.
     */
    public String getName() {
        return name;
    }

    /**
     * Setter for property name.
     *
     * @param name New value of property name.
     */
    public void setName(String name) {
        this.name = name;
    }

    /**
     * Getter for property address.
     *
     * @return Value of property address.
     */
    public String getAddress() {
        return address;
    }

    /**
     * Setter for property address.
     *
     * @param address New value of property address.
     */
    public void setAddress(String address) {
        this.address = address;
    }

    /**
     * Getter for property city.
     *
     * @return Value of property city.
     */
    public String getCity() {
        return city;
    }

    /**
     * Setter for property city.
     *
     * @param city New value of property city.
     */
    public void setCity(String city) {
        this.city = city;
    }

    /**
     * Getter for property province.
     *
     * @return Value of property province.
     */
    public String getProvince() {
        return province;
    }

    /**
     * Setter for property province.
     *
     * @param province New value of property province.
     */
    public void setProvince(String province) {
        this.province = province;
    }

    /**
     * Getter for property postalCode.
     *
     * @return Value of property postalCode.
     */
    public String getPostalCode() {
        return postalCode;
    }

    /**
     * Setter for property postalCode.
     *
     * @param postalCode New value of property postalCode.
     */
    public void setPostalCode(String postalCode) {
        this.postalCode = postalCode;
    }

    /**
     * Getter for property phone1.
     *
     * @return Value of property phone1.
     */
    public String getPhone1() {
        return phone1;
    }

    /**
     * Setter for property phone1.
     *
     * @param phone1 New value of property phone1.
     */
    public void setPhone1(String phone1) {
        this.phone1 = phone1;
    }

    /**
     * Getter for property phone2.
     *
     * @return Value of property phone2.
     */
    public String getPhone2() {
        return phone2;
    }

    /**
     * Setter for property phone2.
     *
     * @param phone2 New value of property phone2.
     */
    public void setPhone2(String phone2) {
        this.phone2 = phone2;
    }

    /**
     * Getter for property fax.
     *
     * @return Value of property fax.
     */
    public String getFax() {
        return fax;
    }

    /**
     * Setter for property fax.
     *
     * @param fax New value of property fax.
     */
    public void setFax(String fax) {
        this.fax = fax;
    }

    /**
     * Getter for property email.
     *
     * @return Value of property email.
     */
    public String getEmail() {
        return email;
    }

    /**
     * Setter for property email.
     *
     * @param email New value of property email.
     */
    public void setEmail(String email) {
        this.email = email;
    }

    /**
     * Getter for service location identifier.
     *
     * @return Value of service location identifier.
     */
    public String getServiceLocationIdentifier() {
        return serviceLocationIdentifier;
    }

    /**
     * Setter for Service Location Identifier
     *
     * @param serviceLocationIdentifier New value
     */
    public void setServiceLocationIdentifier(String serviceLocationIdentifier) {
        this.serviceLocationIdentifier = serviceLocationIdentifier;
    }

    /**
     * Getter for property notes.
     *
     * @return Value of property notes.
     */
    public String getNotes() {
        return notes;
    }

    /**
     * Setter for property notes.
     *
     * @param notes New value of property notes.
     */
    public void setNotes(String notes) {
        this.notes = notes;
    }
}
