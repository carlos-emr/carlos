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
package io.github.carlos_emr.carlos.hospitalReportManager.model;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import jakarta.persistence.Temporal;
import jakarta.persistence.TemporalType;
import jakarta.persistence.Transient;

import io.github.carlos_emr.carlos.commn.model.AbstractModel;

/**
 * JPA entity mapped to SQL table {@code HRMDocument}.
 *
 * @since 2026-12-18
 */
@Entity
@Table(name = "HRMDocument")
public class HRMDocument extends AbstractModel<Integer> {

    public static final int DESCRIPTION_MAX_LENGTH = 255;

    public static final Comparator<HRMDocument> HRM_DATE_COMPARATOR =
            Comparator.comparing(HRMDocument::getTimeReceived, Comparator.nullsLast(Comparator.naturalOrder()));

    public static final Comparator<HRMDocument> HRM_TYPE_COMPARATOR =
            Comparator.comparing(HRMDocument::getReportType, Comparator.nullsLast(Comparator.naturalOrder()));

    public static final Comparator<HRMDocument> REPORT_DATE_COMPARATOR =
            Comparator.comparing(HRMDocument::getReportDate, Comparator.nullsLast(Comparator.naturalOrder()));

    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @Column(name = "className", length = 255)
    private String className;

    @Column(name = "description", length = 255)
    private String description = "";

    @Column(name = "dob", length = 10)
    private String dob;

    @Column(name = "formattedName", length = 100)
    private String formattedName;

    @Column(name = "gender", length = 1)
    private String gender;

    @Column(name = "hcn", length = 20)
    private String hcn;

    @Column(name = "hrmCategoryId")
    private Integer hrmCategoryId;

    @Column(name = "numDuplicatesReceived")
    private Integer numDuplicatesReceived;

    @Column(name = "parentReport")
    private Integer parentReport;

    @Column(name = "recipientId", length = 15)
    private String recipientId;

    @Column(name = "recipientName", length = 255)
    private String recipientName;

    @Column(name = "recipientProviderNo", length = 25)
    private String recipientProviderNo;

    @Temporal(TemporalType.TIMESTAMP)
    @Column(name = "reportDate")
    private Date reportDate;

    @Column(name = "reportFile", length = 255)
    private String reportFile;

    @Column(name = "reportHash", length = 64)
    private String reportHash;

    @Column(name = "reportLessDemographicInfoHash", length = 64)
    private String reportLessDemographicInfoHash;

    @Column(name = "reportLessTransactionInfoHash", length = 64)
    private String reportLessTransactionInfoHash;

    @Column(name = "reportStatus", length = 10)
    private String reportStatus;

    @Column(name = "reportType", length = 50)
    private String reportType;

    @Column(name = "sourceFacility", length = 120)
    private String sourceFacility;

    @Column(name = "sourceFacilityReportNo", length = 100)
    private String sourceFacilityReportNo;

    @Column(name = "subClassName", length = 255)
    private String subClassName;

    @Temporal(TemporalType.TIMESTAMP)
    @Column(name = "timeReceived")
    private Date timeReceived;

    @Column(name = "unmatchedProviders", length = 255)
    private String unmatchedProviders;

    @Transient
    private String displayName;

    @OneToMany(fetch = FetchType.EAGER)
    @JoinColumn(name = "hrmDocumentId", insertable = false, updatable = false)
    private List<HRMDocumentToDemographic> matchedDemographics = new ArrayList<>();

    @OneToMany(fetch = FetchType.EAGER)
    @JoinColumn(name = "hrmDocumentId", insertable = false, updatable = false)
    private Set<HRMDocumentToProvider> matchedProviders = new HashSet<>();

    @OneToMany(fetch = FetchType.EAGER)
    @JoinColumn(name = "hrmDocumentId", insertable = false, updatable = false)
    private Set<HRMDocumentSubClass> accompanyingSubClasses = new HashSet<>();

    public HRMDocument() {
    }

    /**
     * Evaluates whether {@code description} fits inside the {@code VARCHAR(255)} UTF-8MB4 column
     * measured in Unicode code points.
     *
     * @param description candidate description (may be {@code null})
     * @return {@code true} if {@code null} or at most {@value #DESCRIPTION_MAX_LENGTH} code points
     */
    public static boolean descriptionFits(String description) {
        if (description == null) {
            return true;
        }
        return description.codePointCount(0, description.length()) <= DESCRIPTION_MAX_LENGTH;
    }

    @Override
    public Integer getId() {
        return id;
    }

    public void setId(Integer id) {
        this.id = id;
    }

    public String getClassName() {
        return className;
    }

    public void setClassName(String className) {
        this.className = className;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getDob() {
        return dob;
    }

    public void setDob(String dob) {
        this.dob = dob;
    }

    public String getFormattedName() {
        return formattedName;
    }

    public void setFormattedName(String formattedName) {
        this.formattedName = formattedName;
    }

    public String getGender() {
        return gender;
    }

    public void setGender(String gender) {
        this.gender = gender;
    }

    public String getHcn() {
        return hcn;
    }

    public void setHcn(String hcn) {
        this.hcn = hcn;
    }

    public Integer getHrmCategoryId() {
        return hrmCategoryId;
    }

    public void setHrmCategoryId(Integer hrmCategoryId) {
        this.hrmCategoryId = hrmCategoryId;
    }

    public Integer getNumDuplicatesReceived() {
        return numDuplicatesReceived;
    }

    public void setNumDuplicatesReceived(Integer numDuplicatesReceived) {
        this.numDuplicatesReceived = numDuplicatesReceived;
    }

    public Integer getParentReport() {
        return parentReport;
    }

    public void setParentReport(Integer parentReport) {
        this.parentReport = parentReport;
    }

    public String getRecipientId() {
        return recipientId;
    }

    public void setRecipientId(String recipientId) {
        this.recipientId = recipientId;
    }

    public String getRecipientName() {
        return recipientName;
    }

    public void setRecipientName(String recipientName) {
        this.recipientName = recipientName;
    }

    public String getRecipientProviderNo() {
        return recipientProviderNo;
    }

    public void setRecipientProviderNo(String recipientProviderNo) {
        this.recipientProviderNo = recipientProviderNo;
    }

    public Date getReportDate() {
        return reportDate;
    }

    public void setReportDate(Date reportDate) {
        this.reportDate = reportDate;
    }

    public String getReportFile() {
        return reportFile;
    }

    public void setReportFile(String reportFile) {
        this.reportFile = reportFile;
    }

    public String getReportHash() {
        return reportHash;
    }

    public void setReportHash(String reportHash) {
        this.reportHash = reportHash;
    }

    public String getReportLessDemographicInfoHash() {
        return reportLessDemographicInfoHash;
    }

    public void setReportLessDemographicInfoHash(String reportLessDemographicInfoHash) {
        this.reportLessDemographicInfoHash = reportLessDemographicInfoHash;
    }

    public String getReportLessTransactionInfoHash() {
        return reportLessTransactionInfoHash;
    }

    public void setReportLessTransactionInfoHash(String reportLessTransactionInfoHash) {
        this.reportLessTransactionInfoHash = reportLessTransactionInfoHash;
    }

    public String getReportStatus() {
        return reportStatus;
    }

    public void setReportStatus(String reportStatus) {
        this.reportStatus = reportStatus;
    }

    public String getReportType() {
        return reportType;
    }

    public void setReportType(String reportType) {
        this.reportType = reportType;
    }

    public String getSourceFacility() {
        return sourceFacility;
    }

    public void setSourceFacility(String sourceFacility) {
        this.sourceFacility = sourceFacility;
    }

    public String getSourceFacilityReportNo() {
        return sourceFacilityReportNo;
    }

    public void setSourceFacilityReportNo(String sourceFacilityReportNo) {
        this.sourceFacilityReportNo = sourceFacilityReportNo;
    }

    public String getSubClassName() {
        return subClassName;
    }

    public void setSubClassName(String subClassName) {
        this.subClassName = subClassName;
    }

    public Date getTimeReceived() {
        return timeReceived;
    }

    public void setTimeReceived(Date timeReceived) {
        this.timeReceived = timeReceived;
    }

    public String getUnmatchedProviders() {
        return unmatchedProviders;
    }

    public void setUnmatchedProviders(String unmatchedProviders) {
        this.unmatchedProviders = unmatchedProviders;
    }

    public String getDisplayName() {
        return displayName;
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }

    public List<HRMDocumentToDemographic> getMatchedDemographics() {
        return matchedDemographics;
    }

    public void setMatchedDemographics(List<HRMDocumentToDemographic> matchedDemographics) {
        this.matchedDemographics = matchedDemographics;
    }

    public Set<HRMDocumentToProvider> getMatchedProviders() {
        return matchedProviders;
    }

    public void setMatchedProviders(Set<HRMDocumentToProvider> matchedProviders) {
        this.matchedProviders = matchedProviders;
    }

    public Set<HRMDocumentSubClass> getAccompanyingSubClasses() {
        return accompanyingSubClasses;
    }

    public void setAccompanyingSubClasses(Set<HRMDocumentSubClass> accompanyingSubClasses) {
        this.accompanyingSubClasses = accompanyingSubClasses;
    }
}
