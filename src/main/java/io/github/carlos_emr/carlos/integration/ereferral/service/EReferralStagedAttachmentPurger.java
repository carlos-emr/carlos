/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.ereferral.service;

import io.github.carlos_emr.carlos.commn.dao.EReferAttachmentDao;
import io.github.carlos_emr.carlos.commn.dao.EReferAttachmentDataDao;
import io.github.carlos_emr.carlos.commn.model.EReferAttachment;
import io.github.carlos_emr.carlos.commn.model.EReferAttachmentData;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestDao;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import org.springframework.transaction.annotation.Transactional;

/**
 * Clean-room staged eReferral attachment purger wired into {@link EReferralRevocationService}
 * so {@code revoke-service-request} atomically removes pending {@link EReferAttachmentData} rows
 * via {@link EReferAttachmentDataDao#removeFromPendingQueue(EReferAttachmentData)} and archives any
 * remaining {@link EReferAttachment} parent batches without mutating Hibernate's {@code @JoinColumn}
 * collection (preventing composite-PK {@code NOT NULL} violations).
 *
 * @since 2026-12-21
 */
public class EReferralStagedAttachmentPurger implements Consumer<Long> {

    private static final int MAX_BATCHES_PER_PURGE = 50;

    private final EReferralRequestDao requestDao;
    private final EReferAttachmentDao attachmentDao;
    private final EReferAttachmentDataDao attachmentDataDao;

    /**
     * Convenience constructor archiving staged attachment batches without child-row deletion.
     *
     * @param requestDao    EReferralRequestDao referral lookup DAO
     * @param attachmentDao EReferAttachmentDao staged eReferral attachment DAO
     */
    public EReferralStagedAttachmentPurger(
            EReferralRequestDao requestDao,
            EReferAttachmentDao attachmentDao) {
        this(requestDao, attachmentDao, null);
    }

    /**
     * Constructs the staged attachment purger with explicit child-row deletion support.
     *
     * @param requestDao        EReferralRequestDao referral lookup DAO
     * @param attachmentDao     EReferAttachmentDao staged eReferral attachment DAO
     * @param attachmentDataDao EReferAttachmentDataDao optional child attachment data DAO
     */
    public EReferralStagedAttachmentPurger(
            EReferralRequestDao requestDao,
            EReferAttachmentDao attachmentDao,
            EReferAttachmentDataDao attachmentDataDao) {
        this.requestDao = Objects.requireNonNull(requestDao, "requestDao");
        this.attachmentDao = Objects.requireNonNull(attachmentDao, "attachmentDao");
        this.attachmentDataDao = attachmentDataDao;
    }

    /**
     * Purges unarchived staged attachment batches associated with the revoked referral request id.
     *
     * <p>Never mutates {@link EReferAttachment#getAttachments()} directly: Hibernate 7 maps that
     * {@code @OneToMany @JoinColumn(name = "erefer_attachment_id")} association to a {@code NOT NULL}
     * composite primary key, so calling {@code clear()} would issue an illegal {@code SET NULL}
     * update and roll back the enclosing revocation transaction.</p>
     *
     * @param ereferralRequestId Long revoked {@code ereferral_request.id}
     */
    @Override
    @Transactional
    public void accept(Long ereferralRequestId) {
        if (ereferralRequestId == null) {
            return;
        }
        EReferralRequest request = requestDao.find(ereferralRequestId);
        if (request == null || request.getDemographicNo() == null || request.getDemographicNo() <= 0) {
            return;
        }
        Integer demographicNo = request.getDemographicNo();
        long otherActiveReferrals = requestDao.countActive(demographicNo, null, null, null, null);
        Date cutoff = new Date(0L);
        Date windowEnd = null;
        if (otherActiveReferrals > 0 && request.getCreatedAt() != null) {
            cutoff = Date.from(request.getCreatedAt().minusMinutes(30).toInstant(java.time.ZoneOffset.UTC));
            windowEnd = Date.from(request.getCreatedAt().plusMinutes(5).toInstant(java.time.ZoneOffset.UTC));
        } else if (otherActiveReferrals > 0) {
            // Other active referrals exist for this patient and this referral has no staging timestamp:
            // fail safe rather than wiping staged attachments belonging to other active referrals.
            return;
        }

        int maxIterations = otherActiveReferrals > 0 ? 1 : MAX_BATCHES_PER_PURGE;
        for (int i = 0; i < maxIterations; i++) {
            EReferAttachment staged = attachmentDao.getRecentByDemographic(demographicNo, cutoff);
            if (staged == null || staged.isArchived()) {
                break;
            }
            if (windowEnd != null && staged.getCreated() != null && staged.getCreated().after(windowEnd)) {
                // Belongs to a newer active referral for the same patient; do not purge.
                break;
            }
            List<EReferAttachmentData> children = staged.getAttachments() != null
                    ? new ArrayList<>(staged.getAttachments())
                    : List.of();
            if (attachmentDataDao != null && !children.isEmpty()) {
                for (EReferAttachmentData child : children) {
                    if (child != null) {
                        attachmentDataDao.removeFromPendingQueue(child);
                    }
                }
            }
            if (staged.getId() != null) {
                EReferAttachment remaining = attachmentDao.find(staged.getId());
                if (remaining != null && !remaining.isArchived()) {
                    remaining.setArchived(true);
                    attachmentDao.merge(remaining);
                }
            } else {
                staged.setArchived(true);
                attachmentDao.merge(staged);
            }
        }
    }
}
