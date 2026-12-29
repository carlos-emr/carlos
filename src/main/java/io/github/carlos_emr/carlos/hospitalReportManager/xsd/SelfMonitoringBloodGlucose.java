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
import jakarta.xml.bind.annotation.adapters.CollapsedStringAdapter;
import jakarta.xml.bind.annotation.adapters.XmlJavaTypeAdapter;


/**
 * Whether the patient monitors their own blood glucose, and the date.
 *
 * <p>An HRM file never contains this type: xjc generates it because the shared data-type schema
 * declares it.
 */
@XmlAccessorType(XmlAccessType.FIELD)
@XmlType(name = "selfMonitoringBloodGlucose", propOrder = {
    "selfMonitoring",
    "date"
})
public class SelfMonitoringBloodGlucose {

    @XmlElement(name = "SelfMonitoring", required = true)
    @XmlJavaTypeAdapter(CollapsedStringAdapter.class)
    @XmlSchemaType(name = "token")
    protected String selfMonitoring;
    @XmlElement(name = "Date", required = true)
    @XmlSchemaType(name = "date")
    protected XMLGregorianCalendar date;

    public String getSelfMonitoring() {
        return selfMonitoring;
    }

    public void setSelfMonitoring(String value) {
        this.selfMonitoring = value;
    }

    public XMLGregorianCalendar getDate() {
        return date;
    }

    public void setDate(XMLGregorianCalendar value) {
        this.date = value;
    }

}
