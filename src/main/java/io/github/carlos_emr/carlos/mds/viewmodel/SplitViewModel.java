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
package io.github.carlos_emr.carlos.mds.viewmodel;

/**
 * Immutable Java 25 ViewModel exposing authorized document split state to scriptlet-free
 * {@code /WEB-INF/jsp/oscarMDS/Split.jsp}.
 *
 * @param documentId positive stored document ID
 * @param pageCount non-negative page count of the stored PDF
 * @param splitSourceRevision observed SHA-256 hex digest of the stored PDF, or {@code ""}
 * @param queueID target queue ID, or {@code ""}
 * @param demoName patient display name forwarded to popup assignment, or {@code ""}
 * @since 2026-12-18
 */
public record SplitViewModel(
        String documentId,
        int pageCount,
        String splitSourceRevision,
        String queueID,
        String demoName) {

    public SplitViewModel {
        documentId = documentId == null ? "" : documentId;
        pageCount = Math.max(0, pageCount);
        splitSourceRevision = splitSourceRevision == null ? "" : splitSourceRevision;
        queueID = queueID == null ? "" : queueID;
        demoName = demoName == null ? "" : demoName;
    }

    public String getDocumentId() {
        return documentId;
    }

    public int getPageCount() {
        return pageCount;
    }

    public String getSplitSourceRevision() {
        return splitSourceRevision;
    }

    public String getQueueID() {
        return queueID;
    }

    public String getDemoName() {
        return demoName;
    }
}
