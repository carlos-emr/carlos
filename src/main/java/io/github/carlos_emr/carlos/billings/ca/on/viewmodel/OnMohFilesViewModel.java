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

/**
 * Immutable page view model for {@code WEB-INF/jsp/billing/CA/ON/viewMOHFiles.jsp}.
 *
 * @param selectedFolder String active EDT folder enum name (uppercase)
 * @param inbox boolean {@code true} when viewing INBOX
 * @param archive boolean {@code true} when viewing ARCHIVE
 * @param outbox boolean {@code true} when viewing OUTBOX
 * @param sent boolean {@code true} when viewing SENT
 * @param providesAccessToFiles boolean {@code true} when direct view/download links are permitted
 * @param files List&lt;OnMohFileEntryDto&gt; immutable file listing snapshot
 * @param errorMessages List&lt;String&gt; immutable flash error messages popped from session
 * @param infoMessages List&lt;String&gt; immutable flash info messages popped from session
 * @param projectHome String configured CARLOS {@code project_home} property
 * @param unzipMessage String optional top-level unzip operator notice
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
        List<String> errorMessages,
        List<String> infoMessages,
        String projectHome,
        String unzipMessage) {

    public OnMohFilesViewModel {
        selectedFolder = selectedFolder == null ? "" : selectedFolder;
        files = files == null ? List.of() : List.copyOf(files);
        errorMessages = errorMessages == null ? List.of() : List.copyOf(errorMessages);
        infoMessages = infoMessages == null ? List.of() : List.copyOf(infoMessages);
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

    public List<String> getErrorMessages() {
        return errorMessages;
    }

    public List<String> getInfoMessages() {
        return infoMessages;
    }

    public String getProjectHome() {
        return projectHome;
    }

    public String getUnzipMessage() {
        return unzipMessage;
    }
}
