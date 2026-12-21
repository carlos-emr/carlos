package io.github.carlos_emr.carlos.hospitalReportManager.xsd;

import jakarta.xml.bind.annotation.XmlEnum;
import jakarta.xml.bind.annotation.XmlEnumValue;
import jakarta.xml.bind.annotation.XmlType;


/**
 * HISCA - Stakeholder Client Data Set v1.0
 * 
 * <p>Java class for personNameSuffixCode</p>.
 * 
 * <p>The following schema fragment specifies the expected content contained within this class.</p>
 * <pre>{@code
 * <simpleType name="personNameSuffixCode">
 *   <restriction base="{http://www.w3.org/2001/XMLSchema}string">
 *     <maxLength value="3"/>
 *     <enumeration value="Jr"/>
 *     <enumeration value="Sr"/>
 *     <enumeration value="II"/>
 *     <enumeration value="III"/>
 *     <enumeration value="IV"/>
 *   </restriction>
 * </simpleType>
 * }</pre>
 * 
 */
@XmlType(name = "personNameSuffixCode")
@XmlEnum
public enum PersonNameSuffixCode {

    @XmlEnumValue("Jr")
    JR("Jr"),
    @XmlEnumValue("Sr")
    SR("Sr"),
    II("II"),
    III("III"),
    IV("IV");
    private final String value;

    PersonNameSuffixCode(String v) {
        value = v;
    }

    /**
     * Gets the value associated to the enum constant.
     * 
     * @return
     *     The value linked to the enum.
     */
    public String value() {
        return value;
    }

    /**
     * Gets the enum associated to the value passed as parameter.
     * 
     * @param v
     *     The value to get the enum from.
     * @return
     *     The enum which corresponds to the value, if it exists.
     * @throws IllegalArgumentException
     *     If no value matches in the enum declaration.
     */
    public static PersonNameSuffixCode fromValue(String v) {
        for (PersonNameSuffixCode c: PersonNameSuffixCode.values()) {
            if (c.value.equals(v)) {
                return c;
            }
        }
        throw new IllegalArgumentException(v);
    }

}
