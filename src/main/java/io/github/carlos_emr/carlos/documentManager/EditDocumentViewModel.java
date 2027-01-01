/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Modifications by CARLOS Contributors, 2026: derived from editDocument.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.documentManager;

import java.util.List;

/**
 * Immutable page model for {@code documentManager/editDocument.jsp}.
 *
 * @param editDocumentNo    document number being edited, or empty when unavailable
 * @param module            request module name
 * @param moduleId          request module owner identifier
 * @param function          document module stored in the form
 * @param functionId        document module owner stored in the form
 * @param docType           selected document type
 * @param docClass          selected report class
 * @param docSubClass       report subclass text
 * @param docDesc           document description
 * @param observationDate   observation date string
 * @param docCreator        creator provider number
 * @param docCreatorName    resolved creator display name
 * @param responsibleId     responsible provider number
 * @param lastUpdate        formatted last update timestamp
 * @param contentDateTime   formatted content update timestamp
 * @param source            source author text
 * @param sourceFacility    source facility text
 * @param docPublic         {@code "checked"} when marked public
 * @param fileName          display filename (unwrapping filed incoming storage prefixes)
 * @param restrictToProgram whether the document is restricted to its program
 * @param receivedDate      received date string
 * @param abnormal          {@code "checked"} when abnormal is ticked
 * @param reviewerId        primary reviewer provider number
 * @param reviewerName      resolved primary reviewer display name
 * @param reviewDateTime    primary review timestamp string
 * @param contentRevision   stored or echoed content revision hash
 * @param metadataRevision  stored or echoed metadata revision hash
 * @param sourceUnavailable {@code true} when baseline content revision could not be read
 * @param providerModule    {@code true} when editing under a provider module
 * @param updatableContent  {@code true} when {@code ALLOW_UPDATE_DOCUMENT_CONTENT} is enabled
 * @param reviewedByMe      {@code true} when the signed-in provider already reviewed this document
 * @param canUpdate         {@code true} when {@code editDocumentNo} is non-empty
 * @param typeMissing       {@code true} when validation reported {@code typemissing}
 * @param descError         {@code true} when validation reported {@code descmissing} or {@code desctoolong}
 * @param uploadError       {@code true} when validation reported {@code uploaderror}
 * @param errorKeys         localized message keys for all reported errors
 * @param docTypes          selectable document types
 * @param reportClasses     collapsed report class options
 * @param providers         available responsible providers
 * @param extraReviewers    additional reviewer records
 * @param settings          JSON configuration passed to {@code editDocument.js}
 * @since 2027-01-01
 */
public record EditDocumentViewModel(
        String editDocumentNo,
        String module,
        String moduleId,
        String function,
        String functionId,
        String docType,
        String docClass,
        String docSubClass,
        String docDesc,
        String observationDate,
        String docCreator,
        String docCreatorName,
        String responsibleId,
        String lastUpdate,
        String contentDateTime,
        String source,
        String sourceFacility,
        String docPublic,
        String fileName,
        boolean restrictToProgram,
        String receivedDate,
        String abnormal,
        String reviewerId,
        String reviewerName,
        String reviewDateTime,
        String contentRevision,
        String metadataRevision,
        boolean sourceUnavailable,
        boolean providerModule,
        boolean updatableContent,
        boolean reviewedByMe,
        boolean canUpdate,
        boolean typeMissing,
        boolean descError,
        boolean uploadError,
        List<String> errorKeys,
        List<String> docTypes,
        List<String> reportClasses,
        List<ProviderOption> providers,
        List<ExtraReviewerRow> extraReviewers,
        Settings settings) {

    /** Compact constructor enforcing immutable copies and non-null defaults. */
    public EditDocumentViewModel {
        editDocumentNo = nonNull(editDocumentNo);
        module = nonNull(module);
        moduleId = nonNull(moduleId);
        function = nonNull(function);
        functionId = nonNull(functionId);
        docType = nonNull(docType);
        docClass = nonNull(docClass);
        docSubClass = nonNull(docSubClass);
        docDesc = nonNull(docDesc);
        observationDate = nonNull(observationDate);
        docCreator = nonNull(docCreator);
        docCreatorName = nonNull(docCreatorName);
        responsibleId = nonNull(responsibleId);
        lastUpdate = nonNull(lastUpdate);
        contentDateTime = nonNull(contentDateTime);
        source = nonNull(source);
        sourceFacility = nonNull(sourceFacility);
        docPublic = nonNull(docPublic);
        fileName = nonNull(fileName);
        receivedDate = nonNull(receivedDate);
        abnormal = nonNull(abnormal);
        reviewerId = nonNull(reviewerId);
        reviewerName = nonNull(reviewerName);
        reviewDateTime = nonNull(reviewDateTime);
        contentRevision = nonNull(contentRevision);
        metadataRevision = nonNull(metadataRevision);
        errorKeys = errorKeys == null ? List.of() : List.copyOf(errorKeys);
        docTypes = docTypes == null ? List.of() : List.copyOf(docTypes);
        reportClasses = reportClasses == null ? List.of() : List.copyOf(reportClasses);
        providers = providers == null ? List.of() : List.copyOf(providers);
        extraReviewers = extraReviewers == null ? List.of() : List.copyOf(extraReviewers);
    }

    /** Convenience flag for checkbox rendering. */
    public boolean publicChecked() {
        return "checked".equals(docPublic);
    }

    /** Convenience flag for abnormal checkbox rendering. */
    public boolean abnormalChecked() {
        return "checked".equals(abnormal);
    }

    private static String nonNull(String value) {
        return value == null ? "" : value;
    }

    /**
     * Selectable responsible provider option.
     *
     * @param providerNo provider number
     * @param lastName   last name
     * @param firstName  first name
     */
    public record ProviderOption(String providerNo, String lastName, String firstName) {
        public ProviderOption {
            providerNo = nonNull(providerNo);
            lastName = nonNull(lastName);
            firstName = nonNull(firstName);
        }
    }

    /**
     * One additional reviewer attestation row.
     *
     * @param providerName   resolved reviewer name
     * @param reviewDateTime timestamp string
     */
    public record ExtraReviewerRow(String providerName, String reviewDateTime) {
        public ExtraReviewerRow {
            providerName = nonNull(providerName);
            reviewDateTime = nonNull(reviewDateTime);
        }
    }

    /**
     * Script settings serialized via {@code carlos:forJsonAttribute}.
     *
     * @param subClasses           subclass autocomplete options
     * @param descriptionMaxLength maximum code-point length for {@code docDesc}
     */
    public record Settings(List<String> subClasses, int descriptionMaxLength) {
        public Settings {
            subClasses = subClasses == null ? List.of() : List.copyOf(subClasses);
        }
    }
}
