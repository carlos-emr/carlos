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
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.commn.model.EReferAttachmentData;
import java.util.Date;

/**
 * Data access contract for pending eReferral attachment rows in {@code erefer_attachment_data}.
 *
 * @since 2026-12-19
 */
public interface EReferAttachmentDataDao extends AbstractDao<EReferAttachmentData> {

    /**
     * Returns the first recent unarchived pending attachment matching the given document/lab ID,
     * type, patient demographic number, and creation-time cutoff, initializing the parent queue's
     * attachment collection before returning.
     *
     * @param docId Integer document or lab identifier
     * @param type String attachment type code
     * @param demographicNo Integer owning patient demographic number
     * @param expiry Date exclusive lower bound on parent {@code created} timestamp
     * @return EReferAttachmentData the matching pending attachment, or {@code null} if none matches
     */
    EReferAttachmentData getRecentByDocumentId(Integer docId, String type, Integer demographicNo, Date expiry);

    /**
     * Removes a single pending attachment from its parent eReferral queue under a parent-first
     * pessimistic write lock, deleting the parent queue row only if zero child rows remain. A batch
     * that Ocean has collected (archived) is left as it is.
     *
     * @param data EReferAttachmentData pending attachment entry to remove (may be detached)
     */
    void removeFromPendingQueue(EReferAttachmentData data);

    /**
     * Removes all recent unarchived pending attachment rows matching the document/lab ID, type,
     * patient demographic number, and creation cutoff under ascending parent-ID pessimistic write
     * locks, and deletes the patient's waiting parent queue rows that hold no attachment afterwards.
     *
     * @param docId int positive document or lab identifier
     * @param type String non-blank attachment type code
     * @param demographicNo int positive owning patient demographic number
     * @param expiry Date non-null exclusive lower bound on parent {@code created} timestamp
     * @return int number of attachment rows deleted
     * @throws IllegalArgumentException if any scope parameter is invalid
     */
    int removeRecentByDocumentId(int docId, String type, int demographicNo, Date expiry);
}
