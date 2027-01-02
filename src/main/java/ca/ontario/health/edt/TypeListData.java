/*
 * SPDX-License-Identifier: GPL-3.0-or-later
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
 * CARLOS under the GNU General Public License, version 3 or (at your option)
 * any later version, WITHOUT ANY WARRANTY.
 */
package ca.ontario.health.edt;

import java.io.Serial;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlType;
import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;

@XmlAccessorType(XmlAccessType.FIELD)
@XmlType(name = "typeListData", propOrder = { "access", "descriptionEn", "descriptionFr", "groupRequired", "resourceType", "result", "csns" })
public class TypeListData implements Serializable
{
    @Serial
    private static final long serialVersionUID = 1L;

    @XmlElement(required = true)
    protected ResourceAccess access;
    @XmlElement(required = true)
    protected String descriptionEn;
    @XmlElement(required = true)
    protected String descriptionFr;
    protected boolean groupRequired;
    @XmlElement(required = true)
    protected String resourceType;
    @XmlElement(required = true)
    protected CommonResult result;
    protected List<CsnData> csns;
    
    public ResourceAccess getAccess() {
        return this.access;
    }
    
    public void setAccess(final ResourceAccess value) {
        this.access = value;
    }
    
    public String getDescriptionEn() {
        return this.descriptionEn;
    }
    
    public void setDescriptionEn(final String value) {
        this.descriptionEn = value;
    }
    
    public String getDescriptionFr() {
        return this.descriptionFr;
    }
    
    public void setDescriptionFr(final String value) {
        this.descriptionFr = value;
    }
    
    public boolean isGroupRequired() {
        return this.groupRequired;
    }
    
    public void setGroupRequired(final boolean value) {
        this.groupRequired = value;
    }
    
    public String getResourceType() {
        return this.resourceType;
    }
    
    public void setResourceType(final String value) {
        this.resourceType = value;
    }
    
    public CommonResult getResult() {
        return this.result;
    }
    
    public void setResult(final CommonResult value) {
        this.result = value;
    }
    
    public List<CsnData> getCsns() {
        if (this.csns == null) {
            this.csns = new ArrayList<CsnData>();
        }
        return this.csns;
    }
}
