/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.on.viewmodel;

import java.util.List;

/**
 * Immutable view model for {@code /WEB-INF/jsp/billing/CA/ON/viewMOHFiles.jsp}.
 *
 * @param selectedFolder String canonical lowercase folder code ({@code inbox}, {@code outbox}, {@code sent}, {@code archive})
 * @param inboxSelected boolean {@code true} when {@code INBOX} is active
 * @param archiveSelected boolean {@code true} when {@code ARCHIVE} is active
 * @param outboxSelected boolean {@code true} when {@code OUTBOX} is active
 * @param sentSelected boolean {@code true} when {@code SENT} is active
 * @param directAccessPermitted boolean {@code true} when direct view/download actions are enabled
 * @param listed boolean {@code true} when the folder was read; an empty {@code files} means "no files" only then
 * @param files List&lt;MohFileEntryDto&gt; immutable file snapshot ordered newest-first
 * @param errorMessages List&lt;String&gt; immutable error flash messages popped from session
 * @param infoMessages List&lt;String&gt; immutable informational flash messages popped from session
 * @param unzipMessage String optional page-level unzip status message (never {@code null})
 * @since 2026-12-19
 */
public record OnMohFilesViewModel(
        String selectedFolder,
        boolean inboxSelected,
        boolean archiveSelected,
        boolean outboxSelected,
        boolean sentSelected,
        boolean directAccessPermitted,
        boolean listed,
        List<MohFileEntryDto> files,
        List<String> errorMessages,
        List<String> infoMessages,
        String unzipMessage) {

    /**
     * Normalizes nullable values and defensively copies all collections.
     */
    public OnMohFilesViewModel {
        selectedFolder = selectedFolder == null ? "inbox" : selectedFolder;
        files = files == null ? List.of() : List.copyOf(files);
        errorMessages = errorMessages == null ? List.of() : List.copyOf(errorMessages);
        infoMessages = infoMessages == null ? List.of() : List.copyOf(infoMessages);
        unzipMessage = unzipMessage == null ? "" : unzipMessage;
    }

    /** @return String selected folder identifier for JSP EL */
    public String getSelectedFolder() {
        return selectedFolder;
    }

    /** @return boolean {@code true} when {@code inbox} is selected */
    public boolean isInboxSelected() {
        return inboxSelected;
    }

    /** @return boolean {@code true} when {@code archive} is selected */
    public boolean isArchiveSelected() {
        return archiveSelected;
    }

    /** @return boolean {@code true} when {@code outbox} is selected */
    public boolean isOutboxSelected() {
        return outboxSelected;
    }

    /** @return boolean {@code true} when {@code sent} is selected */
    public boolean isSentSelected() {
        return sentSelected;
    }

    /** @return boolean {@code true} when view/download links are allowed */
    public boolean isDirectAccessPermitted() {
        return directAccessPermitted;
    }

    /** @return boolean {@code true} when the folder was read, so an empty list means that it holds no files */
    public boolean isListed() {
        return listed;
    }

    /** @return List&lt;MohFileEntryDto&gt; immutable file listing */
    public List<MohFileEntryDto> getFiles() {
        return files;
    }

    /** @return List&lt;String&gt; immutable error messages */
    public List<String> getErrorMessages() {
        return errorMessages;
    }

    /** @return List&lt;String&gt; immutable info messages */
    public List<String> getInfoMessages() {
        return infoMessages;
    }

    /** @return String non-null unzip status notice */
    public String getUnzipMessage() {
        return unzipMessage;
    }

    /**
     * Immutable projection of one regular file in an Ontario MOH EDT directory.
     *
     * @param displayName String raw display filename on disk
     * @param urlEncodedName String UTF-8 URL-encoded filename for view-link dispatch
     * @param lastModifiedDate String formatted modification date ({@code yyyy-MM-dd})
     * @since 2026-12-19
     */
    public record MohFileEntryDto(
            String displayName,
            String urlEncodedName,
            String lastModifiedDate) {

        /**
         * Coalesces nullable text fields to empty strings.
         */
        public MohFileEntryDto {
            displayName = displayName == null ? "" : displayName;
            urlEncodedName = urlEncodedName == null ? "" : urlEncodedName;
            lastModifiedDate = lastModifiedDate == null ? "" : lastModifiedDate;
        }

        /** @return String raw display filename */
        public String getDisplayName() {
            return displayName;
        }

        /** @return String UTF-8 URL-encoded filename */
        public String getUrlEncodedName() {
            return urlEncodedName;
        }

        /** @return String formatted modification date ({@code yyyy-MM-dd}) */
        public String getLastModifiedDate() {
            return lastModifiedDate;
        }
    }
}
