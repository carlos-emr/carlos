/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * Clean-Room v2 minimal Tier B ABI stub (zero legacy implementation).
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.hospitalReportManager.model;

import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Set;

@Entity
public class HRMDocument extends AbstractModel<Integer> {
    public static final int DESCRIPTION_MAX_LENGTH = 255;
    public static final Comparator<HRMDocument> HRM_DATE_COMPARATOR = null;
    public static final Comparator<HRMDocument> HRM_TYPE_COMPARATOR = null;
    public static final Comparator<HRMDocument> REPORT_DATE_COMPARATOR = null;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    public HRMDocument() {
    }

    public static boolean descriptionFits(String description) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public Set<HRMDocumentSubClass> getAccompanyingSubClasses() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getClassName() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getDescription() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getDisplayName() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getDob() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getFormattedName() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getGender() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getHcn() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public Integer getHrmCategoryId() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    @Override
    public Integer getId() {
        return id;
    }

    public List<HRMDocumentToDemographic> getMatchedDemographics() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public Set<HRMDocumentToProvider> getMatchedProviders() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getRecipientName() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getRecipientProviderNo() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public Date getReportDate() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getReportFile() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getSourceFacility() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getSourceFacilityReportNo() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getSubClassName() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public Date getTimeReceived() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void setDescription(String description) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void setGender(String gender) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void setHrmCategoryId(Integer hrmCategoryId) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void setMatchedDemographics(List<HRMDocumentToDemographic> matchedDemographics) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void setReportDate(Date reportDate) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void setReportFile(String reportFile) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void setReportStatus(String reportStatus) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void setReportType(String reportType) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void setSourceFacility(String sourceFacility) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void setTimeReceived(Date timeReceived) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }
}
