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

import java.util.ArrayList;
import java.util.List;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlType;
import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;

@XmlAccessorType(XmlAccessType.FIELD)
@XmlType(name = "hcvRequest", propOrder = { "healthNumber", "versionCode", "feeServiceCodes" })
public class HcvRequest
{
    @XmlElement(required = true)
    protected String healthNumber;
    @XmlElement(required = true)
    protected String versionCode;
    @XmlElement(nillable = true)
    protected List<String> feeServiceCodes;
    
    public String getHealthNumber() {
        return this.healthNumber;
    }
    
    public void setHealthNumber(final String value) {
        this.healthNumber = value;
    }
    
    public String getVersionCode() {
        return this.versionCode;
    }
    
    public void setVersionCode(final String value) {
        this.versionCode = value;
    }
    
    public List<String> getFeeServiceCodes() {
        if (this.feeServiceCodes == null) {
            this.feeServiceCodes = new ArrayList<String>();
        }
        return this.feeServiceCodes;
    }
}
