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
 * A weight measurement with its unit and date.
 *
 * <p>An HRM file never contains this type: xjc generates it because the shared data-type schema
 * declares it.
 */
@XmlAccessorType(XmlAccessType.FIELD)
@XmlType(name = "weight", propOrder = {
    "weight",
    "weightUnit",
    "date"
})
public class Weight {

    @XmlElement(name = "Weight", required = true)
    protected String weight;
    @XmlElement(name = "WeightUnit", required = true)
    protected String weightUnit;
    @XmlElement(name = "Date", required = true)
    @XmlSchemaType(name = "date")
    protected XMLGregorianCalendar date;

    public String getWeight() {
        return weight;
    }

    public void setWeight(String value) {
        this.weight = value;
    }

    public String getWeightUnit() {
        return weightUnit;
    }

    public void setWeightUnit(String value) {
        this.weightUnit = value;
    }

    public XMLGregorianCalendar getDate() {
        return date;
    }

    public void setDate(XMLGregorianCalendar value) {
        this.date = value;
    }

}
