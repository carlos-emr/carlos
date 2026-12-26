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

import java.util.Date;

import io.github.carlos_emr.carlos.commn.model.EReferAttachment;

/**
 * Repository interface for managing pending Ocean eReferral attachment batches.
 *
 * @since 2026-12-19
 */
public interface EReferAttachmentDao extends AbstractDao<EReferAttachment> {

    /**
     * Returns the most recent unarchived attachment batch created after {@code expiry}
     * for the given patient, with its child attachments eagerly initialized.
     *
     * @param demographicNo patient demographic number
     * @param expiry lower-bound cutoff timestamp (exclusive)
     * @return matching {@link EReferAttachment}, or {@code null} if none exists
     */
    EReferAttachment getRecentByDemographic(Integer demographicNo, Date expiry);

    /**
     * Acquires a pessimistic write lock on the most recent unarchived attachment batch
     * created after {@code expiry} for the given patient, with child attachments eagerly initialized.
     *
     * @param demographicNo patient demographic number
     * @param expiry lower-bound cutoff timestamp (exclusive)
     * @return locked {@link EReferAttachment}, or {@code null} if none exists
     */
    EReferAttachment lockRecentByDemographic(Integer demographicNo, Date expiry);

    /**
     * Acquires a pessimistic write lock on the oldest unarchived attachment batch created after
     * {@code expiry} for the given patient, with child attachments eagerly initialized. Ocean names
     * only the patient when it fetches attachments, so batches go out in the order of the referrals.
     *
     * @param demographicNo patient demographic number
     * @param expiry lower-bound cutoff timestamp (exclusive)
     * @return locked {@link EReferAttachment}, or {@code null} if none exists
     */
    EReferAttachment lockOldestByDemographic(Integer demographicNo, Date expiry);

    /**
     * Archives every unarchived attachment batch created after {@code expiry} for the given patient,
     * so that none of them is handed out any more.
     *
     * @param demographicNo patient demographic number
     * @param expiry lower-bound cutoff timestamp (exclusive)
     * @return int number of batches archived
     */
    int archiveWaiting(Integer demographicNo, Date expiry);

    /**
     * Atomically appends an attachment item to the patient's most recent unarchived batch
     * (creating a new batch when none exists within the expiry window).
     *
     * @param demographicNo patient demographic number
     * @param expiry lower-bound cutoff timestamp (exclusive)
     * @param documentId numeric document/lab/eForm/HRM identifier
     * @param type single-letter attachment type code
     */
    void appendRecent(Integer demographicNo, Date expiry, int documentId, String type);
}
