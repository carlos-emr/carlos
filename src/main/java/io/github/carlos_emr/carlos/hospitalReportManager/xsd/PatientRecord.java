/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */

package io.github.carlos_emr.carlos.hospitalReportManager.xsd;

import java.util.ArrayList;
import java.util.List;
import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlRootElement;
import jakarta.xml.bind.annotation.XmlType;


/**
 * Everything an HRM file carries about one patient: the {@link Demographics}, the reports
 * ({@link ReportsReceived}) and the delivery details ({@link TransactionInformation}).
 */
@XmlAccessorType(XmlAccessType.FIELD)
@XmlType(name = "", propOrder = {
    "demographics",
    "reportsReceived",
    "transactionInformation"
})
@XmlRootElement(name = "PatientRecord", namespace = "cds")
public class PatientRecord {

    @XmlElement(name = "Demographics", namespace = "cds", required = true)
    protected Demographics demographics;
    @XmlElement(name = "ReportsReceived", namespace = "cds")
    protected List<ReportsReceived> reportsReceived;
    @XmlElement(name = "TransactionInformation", namespace = "cds")
    protected List<TransactionInformation> transactionInformation;

    public Demographics getDemographics() {
        return demographics;
    }

    public void setDemographics(Demographics value) {
        this.demographics = value;
    }

    /**
     * Returns the live list of these elements, created on first use. There is no setter: change the
     * list itself.
     */
    public List<ReportsReceived> getReportsReceived() {
        if (reportsReceived == null) {
            reportsReceived = new ArrayList<>();
        }
        return this.reportsReceived;
    }

    /**
     * Returns the live list of these elements, created on first use. There is no setter: change the
     * list itself.
     */
    public List<TransactionInformation> getTransactionInformation() {
        if (transactionInformation == null) {
            transactionInformation = new ArrayList<>();
        }
        return this.transactionInformation;
    }

}
