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
package io.github.carlos_emr.carlos.billings.ca.on.viewmodel;

import java.util.List;

import io.github.carlos_emr.carlos.billings.ca.on.dto.OnMohFileEntryDto;

/**
 * Immutable view model for {@code /WEB-INF/jsp/billing/CA/ON/viewMOHFiles.jsp}.
 *
 * @param selectedFolder uppercase {@link io.github.carlos_emr.carlos.billings.ca.on.service.OnEdtFolder} name
 * @param inbox true when viewing {@code INBOX}
 * @param archive true when viewing {@code ARCHIVE}
 * @param outbox true when viewing {@code OUTBOX}
 * @param sent true when viewing {@code SENT}
 * @param providesAccessToFiles true when direct file view/download links are permitted
 * @param files immutable list of directory entries ordered newest-first
 * @param projectHome configured {@code project_home} property value
 * @param unzipMessage optional unzip status/error message for the rendered view
 * @since 2026-12-18
 */
public record OnMohFilesViewModel(
        String selectedFolder,
        boolean inbox,
        boolean archive,
        boolean outbox,
        boolean sent,
        boolean providesAccessToFiles,
        List<OnMohFileEntryDto> files,
        String projectHome,
        String unzipMessage) {

    public OnMohFilesViewModel {
        selectedFolder = selectedFolder == null ? "" : selectedFolder;
        files = files == null ? List.of() : List.copyOf(files);
        projectHome = projectHome == null ? "" : projectHome;
        unzipMessage = unzipMessage == null ? "" : unzipMessage;
    }

    public String getSelectedFolder() {
        return selectedFolder;
    }

    public boolean isInbox() {
        return inbox;
    }

    public boolean isArchive() {
        return archive;
    }

    public boolean isOutbox() {
        return outbox;
    }

    public boolean isSent() {
        return sent;
    }

    public boolean isProvidesAccessToFiles() {
        return providesAccessToFiles;
    }

    public List<OnMohFileEntryDto> getFiles() {
        return files;
    }

    public String getProjectHome() {
        return projectHome;
    }

    public String getUnzipMessage() {
        return unzipMessage;
    }
}
