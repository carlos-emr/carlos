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
import jakarta.xml.bind.annotation.XmlSchemaType;
import jakarta.xml.bind.annotation.XmlType;
import jakarta.xml.bind.annotation.adapters.CollapsedStringAdapter;
import jakarta.xml.bind.annotation.adapters.XmlJavaTypeAdapter;


/**
 * Data elements that fit no other part of the schema, each with a name, description, data type and
 * content.
 *
 * <p>An HRM file never contains this type: xjc generates it because the shared data-type schema
 * declares it.
 */
@XmlAccessorType(XmlAccessType.FIELD)
@XmlType(name = "residualInformation", propOrder = {
    "dataElement"
})
public class ResidualInformation {

    @XmlElement(name = "DataElement", required = true)
    protected List<ResidualInformation.DataElement> dataElement;

    /**
     * Returns the live list of these elements, created on first use. There is no setter: change the
     * list itself.
     */
    public List<ResidualInformation.DataElement> getDataElement() {
        if (dataElement == null) {
            dataElement = new ArrayList<>();
        }
        return this.dataElement;
    }


    /**
     * One data element: its name, description, data type and content.
     */
    @XmlAccessorType(XmlAccessType.FIELD)
    @XmlType(name = "", propOrder = {
        "name",
        "description",
        "dataType",
        "content"
    })
    public static class DataElement {

        @XmlElement(name = "Name", required = true)
        @XmlJavaTypeAdapter(CollapsedStringAdapter.class)
        @XmlSchemaType(name = "token")
        protected String name;
        @XmlElement(name = "Description")
        protected String description;
        @XmlElement(name = "DataType", required = true)
        @XmlJavaTypeAdapter(CollapsedStringAdapter.class)
        @XmlSchemaType(name = "token")
        protected String dataType;
        @XmlElement(name = "Content", required = true)
        @XmlJavaTypeAdapter(CollapsedStringAdapter.class)
        @XmlSchemaType(name = "token")
        protected String content;

        public String getName() {
            return name;
        }

        public void setName(String value) {
            this.name = value;
        }

        public String getDescription() {
            return description;
        }

        public void setDescription(String value) {
            this.description = value;
        }

        public String getDataType() {
            return dataType;
        }

        public void setDataType(String value) {
            this.dataType = value;
        }

        public String getContent() {
            return content;
        }

        public void setContent(String value) {
            this.content = value;
        }

    }

}
