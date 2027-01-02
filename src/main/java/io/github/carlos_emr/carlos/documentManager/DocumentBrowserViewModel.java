/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.documentManager;

import java.util.List;

/**
 * Immutable page model for {@code documentManager/documentBrowser.jsp}.
 *
 * @param demographicId       resolved patient identifier, or empty when browsing non-patient documents
 * @param categoryKey         normalized scope token ({@code private} or {@code public}), or original key if unsupported
 * @param categoryScope       {@code private}, {@code public}, or {@code null} for unsupported categories
 * @param errorMessage        optional refile error message supplied via redirect query parameter
 * @param queues              available intake queues for the Refile dropdown
 * @param queueId             default selected queue identifier
 * @param viewStatus          active document status filter ({@code active}, {@code deleted}, or {@code all})
 * @param view                URL-decoded document type filter ({@code all} or a doctype name)
 * @param module              module name ({@code demographic}, {@code provider}, or {@code providers})
 * @param moduleId            owner identifier within {@code module}
 * @param nameAge             formatted patient name/age/sex label when viewing demographic documents
 * @param winWidth            validated popup width digits, or empty
 * @param winHeight           validated popup height digits, or empty
 * @param sortOrder           active sort order ({@code Content}, {@code Observation}, or {@code Update})
 * @param docTypes            selectable document type filters for the module
 * @param docs                document rows matching the current filter and scope
 * @param unsupportedCategory {@code true} when {@code categoryScope} is {@code null}
 * @param demographicModule   {@code true} when {@code module} is {@code demographic}
 * @param activeView          {@code true} when {@code viewStatus} is {@code active}
 * @param deletedView         {@code true} when {@code viewStatus} is {@code deleted}
 * @param contentSort         {@code true} when {@code sortOrder} is {@code Content}
 * @since 2026-12-31
 */
public record DocumentBrowserViewModel(
        String demographicId,
        String categoryKey,
        String categoryScope,
        String errorMessage,
        List<QueueOption> queues,
        int queueId,
        String viewStatus,
        String view,
        String module,
        String moduleId,
        String nameAge,
        String winWidth,
        String winHeight,
        String sortOrder,
        List<DocTypeOption> docTypes,
        List<DocumentRow> docs,
        boolean unsupportedCategory,
        boolean demographicModule,
        boolean activeView,
        boolean deletedView,
        boolean contentSort) {

    /** Compact constructor enforcing immutable defensive copies and non-null defaults. */
    public DocumentBrowserViewModel {
        demographicId = nonNull(demographicId);
        categoryKey = nonNull(categoryKey);
        errorMessage = nonNull(errorMessage);
        queues = queues == null ? List.of() : List.copyOf(queues);
        viewStatus = nonNull(viewStatus);
        view = nonNull(view);
        module = nonNull(module);
        moduleId = nonNull(moduleId);
        nameAge = nonNull(nameAge);
        winWidth = nonNull(winWidth);
        winHeight = nonNull(winHeight);
        sortOrder = nonNull(sortOrder);
        docTypes = docTypes == null ? List.of() : List.copyOf(docTypes);
        docs = docs == null ? List.of() : List.copyOf(docs);
    }

    private static String nonNull(String value) {
        return value == null ? "" : value;
    }

    /**
     * Queue entry for the Refile selector.
     *
     * @param id   queue numeric identifier
     * @param name display name of the queue
     */
    public record QueueOption(int id, String name) {
        public QueueOption {
            name = name == null ? "" : name;
        }
    }

    /**
     * Document type filter link entry.
     *
     * @param name        raw document type label
     * @param encodedName UTF-8 URL-encoded document type value
     */
    public record DocTypeOption(String name, String encodedName) {
        public DocTypeOption {
            name = name == null ? "" : name;
            encodedName = encodedName == null ? "" : encodedName;
        }
    }

    /**
     * One document row displayed in the browser multi-select list.
     *
     * @param value           option value formatted as {@code docId-contentType}
     * @param dateDisplay     formatted content date or timestamp matching the active sort order
     * @param observationDate formatted observation date string
     * @param type            document type label
     * @param description     document description
     */
    public record DocumentRow(String value, String dateDisplay, String observationDate, String type,
            String description) {
        public DocumentRow {
            value = value == null ? "" : value;
            dateDisplay = dateDisplay == null ? "" : dateDisplay;
            observationDate = observationDate == null ? "" : observationDate;
            type = type == null ? "" : type;
            description = description == null ? "" : description;
        }
    }
}
