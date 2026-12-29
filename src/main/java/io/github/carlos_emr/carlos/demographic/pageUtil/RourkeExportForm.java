/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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


package io.github.carlos_emr.carlos.demographic.pageUtil;

/**
 * The fields of a request to {@link RourkeExportController}.
 *
 * @since 2026-12-29
 */
public class RourkeExportForm {

    private String patientSet;
    private String orgName;
    private String vendorId;
    private String vendorBusinessName;
    private String vendorCommonName;
    private String vendorSoftware;
    private String vendorSoftwareCommonName;
    private String vendorSoftwareVer;
    private String installDate;
    private String contactLName;
    private String contactFName;
    private String contactPhone;
    private String contactEmail;
    private String contactUserName;
    private String extractType;

    public String getPatientSet() {
        return patientSet;
    }

    public void setPatientSet(String patientSet) {
        this.patientSet = patientSet;
    }

    public String getOrgName() {
        return orgName;
    }

    public void setOrgName(String orgName) {
        this.orgName = orgName;
    }

    public String getVendorId() {
        return vendorId;
    }

    public void setVendorId(String vendorId) {
        this.vendorId = vendorId;
    }

    public String getVendorBusinessName() {
        return vendorBusinessName;
    }

    public void setVendorBusinessName(String vendorBusinessName) {
        this.vendorBusinessName = vendorBusinessName;
    }

    public String getVendorCommonName() {
        return vendorCommonName;
    }

    public void setVendorCommonName(String vendorCommonName) {
        this.vendorCommonName = vendorCommonName;
    }

    public String getVendorSoftware() {
        return vendorSoftware;
    }

    public void setVendorSoftware(String vendorSoftware) {
        this.vendorSoftware = vendorSoftware;
    }

    public String getVendorSoftwareCommonName() {
        return vendorSoftwareCommonName;
    }

    public void setVendorSoftwareCommonName(String vendorSoftwareCommonName) {
        this.vendorSoftwareCommonName = vendorSoftwareCommonName;
    }

    public String getVendorSoftwareVer() {
        return vendorSoftwareVer;
    }

    public void setVendorSoftwareVer(String vendorSoftwareVer) {
        this.vendorSoftwareVer = vendorSoftwareVer;
    }

    public String getInstallDate() {
        return installDate;
    }

    public void setInstallDate(String installDate) {
        this.installDate = installDate;
    }

    public String getContactLName() {
        return contactLName;
    }

    public void setContactLName(String contactLName) {
        this.contactLName = contactLName;
    }

    public String getContactFName() {
        return contactFName;
    }

    public void setContactFName(String contactFName) {
        this.contactFName = contactFName;
    }

    public String getContactPhone() {
        return contactPhone;
    }

    public void setContactPhone(String contactPhone) {
        this.contactPhone = contactPhone;
    }

    public String getContactEmail() {
        return contactEmail;
    }

    public void setContactEmail(String contactEmail) {
        this.contactEmail = contactEmail;
    }

    public String getContactUserName() {
        return contactUserName;
    }

    public void setContactUserName(String contactUserName) {
        this.contactUserName = contactUserName;
    }

    public String getExtractType() {
        return extractType;
    }

    public void setExtractType(String extractType) {
        this.extractType = extractType;
    }
}
