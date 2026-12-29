/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.demographic.cdsexport.web;

/**
 * The fields of a request to {@link SubmitCdsExportController}.
 *
 * @since 2026-12-29
 */
public class SubmitCdsExportForm {

    private String submissionKey;
    private String providerNo;
    private String facilityId;
    private String profile;
    private String selection;
    private String physicianNos;
    private String patientNos;
    private String categories;
    private String recipientId;
    private String auditPlanId;

    public void setSubmissionKey(String value) {
        submissionKey = value;
    }

    public void setProviderNo(String value) {
        providerNo = value;
    }

    public void setFacilityId(String value) {
        facilityId = value;
    }

    public void setProfile(String value) {
        profile = value;
    }

    public void setSelection(String value) {
        selection = value;
    }

    public void setPhysicianNos(String value) {
        physicianNos = value;
    }

    public void setPatientNos(String value) {
        patientNos = value;
    }

    public void setCategories(String value) {
        categories = value;
    }

    public void setRecipientId(String value) {
        recipientId = value;
    }

    public void setAuditPlanId(String value) {
        auditPlanId = value;
    }

    public String getAuditPlanId() {
        return auditPlanId;
    }

    public String getCategories() {
        return categories;
    }

    public String getFacilityId() {
        return facilityId;
    }

    public String getPatientNos() {
        return patientNos;
    }

    public String getPhysicianNos() {
        return physicianNos;
    }

    public String getProfile() {
        return profile;
    }

    public String getProviderNo() {
        return providerNo;
    }

    public String getRecipientId() {
        return recipientId;
    }

    public String getSelection() {
        return selection;
    }

    public String getSubmissionKey() {
        return submissionKey;
    }
}
