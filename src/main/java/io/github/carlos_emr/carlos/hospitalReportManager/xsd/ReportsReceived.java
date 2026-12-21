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
import jakarta.xml.bind.annotation.XmlSchemaType;
import jakarta.xml.bind.annotation.XmlType;
import jakarta.xml.bind.annotation.adapters.CollapsedStringAdapter;
import jakarta.xml.bind.annotation.adapters.XmlJavaTypeAdapter;


/**
 * One report delivered by HRM: its format and content, class and subclass, the event, received and
 * reviewed dates, the author, the sending facility and its report number, details of accompanying
 * observations ({@link OBRContent}) and the result status.
 */
@XmlAccessorType(XmlAccessType.FIELD)
@XmlType(name = "", propOrder = {
    "media",
    "format",
    "fileExtensionAndVersion",
    "content",
    "clazz",
    "subClass",
    "eventDateTime",
    "receivedDateTime",
    "reviewedDateTime",
    "authorPhysician",
    "reviewingOHIPPhysicianId",
    "sendingFacility",
    "sendingFacilityReportNumber",
    "obrContent",
    "resultStatus"
})
@XmlRootElement(name = "ReportsReceived", namespace = "cds")
public class ReportsReceived {

    @XmlElement(name = "Media", namespace = "cds")
    @XmlSchemaType(name = "token")
    protected ReportMedia media;
    @XmlElement(name = "Format", namespace = "cds")
    @XmlSchemaType(name = "token")
    protected ReportFormat format;
    @XmlElement(name = "FileExtensionAndVersion", namespace = "cds", required = true)
    protected String fileExtensionAndVersion;
    @XmlElement(name = "Content", namespace = "cds")
    protected ReportContent content;
    @XmlElement(name = "Class", namespace = "cds")
    @XmlSchemaType(name = "token")
    protected ReportClass clazz;
    @XmlElement(name = "SubClass", namespace = "cds")
    protected String subClass;
    @XmlElement(name = "EventDateTime", namespace = "cds")
    protected DateFullOrPartial eventDateTime;
    @XmlElement(name = "ReceivedDateTime", namespace = "cds")
    protected DateFullOrPartial receivedDateTime;
    @XmlElement(name = "ReviewedDateTime", namespace = "cds")
    protected DateFullOrPartial reviewedDateTime;
    @XmlElement(name = "AuthorPhysician", namespace = "cds")
    protected PersonNameSimple authorPhysician;
    @XmlElement(name = "ReviewingOHIPPhysicianId", namespace = "cds")
    @XmlJavaTypeAdapter(CollapsedStringAdapter.class)
    @XmlSchemaType(name = "token")
    protected String reviewingOHIPPhysicianId;
    @XmlElement(name = "SendingFacility", namespace = "cds")
    @XmlJavaTypeAdapter(CollapsedStringAdapter.class)
    protected String sendingFacility;
    @XmlElement(name = "SendingFacilityReportNumber", namespace = "cds")
    protected String sendingFacilityReportNumber;
    @XmlElement(name = "OBRContent", namespace = "cds")
    protected List<ReportsReceived.OBRContent> obrContent;
    @XmlElement(name = "ResultStatus", namespace = "cds")
    protected String resultStatus;

    public ReportMedia getMedia() {
        return media;
    }

    public void setMedia(ReportMedia value) {
        this.media = value;
    }

    public ReportFormat getFormat() {
        return format;
    }

    public void setFormat(ReportFormat value) {
        this.format = value;
    }

    public String getFileExtensionAndVersion() {
        return fileExtensionAndVersion;
    }

    public void setFileExtensionAndVersion(String value) {
        this.fileExtensionAndVersion = value;
    }

    public ReportContent getContent() {
        return content;
    }

    public void setContent(ReportContent value) {
        this.content = value;
    }

    public ReportClass getClazz() {
        return clazz;
    }

    public void setClazz(ReportClass value) {
        this.clazz = value;
    }

    public String getSubClass() {
        return subClass;
    }

    public void setSubClass(String value) {
        this.subClass = value;
    }

    public DateFullOrPartial getEventDateTime() {
        return eventDateTime;
    }

    public void setEventDateTime(DateFullOrPartial value) {
        this.eventDateTime = value;
    }

    public DateFullOrPartial getReceivedDateTime() {
        return receivedDateTime;
    }

    public void setReceivedDateTime(DateFullOrPartial value) {
        this.receivedDateTime = value;
    }

    public DateFullOrPartial getReviewedDateTime() {
        return reviewedDateTime;
    }

    public void setReviewedDateTime(DateFullOrPartial value) {
        this.reviewedDateTime = value;
    }

    public PersonNameSimple getAuthorPhysician() {
        return authorPhysician;
    }

    public void setAuthorPhysician(PersonNameSimple value) {
        this.authorPhysician = value;
    }

    public String getReviewingOHIPPhysicianId() {
        return reviewingOHIPPhysicianId;
    }

    public void setReviewingOHIPPhysicianId(String value) {
        this.reviewingOHIPPhysicianId = value;
    }

    public String getSendingFacility() {
        return sendingFacility;
    }

    public void setSendingFacility(String value) {
        this.sendingFacility = value;
    }

    public String getSendingFacilityReportNumber() {
        return sendingFacilityReportNumber;
    }

    public void setSendingFacilityReportNumber(String value) {
        this.sendingFacilityReportNumber = value;
    }

    /**
     * Returns the live list of these elements, created on first use. There is no setter: change the
     * list itself.
     */
    public List<ReportsReceived.OBRContent> getOBRContent() {
        if (obrContent == null) {
            obrContent = new ArrayList<>();
        }
        return this.obrContent;
    }

    public String getResultStatus() {
        return resultStatus;
    }

    public void setResultStatus(String value) {
        this.resultStatus = value;
    }


    /**
     * One observation that accompanies a report: its subclass, mnemonic, description and
     * observation date. The name comes from the HL7 OBR (observation request) segment.
     */
    @XmlAccessorType(XmlAccessType.FIELD)
    @XmlType(name = "", propOrder = {
        "accompanyingSubClass",
        "accompanyingMnemonic",
        "accompanyingDescription",
        "observationDateTime"
    })
    public static class OBRContent {

        @XmlElement(name = "AccompanyingSubClass", namespace = "cds")
        protected String accompanyingSubClass;
        @XmlElement(name = "AccompanyingMnemonic", namespace = "cds")
        protected String accompanyingMnemonic;
        @XmlElement(name = "AccompanyingDescription", namespace = "cds")
        protected String accompanyingDescription;
        @XmlElement(name = "ObservationDateTime", namespace = "cds")
        protected DateFullOrPartial observationDateTime;

        public String getAccompanyingSubClass() {
            return accompanyingSubClass;
        }

        public void setAccompanyingSubClass(String value) {
            this.accompanyingSubClass = value;
        }

        public String getAccompanyingMnemonic() {
            return accompanyingMnemonic;
        }

        public void setAccompanyingMnemonic(String value) {
            this.accompanyingMnemonic = value;
        }

        public String getAccompanyingDescription() {
            return accompanyingDescription;
        }

        public void setAccompanyingDescription(String value) {
            this.accompanyingDescription = value;
        }

        public DateFullOrPartial getObservationDateTime() {
            return observationDateTime;
        }

        public void setObservationDateTime(DateFullOrPartial value) {
            this.observationDateTime = value;
        }

    }

}
