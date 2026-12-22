/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */

package io.github.carlos_emr.carlos.hospitalReportManager.xsd;

import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlType;


/**
 * The body of a report: text ({@code TextContent}) or the bytes of a file ({@code Media},
 * base64-encoded in the XML).
 */
@XmlAccessorType(XmlAccessType.FIELD)
@XmlType(name = "reportContent", propOrder = {
    "textContent",
    "media"
})
public class ReportContent {

    @XmlElement(name = "TextContent")
    protected String textContent;
    @XmlElement(name = "Media")
    protected byte[] media;

    public String getTextContent() {
        return textContent;
    }

    public void setTextContent(String value) {
        this.textContent = value;
    }

    public byte[] getMedia() {
        return media;
    }

    public void setMedia(byte[] value) {
        this.media = value;
    }

}
