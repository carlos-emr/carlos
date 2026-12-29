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
 * A date given only as precisely as the sender knows it: a year ({@code YearOnly}), a year and
 * month ({@code YearMonth}), a full date ({@code FullDate}) or a date and time ({@code DateTime}).
 * A valid file sets exactly one. Written as XML, each value takes the form of its schema type, so a
 * year-only value prints as a year.
 */
@XmlAccessorType(XmlAccessType.FIELD)
@XmlType(name = "dateFullOrPartial", propOrder = {
    "yearOnly",
    "yearMonth",
    "fullDate",
    "dateTime"
})
public class DateFullOrPartial {

    @XmlElement(name = "YearOnly")
    @XmlSchemaType(name = "gYear")
    protected XMLGregorianCalendar yearOnly;
    @XmlElement(name = "YearMonth")
    @XmlSchemaType(name = "gYearMonth")
    protected XMLGregorianCalendar yearMonth;
    @XmlElement(name = "FullDate")
    @XmlSchemaType(name = "date")
    protected XMLGregorianCalendar fullDate;
    @XmlElement(name = "DateTime")
    @XmlSchemaType(name = "dateTime")
    protected XMLGregorianCalendar dateTime;

    public XMLGregorianCalendar getYearOnly() {
        return yearOnly;
    }

    public void setYearOnly(XMLGregorianCalendar value) {
        this.yearOnly = value;
    }

    public XMLGregorianCalendar getYearMonth() {
        return yearMonth;
    }

    public void setYearMonth(XMLGregorianCalendar value) {
        this.yearMonth = value;
    }

    public XMLGregorianCalendar getFullDate() {
        return fullDate;
    }

    public void setFullDate(XMLGregorianCalendar value) {
        this.fullDate = value;
    }

    public XMLGregorianCalendar getDateTime() {
        return dateTime;
    }

    public void setDateTime(XMLGregorianCalendar value) {
        this.dateTime = value;
    }

}
