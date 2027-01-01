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
package io.github.carlos_emr.carlos.encounter.oceanEReferal.pageUtil;

import java.time.Duration;
import java.time.Instant;
import java.util.Date;

import io.github.carlos_emr.carlos.commn.dao.EReferAttachmentDao;
import io.github.carlos_emr.carlos.commn.dao.EReferAttachmentDataDao;

/**
 * Static utility for queueing and removing pending Ocean eReferral consultation attachments
 * scoped strictly to a patient demographic number within a 1-hour expiry window.
 *
 * @since 2026-12-19
 */
public final class OceanEReferralAttachmentUtil {

    private static final Duration QUEUE_EXPIRY_WINDOW = Duration.ofHours(1);

    private OceanEReferralAttachmentUtil() {
    }

    /**
     * Appends an attachment item to the patient's active Ocean eReferral pending queue.
     *
     * @param documentId string numeric identifier of the attachment record
     * @param demographicNo patient demographic number
     * @param type single-letter attachment type code ({@code D}, {@code L}, {@code E}, {@code H})
     * @param attachmentDao EReferAttachmentDao used to append the pending queue item
     */
    public static void attachOceanEReferralConsult(String documentId, Integer demographicNo, String type,
                                                   EReferAttachmentDao attachmentDao) {
        Date expiry = Date.from(Instant.now().minus(QUEUE_EXPIRY_WINDOW));
        int parsedDocId = Integer.parseInt(documentId);
        attachmentDao.appendRecent(demographicNo, expiry, parsedDocId, type);
    }

    /**
     * Removes an attachment from every batch of the given patient that still waits for Ocean. The
     * same record can wait in more than one batch, and Ocean collects them one after the other.
     *
     * @param docId string numeric identifier of the attachment record
     * @param demographicNo patient demographic number
     * @param type single-letter attachment type code
     * @param attachmentDataDao EReferAttachmentDataDao used to remove matching pending items
     */
    public static void detachOceanEReferralConsult(String docId, Integer demographicNo, String type,
                                                   EReferAttachmentDataDao attachmentDataDao) {
        Date expiry = Date.from(Instant.now().minus(QUEUE_EXPIRY_WINDOW));
        int parsedDocId = Integer.parseInt(docId);
        if (parsedDocId <= 0 || demographicNo == null || demographicNo <= 0) {
            // Such a relationship can still be taken off a consultation, but it never waited for Ocean.
            return;
        }
        attachmentDataDao.removeRecentByDocumentId(parsedDocId, type, demographicNo, expiry);
    }
}
