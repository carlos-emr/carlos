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
 * Modifications by CARLOS Contributors, 2026: derived from addedithtmldocument.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.documentManager;

import java.util.ArrayList;
import java.util.List;

/**
 * Immutable page model for {@code documentManager/addedithtmldocument.jsp}.
 *
 * @param editDocumentNo    document number being edited, or empty when creating a new HTML document
 * @param formAction        POST target name ({@code updateHtmlDocument} or {@code addHtmlDocument})
 * @param module            effective module name
 * @param moduleId          module owner identifier
 * @param function          form module name
 * @param functionId        form module owner identifier
 * @param docType           selected document type
 * @param docClass          selected report class
 * @param docSubClass       report subclass text
 * @param docDesc           document description
 * @param docCreator        creator provider number
 * @param docCreatorName    resolved creator display name
 * @param responsibleId     responsible provider number
 * @param lastUpdate        formatted timestamp or {@code "--"}
 * @param contentDateTime   formatted content timestamp
 * @param source            source author text
 * @param sourceFacility    source facility text
 * @param observationDate   observation date string
 * @param docPublic         {@code "checked"} when marked public
 * @param reviewerId        primary reviewer provider number
 * @param reviewerName      resolved primary reviewer display name
 * @param reviewDateTime    primary review timestamp string
 * @param html              HTML content body
 * @param contentRevision   stored or echoed content revision hash
 * @param metadataRevision  stored or echoed metadata revision hash
 * @param sourceUnavailable {@code true} when baseline content revision could not be read
 * @param oldDoc            {@code true} when editing an existing HTML document
 * @param providerModule    {@code true} when editing under a provider module
 * @param htmlError         {@code true} when {@code uploaderror} or {@code urlmissing} is present
 * @param descError         {@code true} when {@code descmissing} or {@code desctoolong} is present
 * @param errorKeys         localized message keys for reported errors
 * @param docTypes          selectable document types
 * @param reportClasses     collapsed report class options
 * @param providers         selectable responsible providers
 * @param settings          JSON configuration for {@code addedithtmldocument.js}
 * @since 2027-01-01
 */
public record AddEditHtmlViewModel(
        String editDocumentNo,
        String formAction,
        String module,
        String moduleId,
        String function,
        String functionId,
        String docType,
        String docClass,
        String docSubClass,
        String docDesc,
        String docCreator,
        String docCreatorName,
        String responsibleId,
        String lastUpdate,
        String contentDateTime,
        String source,
        String sourceFacility,
        String observationDate,
        String docPublic,
        String reviewerId,
        String reviewerName,
        String reviewDateTime,
        String html,
        String contentRevision,
        String metadataRevision,
        boolean sourceUnavailable,
        boolean oldDoc,
        boolean providerModule,
        boolean htmlError,
        boolean descError,
        List<String> errorKeys,
        List<String> docTypes,
        List<String> reportClasses,
        List<ProviderOption> providers,
        Settings settings) {

    /** Compact constructor enforcing immutable copies and non-null defaults. */
    public AddEditHtmlViewModel {
        editDocumentNo = nonNull(editDocumentNo);
        formAction = nonNull(formAction);
        module = nonNull(module);
        moduleId = nonNull(moduleId);
        function = nonNull(function);
        functionId = nonNull(functionId);
        docType = nonNull(docType);
        docClass = nonNull(docClass);
        docSubClass = nonNull(docSubClass);
        docDesc = nonNull(docDesc);
        docCreator = nonNull(docCreator);
        docCreatorName = nonNull(docCreatorName);
        responsibleId = nonNull(responsibleId);
        lastUpdate = nonNull(lastUpdate);
        contentDateTime = nonNull(contentDateTime);
        source = nonNull(source);
        sourceFacility = nonNull(sourceFacility);
        observationDate = nonNull(observationDate);
        docPublic = nonNull(docPublic);
        reviewerId = nonNull(reviewerId);
        reviewerName = nonNull(reviewerName);
        reviewDateTime = nonNull(reviewDateTime);
        html = nonNull(html);
        contentRevision = nonNull(contentRevision);
        metadataRevision = nonNull(metadataRevision);
        errorKeys = errorKeys == null ? List.of() : List.copyOf(errorKeys);
        docTypes = docTypes == null ? List.of() : List.copyOf(docTypes);
        reportClasses = reportClasses == null ? List.of() : List.copyOf(reportClasses);
        providers = providers == null ? List.of() : List.copyOf(providers);
    }

    /** Convenience flag for the public checkbox. */
    public boolean publicChecked() {
        return "checked".equals(docPublic);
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
     * Script settings serialized via {@code carlos:forJsonAttribute}.
     *
     * @param subClasses           subclass autocomplete suggestions
     * @param defaultDesc          default title placeholder
     * @param defaultType          default configured document type
     * @param descriptionMaxLength maximum code-point length for {@code docDesc}
     */
    public record Settings(List<String> subClasses, String defaultDesc, String defaultType, int descriptionMaxLength) {
        public Settings {
            subClasses = subClasses == null ? List.of() : new ArrayList<>(subClasses);
            subClasses = List.copyOf(subClasses);
            defaultDesc = nonNull(defaultDesc);
            defaultType = nonNull(defaultType);
        }
    }
}
