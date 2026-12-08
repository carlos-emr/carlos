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
 */
package io.github.carlos_emr.carlos.integration.cms.dao;

import io.github.carlos_emr.carlos.commn.dao.AbstractDao;
import io.github.carlos_emr.carlos.integration.cms.model.CmsContextSession;

import java.util.List;
import java.util.Optional;

/**
 * DAO for {@link CmsContextSession} ({@code cms_context_session}).
 *
 * @since 2026-12-08
 */
public interface CmsContextSessionDao extends AbstractDao<CmsContextSession> {

    /**
     * Finds the context session of one ONE ID grant.
     *
     * @param grantId Long the grant
     * @return Optional&lt;CmsContextSession&gt; the session, or empty when the grant has none
     */
    Optional<CmsContextSession> findByGrantId(Long grantId);

    /**
     * Finds every context session of one user that has a patient context open, whatever grant it
     * belongs to. A reconnect creates a new grant, so "is a consent session already open for this
     * user" cannot be answered from one grant alone.
     *
     * @param providerNo String the user
     * @return List&lt;CmsContextSession&gt; ordered by the time the patient was opened, oldest first
     */
    List<CmsContextSession> findWithOpenPatientByProviderNo(String providerNo);
}
