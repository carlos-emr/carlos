/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 *
 * JAX-WS/JAXB binding code for the Ontario Ministry of Health Electronic
 * Business Services (EBS) web services.
 * Namespace: http://ebs.health.ontario.ca/
 * Its names and structure follow the Ministry's published interface
 * (snapshot: archive/config/MCEDT-WSDL-SNAPSHOT/). No copyright is claimed
 * in this file.
 *
 * It reached CARLOS as compiled code in the OSCAR EMR distribution (the
 * org.oscarehr.integration.ebs stub jars of 2014) and is distributed with
 * CARLOS under the GNU General Public License, version 2 or (at your option)
 * any later version, WITHOUT ANY WARRANTY.
 */
package ca.ontario.health.ebs;

import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlType;
import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;

@XmlAccessorType(XmlAccessType.FIELD)
@XmlType(name = "ebs_header", propOrder = { "softwareConformanceKey", "auditId" })
public class EbsHeader
{
    @XmlElement(name = "SoftwareConformanceKey", required = true)
    protected String softwareConformanceKey;
    @XmlElement(name = "AuditId", required = true)
    protected String auditId;
    
    public String getSoftwareConformanceKey() {
        return this.softwareConformanceKey;
    }
    
    public void setSoftwareConformanceKey(final String value) {
        this.softwareConformanceKey = value;
    }
    
    public String getAuditId() {
        return this.auditId;
    }
    
    public void setAuditId(final String value) {
        this.auditId = value;
    }
}
