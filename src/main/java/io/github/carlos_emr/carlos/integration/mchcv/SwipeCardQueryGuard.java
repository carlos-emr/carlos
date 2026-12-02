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
package io.github.carlos_emr.carlos.integration.mchcv;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import jakarta.servlet.http.HttpServletRequest;

/** Rejects URL query keys that conflict with the swipe-card POST body. */
final class SwipeCardQueryGuard {
    private SwipeCardQueryGuard() {
    }

    @SuppressFBWarnings(value = "SERVLET_QUERY_STRING", justification = "Query keys are inspected only to reject "
            + "magneticStripe or malformed key encoding. The query is neither echoed nor logged.")
    static boolean hasInvalidOrTrackQueryString(HttpServletRequest request) {
        String query = request.getQueryString();
        if (query == null) {
            return false;
        }
        try {
            for (String parameter : query.split("&")) {
                String key = parameter.split("=", 2)[0];
                if ("magneticStripe".equals(URLDecoder.decode(key, StandardCharsets.UTF_8))) {
                    return true;
                }
            }
            return false;
        } catch (IllegalArgumentException invalidQueryEncoding) {
            return true;
        }
    }
}
