package io.github.carlos_emr.carlos.hospitalReportManager.xsd;

import jakarta.xml.bind.annotation.XmlEnum;
import jakarta.xml.bind.annotation.XmlType;


/**
 * 
 * 
 * <p>Java class for personStatus</p>.
 * 
 * <p>The following schema fragment specifies the expected content contained within this class.</p>
 * <pre>{@code
 * <simpleType name="personStatus">
 *   <restriction base="{http://www.w3.org/2001/XMLSchema}string">
 *     <maxLength value="1"/>
 *     <enumeration value="A"/>
 *     <enumeration value="I"/>
 *     <enumeration value="D"/>
 *     <enumeration value="O"/>
 *   </restriction>
 * </simpleType>
 * }</pre>
 * 
 */
@XmlType(name = "personStatus")
@XmlEnum
public enum PersonStatus {

    A,
    I,
    D,
    O;

    public String value() {
        return name();
    }

    public static PersonStatus fromValue(String v) {
        return valueOf(v);
    }

}
