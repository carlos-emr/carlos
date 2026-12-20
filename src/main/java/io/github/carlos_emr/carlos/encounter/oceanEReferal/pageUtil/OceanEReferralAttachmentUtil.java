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
package io.github.carlos_emr.carlos.encounter.oceanEReferal.pageUtil;

import java.time.Duration;
import java.time.Instant;
import java.util.Date;

import io.github.carlos_emr.carlos.commn.dao.EReferAttachmentDao;
import io.github.carlos_emr.carlos.commn.dao.EReferAttachmentDataDao;
import io.github.carlos_emr.carlos.commn.model.EReferAttachmentData;
import io.github.carlos_emr.carlos.utility.SpringUtils;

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
     */
    public static void attachOceanEReferralConsult(String documentId, Integer demographicNo, String type) {
        Date expiry = Date.from(Instant.now().minus(QUEUE_EXPIRY_WINDOW));
        int parsedDocId = Integer.parseInt(documentId);
        EReferAttachmentDao attachmentDao = SpringUtils.getBean(EReferAttachmentDao.class);
        attachmentDao.appendRecent(demographicNo, expiry, parsedDocId, type);
    }

    /**
     * Removes a matching queued Ocean eReferral attachment strictly scoped to the given patient.
     *
     * @param docId string numeric identifier of the attachment record
     * @param demographicNo patient demographic number
     * @param type single-letter attachment type code
     */
    public static void detachOceanEReferralConsult(String docId, Integer demographicNo, String type) {
        Date expiry = Date.from(Instant.now().minus(QUEUE_EXPIRY_WINDOW));
        int parsedDocId = Integer.parseInt(docId);
        EReferAttachmentDataDao dataDao = SpringUtils.getBean(EReferAttachmentDataDao.class);
        EReferAttachmentData matched = dataDao.getRecentByDocumentId(parsedDocId, type, demographicNo, expiry);
        if (matched != null) {
            dataDao.removeFromPendingQueue(matched);
        }
    }
}
