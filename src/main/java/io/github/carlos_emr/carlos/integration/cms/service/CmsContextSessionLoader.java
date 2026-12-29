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
package io.github.carlos_emr.carlos.integration.cms.service;

import io.github.carlos_emr.carlos.integration.cms.dao.CmsContextSessionDao;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsTopicSession;
import io.github.carlos_emr.carlos.integration.cms.model.CmsContextSession;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdBrowserGrantDao;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdBrowserGrant;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;
import java.util.Optional;

/**
 * Reads the hub topic of a ONE ID grant. A topic belongs to one grant and is never carried to
 * another, so a row older than its grant is stale and is not returned: in MariaDB the row is
 * removed with its grant, but a grant number can be used again (an auto-increment counter reset,
 * or a test schema without the cascading key), and a stale topic must never be reused.
 *
 * @since 2026-12-08
 */
@Service
@Lazy
@Transactional(readOnly = true)
public class CmsContextSessionLoader {

    private final CmsContextSessionDao sessionDao;
    private final OneIdBrowserGrantDao grantDao;

    /**
     * @param sessionDao CmsContextSessionDao the topics
     * @param grantDao   OneIdBrowserGrantDao the ONE ID grants
     */
    public CmsContextSessionLoader(CmsContextSessionDao sessionDao, OneIdBrowserGrantDao grantDao) {
        this.sessionDao = Objects.requireNonNull(sessionDao, "sessionDao");
        this.grantDao = Objects.requireNonNull(grantDao, "grantDao");
    }

    /**
     * @param grantId long the ONE ID grant
     * @return Optional&lt;CmsTopicSession&gt; the grant's topic, or empty when it has none that can be used
     */
    public Optional<CmsTopicSession> findCurrent(long grantId) {
        Optional<CmsContextSession> row = sessionDao.findByGrantId(grantId);
        if (row.isEmpty()) {
            return Optional.empty();
        }
        OneIdBrowserGrant grant = grantDao.find(grantId);
        if (grant == null || isStale(row.get(), grant)) {
            return Optional.empty();
        }
        return Optional.of(toTopicSession(row.get()));
    }

    /**
     * @param row   CmsContextSession a topic row
     * @param grant OneIdBrowserGrant the grant with its number
     * @return boolean whether the row was made before the grant, and so for an earlier grant
     */
    static boolean isStale(CmsContextSession row, OneIdBrowserGrant grant) {
        return grant.getCreatedAt() != null && row.getCreatedAt() != null
                && row.getCreatedAt().isBefore(grant.getCreatedAt());
    }

    /**
     * @param row CmsContextSession a topic row
     * @return CmsTopicSession its values
     */
    static CmsTopicSession toTopicSession(CmsContextSession row) {
        return new CmsTopicSession(row.getId(), row.getGrantId(), row.getHubTopic(), row.getUserLoginAt(),
                row.getSentUaoUpi(), row.getSentAppLanguage());
    }
}
