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
 * Modifications by CARLOS Contributors, 2026: derived from MultiPageDocDisplay.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.documentManager;

import java.util.List;

/**
 * Immutable page model for {@code documentManager/MultiPageDocDisplay.jsp}.
 *
 * @param docId            document identifier
 * @param demographicId    linked patient identifier (or {@code "-1"})
 * @param demoName         resolved patient display name
 * @param providerNo       provider identifier parameter
 * @param searchProviderNo search provider parameter
 * @param status           status parameter
 * @param dateTimeStamp    upload timestamp display string
 * @param contentType      content subtype after {@code '/'}
 * @param numOfPage        page count
 * @param numOfPageStr     page count label ({@code "unknown"} when zero)
 * @param multiPage        {@code true} when {@code numOfPage > 1}
 * @param docType          stored document type
 * @param docDescription   document description
 * @param observationDate  observation date string
 * @param creatorName      creator display name
 * @param imageUrl         first-page preview image URL
 * @param downloadUrl      full document download/print URL
 * @param curAckStatus     current provider's acknowledgement status
 * @param nextApptText     next appointment display string
 * @param hasPatient       {@code true} when linked to a patient
 * @param showDelete       {@code true} when Delete button may be displayed
 * @param msgUrl           patient message popup URL
 * @param ticklerUrl       patient tickler popup URL
 * @param eChartUrl        patient encounter popup URL
 * @param docTypes         selectable document types (including retired stored type)
 * @param linkedProviders  linked routing provider labels
 * @param acknowledgements acknowledgement status rows
 * @param settings         JSON configuration for {@code multiPageDocDisplay.js}
 * @since 2027-01-01
 */
public record MultiPageDocDisplayViewModel(
        String docId,
        String demographicId,
        String demoName,
        String providerNo,
        String searchProviderNo,
        String status,
        String dateTimeStamp,
        String contentType,
        int numOfPage,
        String numOfPageStr,
        boolean multiPage,
        String docType,
        String docDescription,
        String observationDate,
        String creatorName,
        String imageUrl,
        String downloadUrl,
        String curAckStatus,
        String nextApptText,
        boolean hasPatient,
        boolean showDelete,
        String msgUrl,
        String ticklerUrl,
        String eChartUrl,
        List<String> docTypes,
        List<String> linkedProviders,
        List<AckRow> acknowledgements,
        Settings settings) {

    /** Compact constructor enforcing immutable copies and non-null defaults. */
    public MultiPageDocDisplayViewModel {
        docId = nonNull(docId);
        demographicId = nonNull(demographicId);
        demoName = nonNull(demoName);
        providerNo = nonNull(providerNo);
        searchProviderNo = nonNull(searchProviderNo);
        status = nonNull(status);
        dateTimeStamp = nonNull(dateTimeStamp);
        contentType = nonNull(contentType);
        numOfPageStr = nonNull(numOfPageStr);
        docType = nonNull(docType);
        docDescription = nonNull(docDescription);
        observationDate = nonNull(observationDate);
        creatorName = nonNull(creatorName);
        imageUrl = nonNull(imageUrl);
        downloadUrl = nonNull(downloadUrl);
        curAckStatus = nonNull(curAckStatus);
        nextApptText = nonNull(nextApptText);
        msgUrl = nonNull(msgUrl);
        ticklerUrl = nonNull(ticklerUrl);
        eChartUrl = nonNull(eChartUrl);
        docTypes = docTypes == null ? List.of() : List.copyOf(docTypes);
        linkedProviders = linkedProviders == null ? List.of() : List.copyOf(linkedProviders);
        acknowledgements = acknowledgements == null ? List.of() : List.copyOf(acknowledgements);
    }

    private static String nonNull(String value) {
        return value == null ? "" : value;
    }

    /**
     * One acknowledgement status entry.
     *
     * @param providerName provider display name
     * @param statusLabel  human-readable status text
     * @param timestamp    timestamp string
     * @param comment      comment text (or {@code "no comment"})
     */
    public record AckRow(String providerName, String statusLabel, String timestamp, String comment) {
        public AckRow {
            providerName = nonNull(providerName);
            statusLabel = nonNull(statusLabel);
            timestamp = nonNull(timestamp);
            comment = nonNull(comment);
        }
    }

    /**
     * Script settings serialized via {@code carlos:forJsonAttribute}.
     *
     * @param contextPath  application context path
     * @param docId        document identifier
     * @param totalPage    total number of pages
     * @param providerNo   provider number
     * @param curAckStatus current acknowledgement status
     */
    public record Settings(String contextPath, String docId, int totalPage, String providerNo, String curAckStatus) {
        public Settings {
            contextPath = nonNull(contextPath);
            docId = nonNull(docId);
            providerNo = nonNull(providerNo);
            curAckStatus = nonNull(curAckStatus);
        }
    }
}
