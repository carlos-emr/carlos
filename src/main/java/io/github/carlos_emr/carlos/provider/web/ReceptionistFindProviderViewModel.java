/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.provider.web;

import java.util.List;

/**
 * Immutable view model for the provider/group search popup rendered by
 * {@code provider/receptionistfindprovider.jsp}.
 *
 * @param keywords  original search text entered by the user
 * @param rows      matching provider and/or group rows visible to the current user
 * @param config    client-side selection configuration serialized via {@code carlos:forJsonAttribute}
 * @since 2026-12-31
 */
public record ReceptionistFindProviderViewModel(
        String keywords,
        List<ResultRow> rows,
        SelectionConfig config) {

    public ReceptionistFindProviderViewModel {
        rows = List.copyOf(rows);
    }

    /**
     * One rendered search result row.
     *
     * @param id          provider number or group number
     * @param lastName    provider last name, or empty for group rows
     * @param firstName   provider first name, or empty for group rows
     * @param displayName formatted {@code "lastName, firstName"} label used by caller selection modes
     * @param groupRow    whether the row spans three columns as a group match
     * @param shaded      whether alternating row shading applies
     */
    public record ResultRow(
            String id,
            String lastName,
            String firstName,
            String displayName,
            boolean groupRow,
            boolean shaded) {
    }

    /**
     * Auto-selection payload when exactly one result row is returned.
     *
     * @param id          provider number or group number
     * @param displayName formatted display name for custom/caisi callers
     */
    public record AutoSelect(String id, String displayName) {
    }

    /**
     * Configuration consumed by {@code /js/provider/receptionistFindProvider.js}.
     *
     * @param contextPath                  application context path
     * @param providerNo                   signed-in provider number
     * @param startHour                    provider schedule start hour
     * @param endHour                      provider schedule end hour
     * @param everyMin                     provider schedule slot length in minutes
     * @param defaultServiceType           default billing service type
     * @param caisi                        whether the popup fills the CAISI tickler form
     * @param custom                       whether the popup fills a custom opener form (e.g. Manage Contacts)
     * @param form                         target opener form name in custom mode
     * @param elementName                  target opener display-name element in custom mode
     * @param elementId                    target opener ID element in custom mode
     * @param missingSecurityTokenMessage  localized alert when CSRF token is absent
     * @param missingFormConfigMessage     localized alert when custom form config is incomplete
     * @param autoSelect                   single result to select automatically on load, or {@code null}
     */
    public record SelectionConfig(
            String contextPath,
            String providerNo,
            int startHour,
            int endHour,
            int everyMin,
            String defaultServiceType,
            boolean caisi,
            boolean custom,
            String form,
            String elementName,
            String elementId,
            String missingSecurityTokenMessage,
            String missingFormConfigMessage,
            AutoSelect autoSelect) {
    }
}
