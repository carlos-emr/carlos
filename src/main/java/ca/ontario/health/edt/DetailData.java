/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 *
 * JAX-WS/JAXB binding code for the Ontario Ministry of Health Electronic
 * Business Services (EBS) web services.
 * Namespace: http://edt.health.ontario.ca/
 * Its names and structure follow the Ministry's published interface
 * (snapshot: archive/config/MCEDT-WSDL-SNAPSHOT/). No copyright is claimed
 * in this file.
 *
 * It reached CARLOS as compiled code in the OSCAR EMR distribution (the
 * org.oscarehr.integration.ebs stub jars of 2014) and is distributed with
 * CARLOS under the GNU General Public License, version 2 or (at your option)
 * any later version, WITHOUT ANY WARRANTY.
 */
package ca.ontario.health.edt;

import java.math.BigInteger;
import jakarta.xml.bind.annotation.XmlSchemaType;
import jakarta.xml.bind.annotation.XmlElement;
import javax.xml.datatype.XMLGregorianCalendar;
import jakarta.xml.bind.annotation.XmlType;
import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;

@XmlAccessorType(XmlAccessType.FIELD)
@XmlType(name = "detailData", propOrder = { "createTimestamp", "description", "resourceType", "modifyTimestamp", "resourceID", "result", "status" })
public class DetailData
{
    @XmlElement(required = true)
    @XmlSchemaType(name = "dateTime")
    protected XMLGregorianCalendar createTimestamp;
    protected String description;
    protected String resourceType;
    @XmlSchemaType(name = "dateTime")
    protected XMLGregorianCalendar modifyTimestamp;
    @XmlElement(required = true)
    protected BigInteger resourceID;
    @XmlElement(required = true)
    protected CommonResult result;
    @XmlElement(required = true)
    protected ResourceStatus status;
    
    public XMLGregorianCalendar getCreateTimestamp() {
        return this.createTimestamp;
    }
    
    public void setCreateTimestamp(final XMLGregorianCalendar value) {
        this.createTimestamp = value;
    }
    
    public String getDescription() {
        return this.description;
    }
    
    public void setDescription(final String value) {
        this.description = value;
    }
    
    public String getResourceType() {
        return this.resourceType;
    }
    
    public void setResourceType(final String value) {
        this.resourceType = value;
    }
    
    public XMLGregorianCalendar getModifyTimestamp() {
        return this.modifyTimestamp;
    }
    
    public void setModifyTimestamp(final XMLGregorianCalendar value) {
        this.modifyTimestamp = value;
    }
    
    public BigInteger getResourceID() {
        return this.resourceID;
    }
    
    public void setResourceID(final BigInteger value) {
        this.resourceID = value;
    }
    
    public CommonResult getResult() {
        return this.result;
    }
    
    public void setResult(final CommonResult value) {
        this.result = value;
    }
    
    public ResourceStatus getStatus() {
        return this.status;
    }
    
    public void setStatus(final ResourceStatus value) {
        this.status = value;
    }
}
