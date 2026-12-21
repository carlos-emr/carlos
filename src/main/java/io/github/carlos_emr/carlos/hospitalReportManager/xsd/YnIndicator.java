/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */

package io.github.carlos_emr.carlos.hospitalReportManager.xsd;

import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlSchemaType;
import jakarta.xml.bind.annotation.XmlType;
import jakarta.xml.bind.annotation.adapters.CollapsedStringAdapter;
import jakarta.xml.bind.annotation.adapters.XmlJavaTypeAdapter;


/**
 * A yes or no answer, given as a boolean or as a text code.
 *
 * <p>An HRM file never contains this type: xjc generates it because the shared data-type schema
 * declares it.
 */
@XmlAccessorType(XmlAccessType.FIELD)
@XmlType(name = "ynIndicator", propOrder = {
    "ynIndicatorsimple",
    "_boolean"
})
public class YnIndicator {

    @XmlJavaTypeAdapter(CollapsedStringAdapter.class)
    @XmlSchemaType(name = "token")
    protected String ynIndicatorsimple;
    @XmlElement(name = "boolean")
    protected Boolean _boolean;

    public String getYnIndicatorsimple() {
        return ynIndicatorsimple;
    }

    public void setYnIndicatorsimple(String value) {
        this.ynIndicatorsimple = value;
    }

    public Boolean isBoolean() {
        return _boolean;
    }

    public void setBoolean(Boolean value) {
        this._boolean = value;
    }

}
