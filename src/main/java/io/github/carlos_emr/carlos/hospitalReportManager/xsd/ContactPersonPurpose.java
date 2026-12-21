package io.github.carlos_emr.carlos.hospitalReportManager.xsd;

import jakarta.xml.bind.annotation.XmlEnum;
import jakarta.xml.bind.annotation.XmlType;


/**
 * 
 * 
 * <p>Java class for contactPersonPurpose</p>.
 * 
 * <p>The following schema fragment specifies the expected content contained within this class.</p>
 * <pre>{@code
 * <simpleType name="contactPersonPurpose">
 *   <restriction base="{http://www.w3.org/2001/XMLSchema}string">
 *     <maxLength value="2"/>
 *     <enumeration value="EC"/>
 *     <enumeration value="NK"/>
 *     <enumeration value="AS"/>
 *     <enumeration value="CG"/>
 *     <enumeration value="PA"/>
 *     <enumeration value="IN"/>
 *     <enumeration value="GT"/>
 *     <enumeration value="O"/>
 *   </restriction>
 * </simpleType>
 * }</pre>
 * 
 */
@XmlType(name = "contactPersonPurpose")
@XmlEnum
public enum ContactPersonPurpose {

    EC,
    NK,
    AS,
    CG,
    PA,
    IN,
    GT,
    O;

    public String value() {
        return name();
    }

    public static ContactPersonPurpose fromValue(String v) {
        return valueOf(v);
    }

}
