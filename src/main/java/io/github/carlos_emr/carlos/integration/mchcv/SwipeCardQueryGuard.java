/*
 * Copyright (c) 2001-2002 Department of Family Medicine, McMaster University.
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: GPL-2.0-or-later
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
