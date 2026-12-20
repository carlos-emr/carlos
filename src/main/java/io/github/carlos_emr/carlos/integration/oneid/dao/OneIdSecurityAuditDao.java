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
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdSecurityAudit;

import java.util.List;

/**
 * Single-entity DAO for {@link OneIdSecurityAudit} ({@code oneid_security_audit}).
 *
 * @since 2026-12-05
 */
public interface OneIdSecurityAuditDao extends AbstractDao<OneIdSecurityAudit> {

    /**
     * Queries paginated ONE ID security audit rows filtered by optional parameters, newest first.
     *
     * @param deploymentId byte[] UTF-8 deployment id
     * @param securityNo   Integer optional target security_no filter
     * @param eventType    String optional event_type filter
     * @param supportRef   String optional support_ref filter
     * @param offset       int pagination offset (&gt;= 0)
     * @param limit        int page size (&gt; 0)
     * @return List&lt;OneIdSecurityAudit&gt; matching audit rows
     */
    List<OneIdSecurityAudit> findFiltered(
            byte[] deploymentId, Integer securityNo, String eventType, String supportRef, int offset, int limit);

    /**
     * Counts audit rows matching the supplied filters.
     *
     * @param deploymentId byte[] UTF-8 deployment id
     * @param securityNo   Integer optional target security_no filter
     * @param eventType    String optional event_type filter
     * @param supportRef   String optional support_ref filter
     * @return long matching row count
     */
    long countFiltered(byte[] deploymentId, Integer securityNo, String eventType, String supportRef);
}
