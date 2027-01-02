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
 * Modifications by CARLOS Contributors, 2026: derived from showDocument.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.documentManager;

import java.util.List;

/**
 * Immutable page model for {@code documentManager/showDocument.jsp}.
 *
 * @param inWindow              {@code true} when rendered as a standalone popup window
 * @param inQueue               raw {@code inQueue} parameter
 * @param inQueueFlag           {@code true} when {@code inQueue} is present
 * @param docId                 document identifier
 * @param providerNo            logged-in provider number
 * @param demographicId         linked demographic identifier (or {@code "-1"})
 * @param linkedToDemographic   {@code true} when filed to a patient
 * @param demoName              patient display name
 * @param mrpProviderName       formatted MRP suffix when linked
 * @param displayDocumentAs     {@code "IMAGE"} or {@code "PDF"}
 * @param imageMode             {@code true} when displaying page images
 * @param skipComment           {@code true} when acknowledging without comment prompt
 * @param contentType           MIME subtype after {@code '/'}
 * @param dateTimeStamp         upload timestamp display string
 * @param numOfPage             total page count
 * @param numOfPageStr          page count label ({@code "unknown"} when zero)
 * @param multiPage             {@code true} when {@code numOfPage > 1}
 * @param sourceRevision        current stored file revision hash (empty if unreadable)
 * @param docType               stored document type
 * @param docDescription        document description
 * @param observationDate       observation date string
 * @param creatorName           document creator display name
 * @param docCommentTxt         logged-in provider's existing comment
 * @param ackedOrFiled          {@code true} when already acknowledged or filed by current provider
 * @param faxEnabled            {@code true} when faxing is enabled and user has {@code _fax} read
 * @param docIsPdf              {@code true} when content type is {@code application/pdf}
 * @param canAnnotate           {@code true} when PDF and user has {@code _edoc} write
 * @param canChangeFiledPatient {@code true} when filed patient may be reassigned
 * @param updatableContent      {@code true} when split/rotate controls are visible
 * @param showTicklerBanner     {@code true} when user has {@code _tickler} read and ticklers exist
 * @param queueId               default selected queue id
 * @param refileDisabled        {@code true} when already refiled into default queue
 * @param imageUrl              first-page preview URL
 * @param downloadUrl           full download/print URL
 * @param faxUrl                fax preparation URL
 * @param annotateUrl           annotation viewer URL
 * @param eChartBaseUrl         patient eChart popup base URL (ends with {@code demographicNo=})
 * @param ticklersUrl           patient ticklers popup URL
 * @param nextApptText          next appointment display string
 * @param docTypes              selectable document types (including retired stored type)
 * @param queues                queue selector entries with refile flags
 * @param macros                configured lab/document macros
 * @param ticklers              pending tickler links for the banner
 * @param linkedProviders       linked routing providers with unlink metadata
 * @param acknowledgements      acknowledgement status rows
 * @param appointments          recent appointment history rows
 * @param settings              JSON configuration for {@code showDocumentViewer.js}
 * @since 2027-01-01
 */
public record ShowDocumentViewModel(
        boolean inWindow,
        String inQueue,
        boolean inQueueFlag,
        String docId,
        String providerNo,
        String demographicId,
        boolean linkedToDemographic,
        String demoName,
        String mrpProviderName,
        String displayDocumentAs,
        boolean imageMode,
        boolean skipComment,
        String contentType,
        String dateTimeStamp,
        int numOfPage,
        String numOfPageStr,
        boolean multiPage,
        String sourceRevision,
        String docType,
        String docDescription,
        String observationDate,
        String creatorName,
        String docCommentTxt,
        boolean ackedOrFiled,
        boolean faxEnabled,
        boolean docIsPdf,
        boolean canAnnotate,
        boolean canChangeFiledPatient,
        boolean updatableContent,
        boolean showTicklerBanner,
        int queueId,
        boolean refileDisabled,
        String imageUrl,
        String downloadUrl,
        String faxUrl,
        String annotateUrl,
        String eChartBaseUrl,
        String ticklersUrl,
        String nextApptText,
        List<String> docTypes,
        List<QueueOption> queues,
        List<MacroOption> macros,
        List<TicklerLink> ticklers,
        List<LinkedProvider> linkedProviders,
        List<AckRow> acknowledgements,
        List<AppointmentRow> appointments,
        Settings settings) {

    /** Compact constructor enforcing immutable copies and non-null defaults. */
    public ShowDocumentViewModel {
        inQueue = nonNull(inQueue);
        docId = nonNull(docId);
        providerNo = nonNull(providerNo);
        demographicId = nonNull(demographicId);
        demoName = nonNull(demoName);
        mrpProviderName = nonNull(mrpProviderName);
        displayDocumentAs = nonNull(displayDocumentAs);
        contentType = nonNull(contentType);
        dateTimeStamp = nonNull(dateTimeStamp);
        numOfPageStr = nonNull(numOfPageStr);
        sourceRevision = nonNull(sourceRevision);
        docType = nonNull(docType);
        docDescription = nonNull(docDescription);
        observationDate = nonNull(observationDate);
        creatorName = nonNull(creatorName);
        docCommentTxt = nonNull(docCommentTxt);
        imageUrl = nonNull(imageUrl);
        downloadUrl = nonNull(downloadUrl);
        faxUrl = nonNull(faxUrl);
        annotateUrl = nonNull(annotateUrl);
        eChartBaseUrl = nonNull(eChartBaseUrl);
        ticklersUrl = nonNull(ticklersUrl);
        nextApptText = nonNull(nextApptText);
        docTypes = docTypes == null ? List.of() : List.copyOf(docTypes);
        queues = queues == null ? List.of() : List.copyOf(queues);
        macros = macros == null ? List.of() : List.copyOf(macros);
        ticklers = ticklers == null ? List.of() : List.copyOf(ticklers);
        linkedProviders = linkedProviders == null ? List.of() : List.copyOf(linkedProviders);
        acknowledgements = acknowledgements == null ? List.of() : List.copyOf(acknowledgements);
        appointments = appointments == null ? List.of() : List.copyOf(appointments);
    }

    private static String nonNull(String value) {
        return value == null ? "" : value;
    }

    /** Queue selector entry. */
    public record QueueOption(int id, String name, boolean alreadyRefiled) {
        public QueueOption {
            name = nonNull(name);
        }
    }

    /** Configured document macro entry. */
    public record MacroOption(String name, boolean closeOnSuccess) {
        public MacroOption {
            name = nonNull(name);
        }
    }

    /** Pending tickler link rendered inside the alert banner. */
    public record TicklerLink(String url, String message) {
        public TicklerLink {
            url = nonNull(url);
            message = nonNull(message);
        }
    }

    /** Linked routing provider with unlink metadata. */
    public record LinkedProvider(String providerNo, String label) {
        public LinkedProvider {
            providerNo = nonNull(providerNo);
            label = nonNull(label);
        }
    }

    /** One acknowledgement row. */
    public record AckRow(String providerNo, String providerName, String statusKey, String timestamp, String comment) {
        public AckRow {
            providerNo = nonNull(providerNo);
            providerName = nonNull(providerName);
            statusKey = nonNull(statusKey);
            timestamp = nonNull(timestamp);
            comment = nonNull(comment);
        }
    }

    /** One appointment history row. */
    public record AppointmentRow(String date, String startTime, String providerName, String statusKey,
            boolean highlight) {
        public AppointmentRow {
            date = nonNull(date);
            startTime = nonNull(startTime);
            providerName = nonNull(providerName);
            statusKey = nonNull(statusKey);
        }
    }

    /**
     * JSON configuration for {@code showDocumentViewer.js}.
     *
     * @param contextPath       servlet context path
     * @param inWindow          whether opened as a standalone window
     * @param inQueue           optional queue identifier string
     * @param inQueueFlag       whether {@code inQueue} was supplied
     * @param docId             document identifier
     * @param providerNo        logged-in provider number
     * @param skipComment       whether acknowledge skips comment prompt
     * @param displayDocumentAs {@code "IMAGE"} or {@code "PDF"}
     * @param demoName          patient display name
     */
    public record Settings(
            String contextPath,
            boolean inWindow,
            String inQueue,
            boolean inQueueFlag,
            String docId,
            String providerNo,
            boolean skipComment,
            String displayDocumentAs,
            String demoName) {
        public Settings {
            contextPath = nonNull(contextPath);
            inQueue = nonNull(inQueue);
            docId = nonNull(docId);
            providerNo = nonNull(providerNo);
            displayDocumentAs = nonNull(displayDocumentAs);
            demoName = nonNull(demoName);
        }
    }
}
