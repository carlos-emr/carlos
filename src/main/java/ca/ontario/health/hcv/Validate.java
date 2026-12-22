/*
 * SPDX-License-Identifier: GPL-2.0-or-later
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
 * CARLOS under the GNU General Public License, version 2 or (at your option)
 * any later version, WITHOUT ANY WARRANTY.
 */
package ca.ontario.health.hcv;

import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlType;
import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;

@XmlAccessorType(XmlAccessType.FIELD)
@XmlType(name = "validate", propOrder = { "requests", "locale" })
public class Validate
{
    @XmlElement(required = true)
    protected Requests requests;
    protected String locale;
    
    public Requests getRequests() {
        return this.requests;
    }
    
    public void setRequests(final Requests value) {
        this.requests = value;
    }
    
    public String getLocale() {
        return this.locale;
    }
    
    public void setLocale(final String value) {
        this.locale = value;
    }
}
