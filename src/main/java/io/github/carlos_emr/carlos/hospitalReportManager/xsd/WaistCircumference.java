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


/**
 * A waist circumference measurement with its unit and date.
 *
 * <p>An HRM file never contains this type: xjc generates it because the shared data-type schema
 * declares it.
 */
@XmlAccessorType(XmlAccessType.FIELD)
@XmlType(name = "waistCircumference", propOrder = {
    "waistCircumference",
    "waistCircumferenceUnit",
    "date"
})
public class WaistCircumference {

    @XmlElement(name = "WaistCircumference", required = true)
    protected String waistCircumference;
    @XmlElement(name = "WaistCircumferenceUnit", required = true)
    protected String waistCircumferenceUnit;
    @XmlElement(name = "Date", required = true)
    @XmlSchemaType(name = "date")
    protected XMLGregorianCalendar date;

    public String getWaistCircumference() {
        return waistCircumference;
    }

    public void setWaistCircumference(String value) {
        this.waistCircumference = value;
    }

    public String getWaistCircumferenceUnit() {
        return waistCircumferenceUnit;
    }

    public void setWaistCircumferenceUnit(String value) {
        this.waistCircumferenceUnit = value;
    }

    public XMLGregorianCalendar getDate() {
        return date;
    }

    public void setDate(XMLGregorianCalendar value) {
        this.date = value;
    }

}
