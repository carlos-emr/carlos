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
package io.github.carlos_emr.carlos.integration.cms.dto;

import java.time.Instant;
import java.util.Objects;

/**
 * The hub topic of one ONE ID grant and what was last sent on it. Which patient is open is not
 * kept here: that belongs to the caller's own record.
 *
 * @param id              long the row's id
 * @param grantId         long the ONE ID grant the topic belongs to
 * @param hubTopic        String the topic
 * @param userLoginAt     Instant when {@code OH.userLogin} was acknowledged, or {@code null}
 * @param sentUaoUpi      String the organisation sent with it, or {@code null}
 * @param sentAppLanguage String the language last acknowledged, or {@code null}
 * @since 2026-12-08
 */
public record CmsTopicSession(
        long id,
        long grantId,
        String hubTopic,
        Instant userLoginAt,
        String sentUaoUpi,
        String sentAppLanguage) {

    /** Requires the topic. */
    public CmsTopicSession {
        Objects.requireNonNull(hubTopic, "hubTopic");
    }

    /**
     * @return boolean whether {@code OH.userLogin} has been acknowledged on the topic
     */
    public boolean hasUserLogin() {
        return userLoginAt != null;
    }
}
