/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */

package io.github.carlos_emr.carlos.hospitalReportManager.xsd;

import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlAttribute;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlType;


/**
 * An address, given either as one formatted text value or in the structured form of
 * {@link AddressStructured}. The {@code addressType} attribute says whether it is a mailing
 * ({@code M}) or residential ({@code R}) address.
 */
@XmlAccessorType(XmlAccessType.FIELD)
@XmlType(name = "address", propOrder = {
    "formatted",
    "structured"
})
public class Address {

    @XmlElement(name = "Formatted")
    protected String formatted;
    @XmlElement(name = "Structured")
    protected AddressStructured structured;
    @XmlAttribute(name = "addressType", required = true)
    protected AddressType addressType;

    public String getFormatted() {
        return formatted;
    }

    public void setFormatted(String value) {
        this.formatted = value;
    }

    public AddressStructured getStructured() {
        return structured;
    }

    public void setStructured(AddressStructured value) {
        this.structured = value;
    }

    public AddressType getAddressType() {
        return addressType;
    }

    public void setAddressType(AddressType value) {
        this.addressType = value;
    }

}
