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
 * Delivery details for an HRM file: the message's unique ID, the ID of the user it is delivered to,
 * and the provider's name.
 */
@XmlAccessorType(XmlAccessType.FIELD)
@XmlType(name = "", propOrder = {
    "messageUniqueID",
    "deliverToUserID",
    "provider"
})
@XmlRootElement(name = "TransactionInformation", namespace = "cds")
public class TransactionInformation {

    @XmlElement(name = "MessageUniqueID", namespace = "cds", required = true)
    protected String messageUniqueID;
    @XmlElement(name = "DeliverToUserID", namespace = "cds", required = true)
    protected String deliverToUserID;
    @XmlElement(name = "Provider", namespace = "cds", required = true)
    protected PersonNameSimple provider;

    public String getMessageUniqueID() {
        return messageUniqueID;
    }

    public void setMessageUniqueID(String value) {
        this.messageUniqueID = value;
    }

    public String getDeliverToUserID() {
        return deliverToUserID;
    }

    public void setDeliverToUserID(String value) {
        this.deliverToUserID = value;
    }

    public PersonNameSimple getProvider() {
        return provider;
    }

    public void setProvider(PersonNameSimple value) {
        this.provider = value;
    }

}
