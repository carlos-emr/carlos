/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.mds.viewmodel;

/**
 * Immutable Java 25 ViewModel for the scriptlet-free {@code /WEB-INF/jsp/oscarMDS/Index.jsp} shell.
 *
 * @since 2026-12-18
 */
public record InboxIndexViewModel(
        String providerNo,
        String searchProviderNo,
        String demographicNo,
        String ackStatus,
        String abnormalStatus,
        String patientFirstName,
        String patientLastName,
        String patientHealthNumber,
        String startDate,
        String endDate,
        int selectedCategory,
        String selectedCategoryPatient,
        String selectedCategoryType,
        String abnormalStatusCode,
        Boolean isListViewParam,
        boolean inboxDocumentsIncomplete,
        boolean legacyDocumentUploadEnabled,
        boolean britishColumbiaBillingRegion,
        String baseHref,
        String lnameParam,
        String fnameParam,
        String hnumParam) {

    public InboxIndexViewModel {
        providerNo = providerNo == null ? "" : providerNo;
        searchProviderNo = searchProviderNo == null ? "" : searchProviderNo;
        ackStatus = ackStatus == null ? "" : ackStatus;
        abnormalStatus = abnormalStatus == null ? "all" : abnormalStatus;
        patientFirstName = patientFirstName == null ? "" : patientFirstName;
        patientLastName = patientLastName == null ? "" : patientLastName;
        patientHealthNumber = patientHealthNumber == null ? "" : patientHealthNumber;
        startDate = startDate == null ? "" : startDate;
        endDate = endDate == null ? "" : endDate;
        selectedCategoryPatient = selectedCategoryPatient == null ? "" : selectedCategoryPatient;
        selectedCategoryType = selectedCategoryType == null ? "" : selectedCategoryType;
        abnormalStatusCode = abnormalStatusCode == null ? "L" : abnormalStatusCode;
        baseHref = baseHref == null ? "" : baseHref;
    }

    public String getProviderNo() {
        return providerNo;
    }

    public String getSearchProviderNo() {
        return searchProviderNo;
    }

    public String getDemographicNo() {
        return demographicNo;
    }

    public String getAckStatus() {
        return ackStatus;
    }

    public String getAbnormalStatus() {
        return abnormalStatus;
    }

    public String getPatientFirstName() {
        return patientFirstName;
    }

    public String getPatientLastName() {
        return patientLastName;
    }

    public String getPatientHealthNumber() {
        return patientHealthNumber;
    }

    public String getStartDate() {
        return startDate;
    }

    public String getEndDate() {
        return endDate;
    }

    public int getSelectedCategory() {
        return selectedCategory;
    }

    public String getSelectedCategoryPatient() {
        return selectedCategoryPatient;
    }

    public String getSelectedCategoryType() {
        return selectedCategoryType;
    }

    public String getAbnormalStatusCode() {
        return abnormalStatusCode;
    }

    public Boolean getIsListViewParam() {
        return isListViewParam;
    }

    public boolean isInboxDocumentsIncomplete() {
        return inboxDocumentsIncomplete;
    }

    public boolean isLegacyDocumentUploadEnabled() {
        return legacyDocumentUploadEnabled;
    }

    public boolean isBritishColumbiaBillingRegion() {
        return britishColumbiaBillingRegion;
    }

    public String getBaseHref() {
        return baseHref;
    }

    public String getLnameParam() {
        return lnameParam;
    }

    public String getFnameParam() {
        return fnameParam;
    }

    public String getHnumParam() {
        return hnumParam;
    }
}
