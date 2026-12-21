package io.github.carlos_emr.carlos.hospitalReportManager.xsd;

import jakarta.xml.bind.annotation.XmlEnum;
import jakarta.xml.bind.annotation.XmlType;


/**
 * 
 * 
 * <p>Java class for propertyOfOffendingAgent</p>.
 * 
 * <p>The following schema fragment specifies the expected content contained within this class.</p>
 * <pre>{@code
 * <simpleType name="propertyOfOffendingAgent">
 *   <restriction base="{http://www.w3.org/2001/XMLSchema}token">
 *     <maxLength value="2"/>
 *     <enumeration value="DR"/>
 *     <enumeration value="ND"/>
 *     <enumeration value="UK"/>
 *   </restriction>
 * </simpleType>
 * }</pre>
 * 
 */
@XmlType(name = "propertyOfOffendingAgent")
@XmlEnum
public enum PropertyOfOffendingAgent {

    DR,
    ND,
    UK;

    public String value() {
        return name();
    }

    public static PropertyOfOffendingAgent fromValue(String v) {
        return valueOf(v);
    }

}
