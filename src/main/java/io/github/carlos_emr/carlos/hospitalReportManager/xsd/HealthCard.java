/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */

package io.github.carlos_emr.carlos.hospitalReportManager.xsd;

import javax.xml.datatype.XMLGregorianCalendar;
import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlSchemaType;
import jakarta.xml.bind.annotation.XmlType;


@XmlAccessorType(XmlAccessType.FIELD)
@XmlType(name = "healthCard", propOrder = {

/**
 * A health card: its number, version code, expiry date and issuing province.
 */
})
public class HealthCard {

    @XmlElement(name = "Number", required = true)
    protected String number;
    @XmlElement(name = "Version")
    protected String version;
    @XmlElement(name = "Expirydate")
    @XmlSchemaType(name = "date")
    protected XMLGregorianCalendar expirydate;
    @XmlElement(name = "ProvinceCode", required = true)
    protected String provinceCode;

    public String getNumber() {
        return number;
    }

    public void setNumber(String value) {
        this.number = value;
    }

    public String getVersion() {
        return version;
    }

    public void setVersion(String value) {
        this.version = value;
    }

    public XMLGregorianCalendar getExpirydate() {
        return expirydate;
    }

    public void setExpirydate(XMLGregorianCalendar value) {
        this.expirydate = value;
    }

    public String getProvinceCode() {
        return provinceCode;
    }

    public void setProvinceCode(String value) {
        this.provinceCode = value;
    }

}
