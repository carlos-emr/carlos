/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * JAX-WS/JAXB binding code for the Ontario Ministry of Health Electronic
 * Business Services (EBS) web services.
 * Namespace: http://hcv.health.ontario.ca/
 * Its names and structure follow the Ministry's published interface
 * (snapshot: archive/config/MCEDT-WSDL-SNAPSHOT/). No copyright is claimed
 * in this file.
 *
 * It reached CARLOS as compiled code in the OSCAR EMR distribution (the
 * org.oscarehr.integration.ebs stub jars of 2014) and is distributed with
 * CARLOS under the GNU General Public License, version 3 or (at your option)
 * any later version, WITHOUT ANY WARRANTY.
 */
package ca.ontario.health.hcv;

import jakarta.xml.bind.annotation.XmlSchemaType;
import javax.xml.datatype.XMLGregorianCalendar;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlType;
import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;

@XmlAccessorType(XmlAccessType.FIELD)
@XmlType(name = "feeServiceDetails", propOrder = { "feeServiceCode", "feeServiceDate", "feeServiceResponseCode", "feeServiceResponseDescription" })
public class FeeServiceDetails
{
    @XmlElement(required = true)
    protected String feeServiceCode;
    @XmlSchemaType(name = "dateTime")
    protected XMLGregorianCalendar feeServiceDate;
    @XmlElement(required = true)
    protected String feeServiceResponseCode;
    @XmlElement(required = true)
    protected String feeServiceResponseDescription;
    
    public String getFeeServiceCode() {
        return this.feeServiceCode;
    }
    
    public void setFeeServiceCode(final String value) {
        this.feeServiceCode = value;
    }
    
    public XMLGregorianCalendar getFeeServiceDate() {
        return this.feeServiceDate;
    }
    
    public void setFeeServiceDate(final XMLGregorianCalendar value) {
        this.feeServiceDate = value;
    }
    
    public String getFeeServiceResponseCode() {
        return this.feeServiceResponseCode;
    }
    
    public void setFeeServiceResponseCode(final String value) {
        this.feeServiceResponseCode = value;
    }
    
    public String getFeeServiceResponseDescription() {
        return this.feeServiceResponseDescription;
    }
    
    public void setFeeServiceResponseDescription(final String value) {
        this.feeServiceResponseDescription = value;
    }
}
