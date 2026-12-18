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
package io.github.carlos_emr.carlos.hospitalReportManager.viewmodel;

import java.util.List;

import io.github.carlos_emr.carlos.hospitalReportManager.HrmVersionService;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;

/**
 * Immutable Java 25 ViewModel for the scriptlet-free {@code displayHRMReport.jsp} viewer.
 *
 * @since 2026-12-18
 */
public record HrmReportDisplayViewModel(
        boolean accessDenied,
        boolean reportNotFound,
        String reportId,
        boolean inboxInline,
        boolean inWindow,
        boolean listView,
        String demographicNo,
        String linkedPatientName,
        boolean linkedPatientPresent,
        String currentDate,
        boolean binary,
        boolean pdfAttachment,
        boolean imageAttachment,
        String fileExtension,
        String reportHash,
        List<String> reportTextLines,
        String reportStatus,
        String reportDate,
        String timeReceived,
        String sourceFacility,
        String sourceFacilityReportNo,
        String deliverToUserId,
        String deliverToUserName,
        String reportClass,
        String reportSubClass,
        String sendingAuthor,
        String patientLegalName,
        String patientDob,
        String patientGender,
        String patientHcn,
        String patientAddress,
        String patientPhone,
        List<SubClassItem> subClasses,
        List<AccompanyingSubClassItem> accompanyingSubClasses,
        List<RelatedDocumentItem> relatedDocuments,
        List<AssignedProviderItem> assignedProviders,
        String unmatchedProviders,
        boolean currentUserSignedOff,
        List<CategoryOptionItem> categories,
        Integer currentCategoryId,
        String currentCategoryName,
        String description,
        int descriptionMaxCodePoints,
        List<CommentItem> comments,
        List<HrmVersionService.Version> versionHistory,
        boolean versionHistoryIncomplete,
        int numDuplicatesReceived,
        String messageUniqueId) {

    public HrmReportDisplayViewModel {
        reportId = nullToEmpty(reportId);
        demographicNo = nullToEmpty(demographicNo);
        linkedPatientName = nullToEmpty(linkedPatientName);
        currentDate = nullToEmpty(currentDate);
        fileExtension = nullToEmpty(fileExtension);
        reportHash = nullToEmpty(reportHash);
        reportTextLines = reportTextLines == null ? List.of() : List.copyOf(reportTextLines);
        reportStatus = nullToEmpty(reportStatus);
        reportDate = nullToEmpty(reportDate);
        timeReceived = nullToEmpty(timeReceived);
        sourceFacility = nullToEmpty(sourceFacility);
        sourceFacilityReportNo = nullToEmpty(sourceFacilityReportNo);
        deliverToUserId = nullToEmpty(deliverToUserId);
        deliverToUserName = nullToEmpty(deliverToUserName);
        reportClass = nullToEmpty(reportClass);
        reportSubClass = nullToEmpty(reportSubClass);
        sendingAuthor = nullToEmpty(sendingAuthor);
        patientLegalName = nullToEmpty(patientLegalName);
        patientDob = nullToEmpty(patientDob);
        patientGender = nullToEmpty(patientGender);
        patientHcn = nullToEmpty(patientHcn);
        patientAddress = nullToEmpty(patientAddress);
        patientPhone = nullToEmpty(patientPhone);
        subClasses = subClasses == null ? List.of() : List.copyOf(subClasses);
        accompanyingSubClasses = accompanyingSubClasses == null ? List.of() : List.copyOf(accompanyingSubClasses);
        relatedDocuments = relatedDocuments == null ? List.of() : List.copyOf(relatedDocuments);
        assignedProviders = assignedProviders == null ? List.of() : List.copyOf(assignedProviders);
        unmatchedProviders = nullToEmpty(unmatchedProviders);
        categories = categories == null ? List.of() : List.copyOf(categories);
        currentCategoryName = nullToEmpty(currentCategoryName);
        description = nullToEmpty(description);
        comments = comments == null ? List.of() : List.copyOf(comments);
        versionHistory = versionHistory == null ? List.of() : List.copyOf(versionHistory);
        messageUniqueId = nullToEmpty(messageUniqueId);
    }

    public static HrmReportDisplayViewModel inlineAccessDenied(String reportId, boolean inboxInline, boolean inWindow) {
        return new HrmReportDisplayViewModel(
                true, false, reportId, inboxInline, inWindow, false,
                "", "", false, "", false, false, false, "", "", List.of(),
                "", "", "", "", "", "", "", "", "", "", "", "", "", "", "", "",
                List.of(), List.of(), List.of(), List.of(), "", false, List.of(), null, "",
                "", HRMDocument.DESCRIPTION_MAX_LENGTH, List.of(), List.of(), false, 0, "");
    }

    public static HrmReportDisplayViewModel notFound(String reportId, boolean inboxInline, boolean inWindow) {
        return new HrmReportDisplayViewModel(
                false, true, reportId, inboxInline, inWindow, false,
                "", "", false, "", false, false, false, "", "", List.of(),
                "", "", "", "", "", "", "", "", "", "", "", "", "", "", "", "",
                List.of(), List.of(), List.of(), List.of(), "", false, List.of(), null, "",
                "", HRMDocument.DESCRIPTION_MAX_LENGTH, List.of(), List.of(), false, 0, "");
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s;
    }

    public boolean isAccessDenied() {
        return accessDenied;
    }

    public boolean isReportNotFound() {
        return reportNotFound;
    }

    public String getReportId() {
        return reportId;
    }

    public boolean isInboxInline() {
        return inboxInline;
    }

    public boolean isInWindow() {
        return inWindow;
    }

    public boolean isListView() {
        return listView;
    }

    public String getDemographicNo() {
        return demographicNo;
    }

    public String getLinkedPatientName() {
        return linkedPatientName;
    }

    public boolean isLinkedPatientPresent() {
        return linkedPatientPresent;
    }

    public String getCurrentDate() {
        return currentDate;
    }

    public boolean isBinary() {
        return binary;
    }

    public boolean isPdfAttachment() {
        return pdfAttachment;
    }

    public boolean isImageAttachment() {
        return imageAttachment;
    }

    public String getFileExtension() {
        return fileExtension;
    }

    public String getReportHash() {
        return reportHash;
    }

    public List<String> getReportTextLines() {
        return reportTextLines;
    }

    public String getReportStatus() {
        return reportStatus;
    }

    public String getReportDate() {
        return reportDate;
    }

    public String getTimeReceived() {
        return timeReceived;
    }

    public String getSourceFacility() {
        return sourceFacility;
    }

    public String getSourceFacilityReportNo() {
        return sourceFacilityReportNo;
    }

    public String getDeliverToUserId() {
        return deliverToUserId;
    }

    public String getDeliverToUserName() {
        return deliverToUserName;
    }

    public String getReportClass() {
        return reportClass;
    }

    public String getReportSubClass() {
        return reportSubClass;
    }

    public String getSendingAuthor() {
        return sendingAuthor;
    }

    public String getPatientLegalName() {
        return patientLegalName;
    }

    public String getPatientDob() {
        return patientDob;
    }

    public String getPatientGender() {
        return patientGender;
    }

    public String getPatientHcn() {
        return patientHcn;
    }

    public String getPatientAddress() {
        return patientAddress;
    }

    public String getPatientPhone() {
        return patientPhone;
    }

    public List<SubClassItem> getSubClasses() {
        return subClasses;
    }

    public List<AccompanyingSubClassItem> getAccompanyingSubClasses() {
        return accompanyingSubClasses;
    }

    public List<RelatedDocumentItem> getRelatedDocuments() {
        return relatedDocuments;
    }

    public boolean isHasSimilarDocuments() {
        return relatedDocuments.size() > 1;
    }

    public List<AssignedProviderItem> getAssignedProviders() {
        return assignedProviders;
    }

    public String getUnmatchedProviders() {
        return unmatchedProviders;
    }

    public boolean isCurrentUserSignedOff() {
        return currentUserSignedOff;
    }

    public List<CategoryOptionItem> getCategories() {
        return categories;
    }

    public Integer getCurrentCategoryId() {
        return currentCategoryId;
    }

    public String getCurrentCategoryName() {
        return currentCategoryName;
    }

    public String getDescription() {
        return description;
    }

    public int getDescriptionMaxCodePoints() {
        return descriptionMaxCodePoints;
    }

    public List<CommentItem> getComments() {
        return comments;
    }

    public List<HrmVersionService.Version> getVersionHistory() {
        return versionHistory;
    }

    public boolean isVersionHistoryIncomplete() {
        return versionHistoryIncomplete;
    }

    public int getNumDuplicatesReceived() {
        return numDuplicatesReceived;
    }

    public String getMessageUniqueId() {
        return messageUniqueId;
    }

    public record SubClassItem(
            Integer id,
            String subClass,
            String mnemonic,
            String description,
            String dateTime,
            boolean active) {

        public Integer getId() {
            return id;
        }

        public String getSubClass() {
            return subClass == null ? "" : subClass;
        }

        public String getMnemonic() {
            return mnemonic == null ? "" : mnemonic;
        }

        public String getDescription() {
            return description == null ? "" : description;
        }

        public String getDateTime() {
            return dateTime == null ? "" : dateTime;
        }

        public boolean isActive() {
            return active;
        }
    }

    public record AccompanyingSubClassItem(
            String subClass,
            String mnemonic,
            String description,
            String observationDateTime) {

        public String getSubClass() {
            return subClass == null ? "" : subClass;
        }

        public String getMnemonic() {
            return mnemonic == null ? "" : mnemonic;
        }

        public String getDescription() {
            return description == null ? "" : description;
        }

        public String getObservationDateTime() {
            return observationDateTime == null ? "" : observationDateTime;
        }
    }

    public record RelatedDocumentItem(
            Integer id,
            String reportDate,
            String timeReceived,
            String description) {

        public Integer getId() {
            return id;
        }

        public String getReportDate() {
            return reportDate == null ? "" : reportDate;
        }

        public String getTimeReceived() {
            return timeReceived == null ? "" : timeReceived;
        }

        public String getDescription() {
            return description == null ? "" : description;
        }
    }

    public record AssignedProviderItem(
            Integer mappingId,
            String providerNo,
            String providerName,
            boolean signedOff,
            String signedOffTimestamp) {

        public Integer getMappingId() {
            return mappingId;
        }

        public String getProviderNo() {
            return providerNo == null ? "" : providerNo;
        }

        public String getProviderName() {
            return providerName == null ? "" : providerName;
        }

        public boolean isSignedOff() {
            return signedOff;
        }

        public String getSignedOffTimestamp() {
            return signedOffTimestamp == null ? "" : signedOffTimestamp;
        }
    }

    public record CategoryOptionItem(Integer id, String name) {
        public Integer getId() {
            return id;
        }

        public String getName() {
            return name == null ? "" : name;
        }
    }

    public record CommentItem(
            Integer id,
            String providerName,
            String comment,
            String commentTime,
            boolean ownComment) {

        public Integer getId() {
            return id;
        }

        public String getProviderName() {
            return providerName == null ? "" : providerName;
        }

        public String getComment() {
            return comment == null ? "" : comment;
        }

        public String getCommentTime() {
            return commentTime == null ? "" : commentTime;
        }

        public boolean isOwnComment() {
            return ownComment;
        }
    }
}
