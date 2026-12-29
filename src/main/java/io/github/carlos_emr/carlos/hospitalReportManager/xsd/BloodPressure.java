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
 * A blood pressure reading: the systolic and diastolic values, their unit and the date.
 *
 * <p>An HRM file never contains this type: xjc generates it because the shared data-type schema
 * declares it.
 */
@XmlAccessorType(XmlAccessType.FIELD)
@XmlType(name = "bloodPressure", propOrder = {
    "systolicBP",
    "diastolicBP",
    "bpUnit",
    "date"
})
public class BloodPressure {

    @XmlElement(name = "SystolicBP", required = true)
    protected String systolicBP;
    @XmlElement(name = "DiastolicBP", required = true)
    protected String diastolicBP;
    @XmlElement(name = "BPUnit", required = true)
    protected String bpUnit;
    @XmlElement(name = "Date", required = true)
    @XmlSchemaType(name = "date")
    protected XMLGregorianCalendar date;

    public String getSystolicBP() {
        return systolicBP;
    }

    public void setSystolicBP(String value) {
        this.systolicBP = value;
    }

    public String getDiastolicBP() {
        return diastolicBP;
    }

    public void setDiastolicBP(String value) {
        this.diastolicBP = value;
    }

    public String getBPUnit() {
        return bpUnit;
    }

    public void setBPUnit(String value) {
        this.bpUnit = value;
    }

    public XMLGregorianCalendar getDate() {
        return date;
    }

    public void setDate(XMLGregorianCalendar value) {
        this.date = value;
    }

}
