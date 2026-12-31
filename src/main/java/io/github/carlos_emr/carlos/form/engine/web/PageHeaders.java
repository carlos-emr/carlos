/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.web;

import io.github.carlos_emr.carlos.utility.ResponseDefaultsFilter;
import jakarta.servlet.http.HttpServletResponse;

/** What the browser is told with every page of the engine. */
final class PageHeaders {
    /**
     * A page has no inline script, handler or style of its own, so an answer that became markup could still do nothing.
     * The one inline style that is allowed, by its hash, belongs to PrivacyStatementAppendingFilter, for a page that does not
     * print the statement itself. Without it the statement would stand on the screen as well. A test compares the hash.
     */
    static final String POLICY = "default-src 'self'; script-src 'self'; script-src-attr 'none'; style-src 'self' "
            + "'sha256-66gyIALw/qAv+0lCS4d9NejhO225bwd8BPdyCXK7svA='; img-src 'self' blob: data:; "
            + "font-src 'self' data:; connect-src 'self'; frame-src 'self' blob:; object-src 'none'; base-uri 'self'; form-action 'self'; "
            + "frame-ancestors 'self'";

    private PageHeaders() { }

    static void send(HttpServletResponse response) {
        response.setHeader(ResponseDefaultsFilter.CONTENT_SECURITY_POLICY_HEADER, POLICY);
        JsonReply.noStore(response);
    }
}
