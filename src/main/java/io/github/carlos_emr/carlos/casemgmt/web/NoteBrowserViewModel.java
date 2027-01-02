/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.casemgmt.web;

import java.util.List;

/**
 * Immutable page model for {@code casemgmt/noteBrowser.jsp}.
 *
 * @param demographicId        canonical positive patient identifier
 * @param patientNameAge       patient display banner string from {@code DemographicNameAgeString}
 * @param chartContext         optional signed chart-program token, or {@code null} when absent
 * @param module               document module name ({@code demographic})
 * @param viewStatus           document status filter ({@code active}, {@code deleted}, or {@code all})
 * @param docView              document type filter ({@code all} or a raw type name)
 * @param sortOrder            document sort order ({@code Content}, {@code Observation}, or {@code Update})
 * @param queueId              default queue identifier for refiling
 * @param hasErrorMessage      whether the request carried an error indicator parameter
 * @param activeView           whether {@code viewStatus} is {@code active}
 * @param deletedView          whether {@code viewStatus} is {@code deleted}
 * @param contentSort          whether {@code sortOrder} is {@code Content}
 * @param docTypes             readable document type names
 * @param queues               available document inbox queues
 * @param documents            domain- and owner-filtered document rows
 * @param notes                sorted encounter note rows
 * @param deleteDocumentPrompt localized confirmation prompt template containing {@code {0}}
 * @since 2027-01-01
 */
public record NoteBrowserViewModel(
        String demographicId,
        String patientNameAge,
        String chartContext,
        String module,
        String viewStatus,
        String docView,
        String sortOrder,
        int queueId,
        boolean hasErrorMessage,
        boolean activeView,
        boolean deletedView,
        boolean contentSort,
        List<String> docTypes,
        List<QueueOption> queues,
        List<DocumentOption> documents,
        List<NoteOption> notes,
        String deleteDocumentPrompt) {

    /**
     * Copies all lists defensively so the model remains immutable.
     */
    public NoteBrowserViewModel {
        docTypes = List.copyOf(docTypes);
        queues = List.copyOf(queues);
        documents = List.copyOf(documents);
        notes = List.copyOf(notes);
    }

    /**
     * Inbox queue choice for the Refile dropdown.
     *
     * @param id   queue numeric identifier
     * @param name queue display name
     */
    public record QueueOption(int id, String name) {
    }

    /**
     * Preformatted document row for the Note Browser list box.
     *
     * @param optionValue      composite {@code docId-contentType} value
     * @param description      full description for the option tooltip and delete confirmation
     * @param dateDisplay      content or update date label matching {@code sortOrder}
     * @param observationDate  observation date string
     * @param docType          document type label
     * @param shortDescription description truncated to 30 characters with ellipsis when longer
     */
    public record DocumentOption(
            String optionValue,
            String description,
            String dateDisplay,
            String observationDate,
            String docType,
            String shortDescription) {
    }

    /**
     * Preformatted encounter note row for the Note Browser list box.
     *
     * @param noteId       note identifier
     * @param dateLabel    formatted observation date in the request locale
     * @param providerName note author display name
     */
    public record NoteOption(String noteId, String dateLabel, String providerName) {
    }
}
