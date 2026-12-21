/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */

package io.github.carlos_emr.carlos.hospitalReportManager.xsd;

import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlSchemaType;
import jakarta.xml.bind.annotation.XmlType;
import jakarta.xml.bind.annotation.adapters.CollapsedStringAdapter;
import jakarta.xml.bind.annotation.adapters.XmlJavaTypeAdapter;


/**
 * An address split into up to three street lines, a city, a province or state (an ISO 3166-2
 * subdivision code) and a postal or ZIP code.
 */
@XmlAccessorType(XmlAccessType.FIELD)
@XmlType(name = "address.structured", propOrder = {
    "line1",
    "line2",
    "line3",
    "city",
    "countrySubdivisionCode",
    "postalZipCode"
})
public class AddressStructured {

    @XmlElement(name = "Line1", required = true)
    protected String line1;
    @XmlElement(name = "Line2")
    protected String line2;
    @XmlElement(name = "Line3")
    protected String line3;
    @XmlElement(name = "City")
    protected String city;
    @XmlElement(name = "CountrySubdivisionCode")
    @XmlJavaTypeAdapter(CollapsedStringAdapter.class)
    @XmlSchemaType(name = "token")
    protected String countrySubdivisionCode;
    @XmlElement(name = "PostalZipCode")
    protected PostalZipCode postalZipCode;

    public String getLine1() {
        return line1;
    }

    public void setLine1(String value) {
        this.line1 = value;
    }

    public String getLine2() {
        return line2;
    }

    public void setLine2(String value) {
        this.line2 = value;
    }

    public String getLine3() {
        return line3;
    }

    public void setLine3(String value) {
        this.line3 = value;
    }

    public String getCity() {
        return city;
    }

    public void setCity(String value) {
        this.city = value;
    }

    public String getCountrySubdivisionCode() {
        return countrySubdivisionCode;
    }

    public void setCountrySubdivisionCode(String value) {
        this.countrySubdivisionCode = value;
    }

    public PostalZipCode getPostalZipCode() {
        return postalZipCode;
    }

    public void setPostalZipCode(PostalZipCode value) {
        this.postalZipCode = value;
    }

}
