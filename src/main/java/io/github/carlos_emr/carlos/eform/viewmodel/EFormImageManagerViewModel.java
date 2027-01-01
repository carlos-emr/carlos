/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 */
package io.github.carlos_emr.carlos.eform.viewmodel;

import java.util.List;

/**
 * Immutable page model for the eForm Image Library ({@code efmimagemanager.jsp}).
 *
 * @param ajaxFragment      whether rendered as an AJAX fragment inside the Administration panel
 * @param scheduleNavActive whether the schedule navigation shell flag is active
 * @param scheduleNavSuffix {@code "?scheduleNav=1"} when active, otherwise {@code ""}
 * @param images            sorted list of image entries in the eForm images directory
 * @param settings          values passed to the external page script as JSON
 * @since 2027-01-01
 */
public record EFormImageManagerViewModel(
        boolean ajaxFragment,
        boolean scheduleNavActive,
        String scheduleNavSuffix,
        List<ImageRow> images,
        Settings settings) {

    public EFormImageManagerViewModel {
        scheduleNavSuffix = scheduleNavSuffix == null ? "" : scheduleNavSuffix;
        images = images == null ? List.of() : List.copyOf(images);
    }

    public boolean isAjaxFragment() {
        return ajaxFragment;
    }

    public boolean isScheduleNavActive() {
        return scheduleNavActive;
    }

    public String getScheduleNavSuffix() {
        return scheduleNavSuffix;
    }

    public List<ImageRow> getImages() {
        return images;
    }

    public Settings getSettings() {
        return settings;
    }

    /**
     * One image entry in the library table.
     *
     * @param name    raw filename
     * @param fileUrl display URL with URI-component encoded filename
     */
    public record ImageRow(String name, String fileUrl) {

        public ImageRow {
            name = name == null ? "" : name;
            fileUrl = fileUrl == null ? "" : fileUrl;
        }

        public String getName() {
            return name;
        }

        public String getFileUrl() {
            return fileUrl;
        }
    }

    /**
     * Client-side settings serialized as JSON onto the page root element.
     *
     * @param contextPath                   servlet context path
     * @param deleteUrl                     POST endpoint for deleting an image
     * @param confirmDeleteMessage          localized delete confirmation prompt
     * @param deleteTokenUnavailableMessage localized alert when CSRF token cannot be fetched
     */
    public record Settings(
            String contextPath,
            String deleteUrl,
            String confirmDeleteMessage,
            String deleteTokenUnavailableMessage) {
    }
}
