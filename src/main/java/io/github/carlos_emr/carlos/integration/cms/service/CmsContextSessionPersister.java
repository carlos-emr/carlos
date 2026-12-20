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
import io.github.carlos_emr.carlos.integration.cms.support.CmsLogRedaction;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdBrowserGrantDao;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdBrowserGrant;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/**
 * Writes each grant's hub topic and what has been acknowledged on it, each write in a short
 * transaction of its own, so no transaction is ever held across a gateway call: inserting a topic
 * takes a shared lock on its grant row, which the gateway's own 401 handling updates.
 *
 * <p>A row older than its grant is updated in place, never deleted and inserted again, which the
 * unique key on the grant would refuse within one transaction. When two requests create a topic
 * for one grant at once, the database refuses the second insert; the caller then reads the row
 * that won and uses its topic.</p>
 *
 * @since 2026-12-08
 */
@Service
@Lazy
public class CmsContextSessionPersister {

    /** The topic column's length. */
    static final int MAX_TOPIC = 255;

    private final CmsContextSessionDao sessionDao;
    private final OneIdBrowserGrantDao grantDao;

    /**
     * @param sessionDao CmsContextSessionDao the topics
     * @param grantDao   OneIdBrowserGrantDao the ONE ID grants
     */
    public CmsContextSessionPersister(CmsContextSessionDao sessionDao, OneIdBrowserGrantDao grantDao) {
        this.sessionDao = Objects.requireNonNull(sessionDao, "sessionDao");
        this.grantDao = Objects.requireNonNull(grantDao, "grantDao");
    }

    /**
     * Records a topic CMS created for a grant. A current row for the grant, which another request
     * wrote meanwhile, is kept and returned; a stale row is reset to the new topic.
     *
     * @param grantId    long the ONE ID grant
     * @param providerNo String the signed-in user
     * @param hubTopic   String the topic CMS returned, already checked
     * @param now        Instant the current time
     * @return CmsTopicSession the grant's topic as stored
     * @throws org.springframework.dao.DataIntegrityViolationException or
     *         {@link jakarta.persistence.PersistenceException} when another request inserted the
     *         grant's row at the same moment; the caller reads that row
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public CmsTopicSession saveTopic(long grantId, String providerNo, String hubTopic, Instant now) {
        Objects.requireNonNull(providerNo, "providerNo");
        Objects.requireNonNull(now, "now");
        String topic = CmsLogRedaction.identifier(hubTopic, MAX_TOPIC);
        if (topic == null || !topic.equals(hubTopic)) {
            throw new IllegalArgumentException("the topic must be checked before it is stored");
        }
        Optional<CmsContextSession> existing = sessionDao.findByGrantId(grantId);
        if (existing.isPresent()) {
            CmsContextSession row = existing.get();
            OneIdBrowserGrant grant = grantDao.find(grantId);
            if (grant != null && !CmsContextSessionLoader.isStale(row, grant)) {
                return CmsContextSessionLoader.toTopicSession(row);
            }
            // A row left from an earlier grant with the same number: start it again.
            row.setProviderNo(providerNo);
            row.setHubTopic(topic);
            row.setCreatedAt(now);
            row.setUserLoginAt(null);
            row.setSentUaoUpi(null);
            row.setSentAppLanguage(null);
            row.setLastUpdateUser(providerNo);
            row.setLastUpdateDate(now);
            sessionDao.merge(row);
            sessionDao.flush();
            return CmsContextSessionLoader.toTopicSession(row);
        }
        CmsContextSession row = new CmsContextSession();
        row.setGrantId(grantId);
        row.setProviderNo(providerNo);
        row.setHubTopic(topic);
        row.setCreatedAt(now);
        row.setLastUpdateUser(providerNo);
        row.setLastUpdateDate(now);
        sessionDao.persist(row);
        sessionDao.flush();
        return CmsContextSessionLoader.toTopicSession(row);
    }

    /**
     * Records that {@code OH.userLogin} was acknowledged on a topic, with the organisation and
     * language it carried.
     *
     * @param sessionId   long the topic row
     * @param uaoUpi      String the organisation sent
     * @param appLanguage String the language sent
     * @param providerNo  String the signed-in user
     * @param now         Instant the current time
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markUserLogin(long sessionId, String uaoUpi, String appLanguage, String providerNo, Instant now) {
        CmsContextSession row = require(sessionId);
        row.setUserLoginAt(now);
        row.setSentUaoUpi(CmsLogRedaction.identifier(uaoUpi, 128));
        row.setSentAppLanguage(appLanguage);
        row.setLastUpdateUser(providerNo);
        row.setLastUpdateDate(now);
        sessionDao.merge(row);
    }

    /**
     * Records that {@code OH.languageChange} was acknowledged on a topic.
     *
     * @param sessionId   long the topic row
     * @param appLanguage String the language sent
     * @param providerNo  String the signed-in user
     * @param now         Instant the current time
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markLanguage(long sessionId, String appLanguage, String providerNo, Instant now) {
        CmsContextSession row = require(sessionId);
        row.setSentAppLanguage(appLanguage);
        row.setLastUpdateUser(providerNo);
        row.setLastUpdateDate(now);
        sessionDao.merge(row);
    }

    private CmsContextSession require(long sessionId) {
        CmsContextSession row = sessionDao.find(sessionId);
        if (row == null) {
            throw new IllegalStateException("the CMS topic row is gone");
        }
        return row;
    }
}
