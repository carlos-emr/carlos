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
package io.github.carlos_emr.carlos.mds.gate;

/**
 * Immutable MVC ViewModel exposed by {@link ViewSplitController} for {@code Split.jsp}.
 *
 * @param documentId stringified positive document identifier
 * @param pageCount non-negative page count ({@code 0} when unavailable)
 * @param splitSourceRevision 64-char hex SHA-256 revision, or {@code ""} if unavailable
 * @param queueID optional queue identifier, or {@code ""} if absent
 * @param demoName optional patient name label, or {@code ""} if absent
 * @since 2026-12-19
 */
public record SplitViewerViewModel(
        String documentId,
        int pageCount,
        String splitSourceRevision,
        String queueID,
        String demoName) {

    /**
     * Compact constructor normalizing null strings and negative page counts.
     */
    public SplitViewerViewModel {
        documentId = documentId == null ? "" : documentId;
        pageCount = Math.max(0, pageCount);
        splitSourceRevision = splitSourceRevision == null ? "" : splitSourceRevision;
        queueID = queueID == null ? "" : queueID;
        demoName = demoName == null ? "" : demoName;
    }
}
