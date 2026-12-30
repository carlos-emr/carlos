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
package io.github.carlos_emr.carlos.hospitalReportManager.view;

import io.github.carlos_emr.carlos.integration.hrm.service.HrmReportStatusBanner;
import java.util.List;

/**
 * Immutable ViewModel rendered by {@code /WEB-INF/jsp/hospitalReportManager/displayHRMReport.jsp}.
 *
 * @param unknownRecipients String recipients that keep the report on the unclaimed list, {@code ""} when none do
 * @param chartCorrection   ChartCorrection what a user did with another version of the report, or {@code null}
 * @since 2026-12-19
 */
public record HrmReportDisplayViewModel(
        boolean accessRefused,
        boolean reportUnparseable,
        boolean inboxInline,
        boolean inWindow,
        int reportId,
        String reportDateDisplay,
        String timeReceivedDisplay,
        String reportClass,
        String reportSubClass,
        String reportStatus,
        String sourceFacility,
        String sourceFacilityReportNo,
        String sendingAuthor,
        String messageUniqueId,
        String patientLegalName,
        String patientDob,
        String patientGender,
        String patientHcn,
        String patientHcnVersion,
        String patientAddress,
        String patientPhone,
        boolean patientLinked,
        String linkedDemographicNo,
        String linkedDemographicName,
        boolean currentProviderSignedOff,
        boolean notLatestVersion,
        int reportCount,
        BinaryPreviewKind binaryPreviewKind,
        boolean printable,
        String fileExtension,
        String downloadHash,
        String reportTextContent,
        String description,
        int descriptionMaxCodePoints,
        String descriptionTooLongMessage,
        Integer assignedCategoryId,
        String assignedCategoryName,
        String unmatchedProviders,
        String unknownRecipients,
        ChartCorrection chartCorrection,
        String inboxProviderNo,
        String inboxStatus,
        String todayIsoDate,
        boolean versionHistoryIncomplete,
        List<AssignedProviderRow> assignedProviders,
        List<SubClassRow> subClasses,
        List<AccompanyingObservationRow> accompanyingObservations,
        List<RelatedReportRow> relatedReports,
        List<CommentRow> comments,
        List<CategoryChoiceRow> categories,
        List<VersionHistoryRow> versionHistory) {

    public String statusLabelKey() {
        return HrmReportStatusBanner.classify(reportStatus).labelKey();
    }

    /**
     * Defensive copies for all list fields.
     */
    public HrmReportDisplayViewModel {
        assignedProviders = assignedProviders == null ? List.of() : List.copyOf(assignedProviders);
        subClasses = subClasses == null ? List.of() : List.copyOf(subClasses);
        accompanyingObservations = accompanyingObservations == null ? List.of() : List.copyOf(accompanyingObservations);
        relatedReports = relatedReports == null ? List.of() : List.copyOf(relatedReports);
        comments = comments == null ? List.of() : List.copyOf(comments);
        categories = categories == null ? List.of() : List.copyOf(categories);
        versionHistory = versionHistory == null ? List.of() : List.copyOf(versionHistory);
    }

    /**
     * Classifies how binary media attached to the HRM report is presented.
     */
    public enum BinaryPreviewKind {
        NONE,
        PDF,
        IMAGE,
        DOWNLOAD_ONLY
    }

    /**
     * Assigned provider row rendered in {@code #assignedProviders<id>}.
     */
    public record AssignedProviderRow(
            int mappingId,
            String providerNo,
            String providerName,
            boolean signedOff,
            String signedOffTimestamp) {
    }

    /**
     * Attached subclass assignment row from {@code HRMDocumentSubClass}.
     */
    public record SubClassRow(
            int id,
            String subClass,
            String mnemonic,
            String description,
            String dateTimeDisplay,
            boolean active) {
    }

    /**
     * Accompanying observation row parsed from {@code <OBRContent>}.
     */
    public record AccompanyingObservationRow(
            String subClass,
            String mnemonic,
            String description,
            String observationTimeDisplay) {
    }

    /**
     * Visible related/similar report link row.
     */
    public record RelatedReportRow(
            int id,
            boolean currentReport,
            String reportDateDisplay,
            String description) {
    }

    /**
     * Another version of the report that a user took out of this patient's chart. The new version is filed by the
     * hospital's details all the same, so the reader has to check the chart.
     *
     * @param moved           boolean whether that version is in another chart now
     * @param demographicNo   String the patient of that chart, {@code ""} when none or not open to the reader
     * @param demographicName String that patient's name, {@code ""} likewise
     */
    public record ChartCorrection(boolean moved, String demographicNo, String demographicName) {
    }

    /**
     * Non-deleted comment row rendered in {@code #commentBox}.
     */
    public record CommentRow(
            int id,
            String providerNo,
            String providerName,
            String commentText,
            String commentTimeDisplay) {
    }

    /**
     * Selectable HRM category option.
     */
    public record CategoryChoiceRow(
            int id,
            String categoryName) {
    }

    /**
     * Validated version-history entry rendered in {@code #duplicatesMessage}.
     */
    public record VersionHistoryRow(
            int id,
            String reportDate,
            String received,
            String label) {
    }

    /**
     * Builds an inline access-refused ViewModel without reading report rows or files.
     *
     * @param reportId    int requested report ID
     * @param inboxInline boolean inline flag
     * @param inWindow    boolean popup window flag
     * @return HrmReportDisplayViewModel refusal state
     */
    public static HrmReportDisplayViewModel refused(int reportId, boolean inboxInline, boolean inWindow) {
        return new HrmReportDisplayViewModel(
                true, false, inboxInline, inWindow, reportId,
                "", "", "", "", "", "", "", "", "",
                "", "", "", "", "", "", "",
                false, "", "", false, false, 0,
                BinaryPreviewKind.NONE, false, "", "", "", "",
                255, "", null, "", "", "", null, "", "", "", false,
                List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of());
    }

    /**
     * Builds a ViewModel representing a persisted report row whose XML file could not be parsed.
     *
     * @param reportId    int report ID
     * @param inboxInline boolean inline flag
     * @param inWindow    boolean popup window flag
     * @return HrmReportDisplayViewModel unparseable report state
     */
    public static HrmReportDisplayViewModel unparseable(int reportId, boolean inboxInline, boolean inWindow) {
        return new HrmReportDisplayViewModel(
                false, true, inboxInline, inWindow, reportId,
                "", "", "", "", "", "", "", "", "",
                "", "", "", "", "", "", "",
                false, "", "", false, false, 0,
                BinaryPreviewKind.NONE, false, "", "", "", "",
                255, "", null, "", "", "", null, "", "", "", false,
                List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of());
    }
}
