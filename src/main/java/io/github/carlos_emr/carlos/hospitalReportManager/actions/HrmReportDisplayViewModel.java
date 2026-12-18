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
package io.github.carlos_emr.carlos.hospitalReportManager.actions;

import java.util.List;

import io.github.carlos_emr.carlos.hospitalReportManager.HrmVersionService;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;

/**
 * Immutable ViewModel for {@code /WEB-INF/jsp/hospitalReportManager/displayHRMReport.jsp}.
 *
 * @since 2026-12-18
 */
public record HrmReportDisplayViewModel(
        int reportId,
        boolean inboxInline,
        boolean inWindow,
        boolean accessRefused,
        boolean reportParsed,
        boolean notMostCurrentVersion,
        boolean binary,
        String mediaPreviewKind,
        String fileExtension,
        String downloadHash,
        List<String> textLines,
        String reportDate,
        String timeReceived,
        String reportClass,
        String reportSubClass,
        String sendingAuthor,
        String sendingFacilityId,
        String sendingFacilityReportNo,
        String sourceFacility,
        String description,
        String patientLegalName,
        String patientDob,
        String patientHcn,
        String patientGender,
        String patientAddress,
        String patientPhone,
        String linkedDemographicNo,
        String linkedDemographicName,
        List<AssignedProviderItem> assignedProviders,
        List<String> unmatchedProviders,
        CategoryItem activeCategory,
        List<CategoryItem> allCategories,
        List<SubClassItem> subClasses,
        List<AccompanyingSubClassItem> accompanyingSubClasses,
        List<CommentItem> comments,
        List<RelatedReportItem> relatedReports,
        List<RelatedReportItem> childReports,
        HrmVersionService.History versionHistory,
        boolean currentProviderSignedOff,
        String currentDateIso,
        int descriptionMaxCodePoints) {

    public static final String PREVIEW_PDF = "PDF";
    public static final String PREVIEW_IMAGE = "IMAGE";
    public static final String PREVIEW_DOWNLOAD = "DOWNLOAD";

    /** Immutable assigned provider row. */
    public record AssignedProviderItem(
            Integer id,
            String providerNo,
            String name,
            boolean signedOff,
            String signedOffTimestamp) {
        public AssignedProviderItem {
            providerNo = providerNo == null ? "" : providerNo;
            name = name == null ? "" : name;
            signedOffTimestamp = signedOffTimestamp == null ? "" : signedOffTimestamp;
        }
    }

    /** Immutable HRM category option. */
    public record CategoryItem(Integer id, String name) {
        public CategoryItem {
            name = name == null ? "" : name;
        }
    }

    /** Immutable HRM document subclass row. */
    public record SubClassItem(
            Integer id,
            String subClass,
            String mnemonic,
            String description,
            String dateTime,
            boolean active) {
        public SubClassItem {
            subClass = subClass == null ? "" : subClass;
            mnemonic = mnemonic == null ? "" : mnemonic;
            description = description == null ? "" : description;
            dateTime = dateTime == null ? "" : dateTime;
        }
    }

    /** Immutable accompanying subclass row from XML report. */
    public record AccompanyingSubClassItem(
            String subClass,
            String mnemonic,
            String description,
            String dateTime) {
        public AccompanyingSubClassItem {
            subClass = subClass == null ? "" : subClass;
            mnemonic = mnemonic == null ? "" : mnemonic;
            description = description == null ? "" : description;
            dateTime = dateTime == null ? "" : dateTime;
        }
    }

    /** Immutable HRM report comment row. */
    public record CommentItem(
            Integer id,
            String providerName,
            String comment,
            String commentTime) {
        public CommentItem {
            providerName = providerName == null ? "" : providerName;
            comment = comment == null ? "" : comment;
            commentTime = commentTime == null ? "" : commentTime;
        }
    }

    /** Immutable related or child HRM report entry. */
    public record RelatedReportItem(
            int id,
            String reportDate,
            String timeReceived,
            boolean current) {
        public RelatedReportItem {
            reportDate = reportDate == null ? "" : reportDate;
            timeReceived = timeReceived == null ? "" : timeReceived;
        }
    }

    public HrmReportDisplayViewModel {
        mediaPreviewKind = mediaPreviewKind == null ? PREVIEW_DOWNLOAD : mediaPreviewKind;
        fileExtension = fileExtension == null ? "" : fileExtension;
        downloadHash = downloadHash == null ? "" : downloadHash;
        textLines = textLines == null ? List.of() : List.copyOf(textLines);
        reportDate = reportDate == null ? "" : reportDate;
        timeReceived = timeReceived == null ? "" : timeReceived;
        reportClass = reportClass == null ? "" : reportClass;
        reportSubClass = reportSubClass == null ? "" : reportSubClass;
        sendingAuthor = sendingAuthor == null ? "" : sendingAuthor;
        sendingFacilityId = sendingFacilityId == null ? "" : sendingFacilityId;
        sendingFacilityReportNo = sendingFacilityReportNo == null ? "" : sendingFacilityReportNo;
        sourceFacility = sourceFacility == null ? "" : sourceFacility;
        description = description == null ? "" : description;
        patientLegalName = patientLegalName == null ? "" : patientLegalName;
        patientDob = patientDob == null ? "" : patientDob;
        patientHcn = patientHcn == null ? "" : patientHcn;
        patientGender = patientGender == null ? "" : patientGender;
        patientAddress = patientAddress == null ? "" : patientAddress;
        patientPhone = patientPhone == null ? "" : patientPhone;
        linkedDemographicNo = linkedDemographicNo == null ? "" : linkedDemographicNo;
        linkedDemographicName = linkedDemographicName == null ? "" : linkedDemographicName;
        assignedProviders = assignedProviders == null ? List.of() : List.copyOf(assignedProviders);
        unmatchedProviders = unmatchedProviders == null ? List.of() : List.copyOf(unmatchedProviders);
        allCategories = allCategories == null ? List.of() : List.copyOf(allCategories);
        subClasses = subClasses == null ? List.of() : List.copyOf(subClasses);
        accompanyingSubClasses = accompanyingSubClasses == null ? List.of() : List.copyOf(accompanyingSubClasses);
        comments = comments == null ? List.of() : List.copyOf(comments);
        relatedReports = relatedReports == null ? List.of() : List.copyOf(relatedReports);
        childReports = childReports == null ? List.of() : List.copyOf(childReports);
        versionHistory = versionHistory == null ? new HrmVersionService.History(List.of(), false) : versionHistory;
        currentDateIso = currentDateIso == null ? "" : currentDateIso;
        if (descriptionMaxCodePoints <= 0) {
            descriptionMaxCodePoints = HRMDocument.DESCRIPTION_MAX_LENGTH;
        }
    }

    /** Factory for inline access-refused rendering when included via server-side INCLUDE. */
    public static HrmReportDisplayViewModel refusedInline(int reportId, boolean inboxInline, boolean inWindow) {
        return new HrmReportDisplayViewModel(
                reportId, inboxInline, inWindow, true, false, false, false,
                PREVIEW_DOWNLOAD, "", "", List.of(), "", "", "", "", "", "", "", "", "",
                "", "", "", "", "", "", "", "", List.of(), List.of(), null, List.of(),
                List.of(), List.of(), List.of(), List.of(), List.of(),
                new HrmVersionService.History(List.of(), false), false, "",
                HRMDocument.DESCRIPTION_MAX_LENGTH);
    }

    /** Factory for an existing HRMDocument row whose XML payload could not be parsed. */
    public static HrmReportDisplayViewModel unparseable(
            int reportId, boolean inboxInline, boolean inWindow, String currentDateIso) {
        return new HrmReportDisplayViewModel(
                reportId, inboxInline, inWindow, false, false, false, false,
                PREVIEW_DOWNLOAD, "", "", List.of(), "", "", "", "", "", "", "", "", "",
                "", "", "", "", "", "", "", "", List.of(), List.of(), null, List.of(),
                List.of(), List.of(), List.of(), List.of(), List.of(),
                new HrmVersionService.History(List.of(), false), false, currentDateIso,
                HRMDocument.DESCRIPTION_MAX_LENGTH);
    }
}
