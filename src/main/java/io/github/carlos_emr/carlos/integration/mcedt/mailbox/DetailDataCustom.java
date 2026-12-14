/**
 * Copyright (c) 2014-2015. KAI Innovations Inc. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.integration.mcedt.mailbox;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigInteger;
import java.util.Comparator;

import javax.xml.datatype.DatatypeFactory;
import javax.xml.datatype.XMLGregorianCalendar;

import ca.ontario.health.edt.CommonResult;
import ca.ontario.health.edt.ResourceStatus;

public class DetailDataCustom implements Serializable {
    @Serial
    private static final long serialVersionUID = 1L;

    // A session can be restored with a different JAXB calendar implementation.
    private String createTimestamp;
    protected String description;
    protected String resourceType;
    private String modifyTimestamp;
    protected BigInteger resourceID;
    protected CommonResult result;
    protected ResourceStatus status;
    protected String downloadStatus;
    protected String serviceId;

    public XMLGregorianCalendar getCreateTimestamp() {
        return parseTimestamp(createTimestamp);
    }

    public void setCreateTimestamp(XMLGregorianCalendar createTimestamp) {
        this.createTimestamp = createTimestamp == null ? null : createTimestamp.toXMLFormat();
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getResourceType() {
        return resourceType;
    }

    public void setResourceType(String resourceType) {
        this.resourceType = resourceType;
    }

    public XMLGregorianCalendar getModifyTimestamp() {
        return parseTimestamp(modifyTimestamp);
    }

    public void setModifyTimestamp(XMLGregorianCalendar modifyTimestamp) {
        this.modifyTimestamp = modifyTimestamp == null ? null : modifyTimestamp.toXMLFormat();
    }

    private static XMLGregorianCalendar parseTimestamp(String timestamp) {
        return timestamp == null ? null : DatatypeFactory.newDefaultInstance().newXMLGregorianCalendar(timestamp);
    }

    public BigInteger getResourceID() {
        return resourceID;
    }

    public void setResourceID(BigInteger resourceID) {
        this.resourceID = resourceID;
    }

    public CommonResult getResult() {
        return result;
    }

    public void setResult(CommonResult result) {
        this.result = result;
    }

    public ResourceStatus getStatus() {
        return status;
    }

    public void setStatus(ResourceStatus status) {
        this.status = status;
    }

    public String getDownloadStatus() {
        return downloadStatus;
    }

    public void setDownloadStatus(String downloadStatus) {
        this.downloadStatus = downloadStatus;
    }

    public String getServiceId() {
        return serviceId;
    }

    public void setServiceId(String serviceId) {
        this.serviceId = serviceId;
    }


    public static final Comparator<DetailDataCustom> ResourceIdComparator =
            Comparator.comparing(DetailDataCustom::getResourceID);

}
