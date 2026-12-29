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

/**
 * Where CMS calls go: the origin and base path of the address the ONE ID toolbar names
 * (CM01.02), or why there is none.
 *
 * @param origin  String the canonical {@code https} origin; {@code null} unless usable
 * @param path    String the base path without a trailing slash, possibly empty; {@code null} unless usable
 * @param problem Problem why no address could be used; {@code null} when usable
 * @since 2026-12-08
 */
public record CmsEndpoint(String origin, String path, Problem problem) {

    /** Why no address could be used. */
    public enum Problem {
        /** The toolbar holds no value under the configured key. */
        ADDRESS_MISSING,
        /** The value is not a plain {@code https} address with plain path segments. */
        ADDRESS_INVALID,
        /** The address's origin is not in the server's {@code oneid.gateway.allowedOrigins}. */
        ORIGIN_NOT_ALLOWED
    }

    /**
     * @param origin String the canonical origin
     * @param path   String the base path, without a trailing slash
     * @return CmsEndpoint a usable address
     */
    public static CmsEndpoint of(String origin, String path) {
        if (origin == null || path == null) {
            throw new IllegalArgumentException("a usable CMS address needs its origin and path");
        }
        return new CmsEndpoint(origin, path, null);
    }

    /**
     * @param problem Problem why there is no address
     * @return CmsEndpoint an address that cannot be used
     */
    public static CmsEndpoint unusable(Problem problem) {
        if (problem == null) {
            throw new IllegalArgumentException("an unusable CMS address needs its problem");
        }
        return new CmsEndpoint(null, null, problem);
    }

    /**
     * @return boolean whether calls can be sent
     */
    public boolean isUsable() {
        return problem == null;
    }

    /**
     * @return String the path {@code createHubTopic} is posted to
     */
    public String topicPath() {
        return path + "/createHubTopic";
    }

    /**
     * @return String the path every context event is posted to
     */
    public String eventPath() {
        return path.isEmpty() ? "/" : path;
    }
}
