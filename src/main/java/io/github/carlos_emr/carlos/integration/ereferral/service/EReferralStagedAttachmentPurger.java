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
import io.github.carlos_emr.carlos.commn.model.EReferAttachment;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestDao;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import java.util.Date;
import java.util.Objects;
import java.util.function.Consumer;
import org.springframework.transaction.annotation.Transactional;

/**
 * Clean-room staged eReferral attachment purger wired into {@link EReferralRevocationService}
 * so {@code revoke-service-request} atomically archives and clears any pending staged
 * {@link EReferAttachment} batches linked to the revoked referral's patient.
 *
 * @since 2026-12-21
 */
public class EReferralStagedAttachmentPurger implements Consumer<Long> {

    private static final int MAX_BATCHES_PER_PURGE = 50;

    private final EReferralRequestDao requestDao;
    private final EReferAttachmentDao attachmentDao;

    /**
     * Constructs the staged attachment purger.
     *
     * @param requestDao    EReferralRequestDao referral lookup DAO
     * @param attachmentDao EReferAttachmentDao staged eReferral attachment DAO
     */
    public EReferralStagedAttachmentPurger(
            EReferralRequestDao requestDao,
            EReferAttachmentDao attachmentDao) {
        this.requestDao = Objects.requireNonNull(requestDao, "requestDao");
        this.attachmentDao = Objects.requireNonNull(attachmentDao, "attachmentDao");
    }

    /**
     * Purges unarchived staged attachment batches associated with the revoked referral request id.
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
        Date epochCutoff = new Date(0L);
        for (int i = 0; i < MAX_BATCHES_PER_PURGE; i++) {
            EReferAttachment staged = attachmentDao.getRecentByDemographic(demographicNo, epochCutoff);
            if (staged == null || staged.isArchived()) {
                break;
            }
            staged.setArchived(true);
            if (staged.getAttachments() != null) {
                staged.getAttachments().clear();
            }
            attachmentDao.merge(staged);
        }
    }
}
