/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */

package io.github.carlos_emr.carlos.hospitalReportManager.xsd;

import java.util.ArrayList;
import java.util.List;
import jakarta.xml.bind.JAXBElement;
import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlAttribute;
import jakarta.xml.bind.annotation.XmlElementRef;
import jakarta.xml.bind.annotation.XmlElementRefs;
import jakarta.xml.bind.annotation.XmlType;


/**
 * A phone number and its type ({@code phoneNumberType}). The number is given either whole
 * ({@code phoneNumber}) or in parts ({@code areaCode}, {@code number} and {@code exchange}), with
 * an optional {@code extension} in either form.
 */
@XmlAccessorType(XmlAccessType.FIELD)
@XmlType(name = "phoneNumber", propOrder = {
    "content"
})
public class PhoneNumber {

    @XmlElementRefs({
        @XmlElementRef(name = "phoneNumber", namespace = "cds_dt", type = JAXBElement.class, required = false),
        @XmlElementRef(name = "extension", namespace = "cds_dt", type = JAXBElement.class, required = false),
        @XmlElementRef(name = "areaCode", namespace = "cds_dt", type = JAXBElement.class, required = false),
        @XmlElementRef(name = "number", namespace = "cds_dt", type = JAXBElement.class, required = false),
        @XmlElementRef(name = "exchange", namespace = "cds_dt", type = JAXBElement.class, required = false)
    })
    protected List<JAXBElement<String>> content;
    @XmlAttribute(name = "phoneNumberType", required = true)
    protected PhoneNumberType phoneNumberType;

    /**
     * Returns the number's elements in document order, as a live list: {@code phoneNumber}, or
     * {@code areaCode}, {@code number} and {@code exchange}, each form with an optional
     * {@code extension}. xjc keeps them in one list because {@code extension} belongs to both
     * forms.
     */
    public List<JAXBElement<String>> getContent() {
        if (content == null) {
            content = new ArrayList<>();
        }
        return this.content;
    }

    public PhoneNumberType getPhoneNumberType() {
        return phoneNumberType;
    }

    public void setPhoneNumberType(PhoneNumberType value) {
        this.phoneNumberType = value;
    }

}
