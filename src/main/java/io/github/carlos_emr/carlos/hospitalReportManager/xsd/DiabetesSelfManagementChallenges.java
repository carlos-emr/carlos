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
 * Challenges to diabetes self-management: a code, the challenges identified and the date.
 *
 * <p>An HRM file never contains this type: xjc generates it because the shared data-type schema
 * declares it.
 */
@XmlAccessorType(XmlAccessType.FIELD)
@XmlType(name = "diabetesSelfManagementChallenges", propOrder = {
    "codeValue",
    "challengesIdentified",
    "date"
})
public class DiabetesSelfManagementChallenges {

    @XmlElement(name = "CodeValue", required = true)
    protected String codeValue;
    @XmlElement(name = "ChallengesIdentified", required = true)
    @XmlJavaTypeAdapter(CollapsedStringAdapter.class)
    @XmlSchemaType(name = "token")
    protected String challengesIdentified;
    @XmlElement(name = "Date", required = true)
    @XmlSchemaType(name = "date")
    protected XMLGregorianCalendar date;

    public String getCodeValue() {
        return codeValue;
    }

    public void setCodeValue(String value) {
        this.codeValue = value;
    }

    public String getChallengesIdentified() {
        return challengesIdentified;
    }

    public void setChallengesIdentified(String value) {
        this.challengesIdentified = value;
    }

    public XMLGregorianCalendar getDate() {
        return date;
    }

    public void setDate(XMLGregorianCalendar value) {
        this.date = value;
    }

}
