/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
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
package io.github.carlos_emr.carlos.integration.oneid.dao;

import io.github.carlos_emr.carlos.commn.dao.AbstractDao;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdAccountLinkHistory;

import java.util.List;

/**
 * Single-entity DAO for append-only {@link OneIdAccountLinkHistory} ({@code oneid_account_link_history}).
 *
 * @since 2026-12-05
 */
public interface OneIdAccountLinkHistoryDao extends AbstractDao<OneIdAccountLinkHistory> {

    /**
     * Lists recent link lifecycle events for a {@code security_no}, newest first.
     *
     * @param securityNo Integer CARLOS {@code security.security_no}
     * @param limit      int maximum rows to return
     * @return List&lt;OneIdAccountLinkHistory&gt; ordered history entries
     */
    List<OneIdAccountLinkHistory> findBySecurityNo(Integer securityNo, int limit);

    /**
     * Lists recent link lifecycle events for a deployment and subject fingerprint, newest first.
     *
     * @param deploymentId       byte[] UTF-8 deployment id
     * @param subjectFingerprint String SHA-256 subject fingerprint
     * @param limit              int maximum rows to return
     * @return List&lt;OneIdAccountLinkHistory&gt; ordered history entries
     */
    List<OneIdAccountLinkHistory> findByDeploymentAndSubjectFingerprint(
            byte[] deploymentId, String subjectFingerprint, int limit);
}
