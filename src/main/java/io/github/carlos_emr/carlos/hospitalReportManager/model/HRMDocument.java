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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.hospitalReportManager.model;

import io.github.carlos_emr.carlos.commn.model.AbstractModel;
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
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Persistent Hospital Report Manager (HRM) clinical report metadata record mapped to
 * MariaDB table {@code HRMDocument}.
 *
 * <p>Enforces MariaDB {@code utf8mb4 VARCHAR(255)} Unicode code-point capacity for
 * {@link #description} and exposes eager read-only child associations for accompanying
 * subclasses, demographic links, and provider routing records.</p>
 *
 * @since 2026-12-19
 */
@Entity
@Table(name = "HRMDocument")
public class HRMDocument extends AbstractModel<Integer> {

    /** Maximum number of Unicode code points permitted by {@code VARCHAR(255)} in utf8mb4. */
    public static final int MAX_DESCRIPTION_CODE_POINTS = 255;

    /**
     * Null-safe comparator ordering {@link HRMDocument} records ascending by {@link #getReportDate()}.
     */
    public static final Comparator<HRMDocument> REPORT_DATE_COMPARATOR =
            Comparator.nullsLast(Comparator.comparing(
                    HRMDocument::getReportDate, Comparator.nullsLast(Comparator.naturalOrder())));

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Temporal(TemporalType.TIMESTAMP)
    @Column(name = "timeReceived")
    private Date timeReceived;

    @Column(name = "reportType", length = 50)
    private String reportType;

    @Column(name = "reportHash", length = 64)
    private String reportHash;

    @Column(name = "reportLessDemographicInfoHash", length = 64)
    private String reportLessDemographicInfoHash;

    @Column(name = "reportLessTransactionInfoHash", length = 64)
    private String reportLessTransactionInfoHash;

    @Column(name = "reportStatus", length = 10)
    private String reportStatus;

    @Column(name = "reportFile", length = 255)
    private String reportFile;

    @Column(name = "unmatchedProviders", length = 255)
    private String unmatchedProviders;

    @Column(name = "numDuplicatesReceived")
    private Integer numDuplicatesReceived;

    @Temporal(TemporalType.TIMESTAMP)
    @Column(name = "reportDate")
    private Date reportDate;

    @Column(name = "parentReport")
    private Integer parentReport;

    @Column(name = "sourceFacility", length = 120)
    private String sourceFacility;

    @Column(name = "hrmCategoryId")
    private Integer hrmCategoryId;

    @Column(name = "description", length = 255)
    private String description = "";

    @Column(name = "formattedName", length = 100)
    private String formattedName;

    @Column(name = "dob", length = 10)
    private String dob;

    @Column(name = "gender", length = 1)
    private String gender;

    @Column(name = "hcn", length = 20)
    private String hcn;

    @Column(name = "recipientId", length = 15)
    private String recipientId;

    @Column(name = "recipientName", length = 255)
    private String recipientName;

    @Column(name = "recipientProviderNo", length = 25)
    private String recipientProviderNo;

    @Column(name = "className", length = 255)
    private String className;

    @Column(name = "subClassName", length = 255)
    private String subClassName;

    @Column(name = "sourceFacilityReportNo", length = 100)
    private String sourceFacilityReportNo;

    /** The report shares its number with a different report, so only {@link #parentReport} names its versions. */
    @Column(name = "independent", nullable = false)
    private boolean independent;

    @Transient
    private String displayName;

    @org.hibernate.annotations.BatchSize(size = 50)
    @OneToMany(fetch = FetchType.EAGER)
    @JoinColumn(name = "hrmDocumentId", insertable = false, updatable = false)
    private Set<HRMDocumentSubClass> accompanyingSubClasses = new LinkedHashSet<>();

    @org.hibernate.annotations.BatchSize(size = 50)
    @OneToMany(fetch = FetchType.EAGER)
    @JoinColumn(name = "hrmDocumentId", insertable = false, updatable = false)
    private Set<HRMDocumentToDemographic> matchedDemographics = new LinkedHashSet<>();

    @org.hibernate.annotations.BatchSize(size = 50)
    @OneToMany(fetch = FetchType.EAGER)
    @JoinColumn(name = "hrmDocumentId", insertable = false, updatable = false)
    private Set<HRMDocumentToProvider> matchedProviders = new LinkedHashSet<>();

    /**
     * Default constructor initializing {@link #description} to {@code ""} and empty associations.
     */
    public HRMDocument() {
    }

    /**
     * Evaluates whether {@code candidate} fits within the MariaDB {@code utf8mb4 VARCHAR(255)}
     * column using Unicode code points rather than UTF-16 code units.
     *
     * @param candidate String value to validate ({@code null} is permitted)
     * @return boolean {@code true} if {@code candidate} is {@code null} or contains at most
     *         {@value #MAX_DESCRIPTION_CODE_POINTS} Unicode code points
     */
    public static boolean fitsDescriptionColumn(String candidate) {
        if (candidate == null) {
            return true;
        }
        return candidate.codePointCount(0, candidate.length()) <= MAX_DESCRIPTION_CODE_POINTS;
    }

    @Override
    public Integer getId() {
        return id;
    }

    public void setId(Integer id) {
        this.id = id;
    }

    public Date getTimeReceived() {
        return timeReceived;
    }

    public void setTimeReceived(Date timeReceived) {
        this.timeReceived = timeReceived;
    }

    public String getReportType() {
        return reportType;
    }

    public void setReportType(String reportType) {
        this.reportType = reportType;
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

    public String getReportFile() {
        return reportFile;
    }

    public void setReportFile(String reportFile) {
        this.reportFile = reportFile;
    }

    public String getUnmatchedProviders() {
        return unmatchedProviders;
    }

    public void setUnmatchedProviders(String unmatchedProviders) {
        this.unmatchedProviders = unmatchedProviders;
    }

    public Integer getNumDuplicatesReceived() {
        return numDuplicatesReceived;
    }

    public void setNumDuplicatesReceived(Integer numDuplicatesReceived) {
        this.numDuplicatesReceived = numDuplicatesReceived;
    }

    public Date getReportDate() {
        return reportDate;
    }

    public void setReportDate(Date reportDate) {
        this.reportDate = reportDate;
    }

    public Integer getParentReport() {
        return parentReport;
    }

    public void setParentReport(Integer parentReport) {
        this.parentReport = parentReport;
    }

    public boolean isIndependent() {
        return independent;
    }

    public void setIndependent(boolean independent) {
        this.independent = independent;
    }

    public String getSourceFacility() {
        return sourceFacility;
    }

    public void setSourceFacility(String sourceFacility) {
        this.sourceFacility = sourceFacility;
    }

    public Integer getHrmCategoryId() {
        return hrmCategoryId;
    }

    public void setHrmCategoryId(Integer hrmCategoryId) {
        this.hrmCategoryId = hrmCategoryId;
    }

    public String getDescription() {
        return description;
    }

    /**
     * Sets the report description after validating MariaDB {@code utf8mb4 VARCHAR(255)}
     * Unicode code-point capacity.
     *
     * @param description String report description ({@code null} permitted)
     * @throws IllegalArgumentException if {@code description} exceeds 255 Unicode code points
     */
    public void setDescription(String description) {
        if (!fitsDescriptionColumn(description)) {
            throw new IllegalArgumentException(
                    "HRMDocument description exceeds maximum of " + MAX_DESCRIPTION_CODE_POINTS + " Unicode code points");
        }
        this.description = description;
    }

    public String getFormattedName() {
        return formattedName;
    }

    public void setFormattedName(String formattedName) {
        this.formattedName = formattedName;
    }

    public String getDob() {
        return dob;
    }

    public void setDob(String dob) {
        this.dob = dob;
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

    public String getClassName() {
        return className;
    }

    public void setClassName(String className) {
        this.className = className;
    }

    public String getSubClassName() {
        return subClassName;
    }

    public void setSubClassName(String subClassName) {
        this.subClassName = subClassName;
    }

    public String getSourceFacilityReportNo() {
        return sourceFacilityReportNo;
    }

    public void setSourceFacilityReportNo(String sourceFacilityReportNo) {
        this.sourceFacilityReportNo = sourceFacilityReportNo;
    }

    public String getDisplayName() {
        return displayName;
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }

    public Set<HRMDocumentSubClass> getAccompanyingSubClasses() {
        return accompanyingSubClasses;
    }

    public void setAccompanyingSubClasses(Set<HRMDocumentSubClass> accompanyingSubClasses) {
        this.accompanyingSubClasses = accompanyingSubClasses == null
                ? new LinkedHashSet<>()
                : accompanyingSubClasses;
    }

    public Set<HRMDocumentToDemographic> getMatchedDemographics() {
        return matchedDemographics;
    }

    public void setMatchedDemographics(Set<HRMDocumentToDemographic> matchedDemographics) {
        this.matchedDemographics = matchedDemographics == null
                ? new LinkedHashSet<>()
                : matchedDemographics;
    }

    public Set<HRMDocumentToProvider> getMatchedProviders() {
        return matchedProviders;
    }

    public void setMatchedProviders(Set<HRMDocumentToProvider> matchedProviders) {
        this.matchedProviders = matchedProviders == null
                ? new LinkedHashSet<>()
                : matchedProviders;
    }
}
