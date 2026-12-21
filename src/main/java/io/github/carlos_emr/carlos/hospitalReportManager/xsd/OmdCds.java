/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */

package io.github.carlos_emr.carlos.hospitalReportManager.xsd;

import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlRootElement;
import jakarta.xml.bind.annotation.XmlType;


/**
 * The root element of an HRM file, holding one {@link PatientRecord}. HRM readers create their JAXB
 * context from this class.
 */
@XmlAccessorType(XmlAccessType.FIELD)
@XmlType(name = "", propOrder = {
    "patientRecord"
})
@XmlRootElement(name = "OmdCds", namespace = "cds")
public class OmdCds {

    @XmlElement(name = "PatientRecord", namespace = "cds", required = true)
    protected PatientRecord patientRecord;

    public PatientRecord getPatientRecord() {
        return patientRecord;
    }

    public void setPatientRecord(PatientRecord value) {
        this.patientRecord = value;
    }

}
